part of '../flutter_background_geolocation.dart';

/// One queued record. `uuid` remains stable across attempts, even if a custom
/// persistence template omits it from `payloadJson`.
typedef LocationRecord = ({String uuid, String payloadJson});

/// Only [DeliveryResult.accepted] acknowledges the whole batch. A retry may repeat records
/// already stored by the backend, so deduplicate by [LocationRecord] UUID.
enum DeliveryResult { accepted, retry }

/// Supplies one delivery attempt to [BackgroundGeolocation.ready].
/// The SDK retains responsibility for the queue, deadlines and retries.
///
/// For example, with an app's generated unary gRPC client and message types:
/// ```dart
/// await BackgroundGeolocation.ready(config, transport: LocationTransport((batch) async {
///   await client.report(ReportRequest(records: [
///     for (final row in batch) Record(uuid: row.uuid, json: row.payloadJson),
///   ]));
///   // This RPC returns OK only after the server commits the entire batch.
///   return DeliveryResult.accepted;
/// }));
/// ```
abstract interface class LocationTransport {
  /// Adapt an asynchronous function without implementing a class.
  const factory LocationTransport(
    Future<DeliveryResult> Function(List<LocationRecord> batch) send,
  ) = _CallbackTransport;

  /// Return [DeliveryResult.accepted] only after durable acceptance of every
  /// record. The batch is immutable. Throwing has the same effect as retry.
  Future<DeliveryResult> send(List<LocationRecord> batch);
}

class _CallbackTransport implements LocationTransport {
  final Future<DeliveryResult> Function(List<LocationRecord>) _send;

  const _CallbackTransport(this._send);

  @override
  Future<DeliveryResult> send(List<LocationRecord> batch) => _send(batch);
}

// A dedicated channel keeps older plugins from ignoring a new config key
// and starting the HTTP uploader. The native endpoint exists only in tests.
const _transportChannel = MethodChannel('$_PLUGIN_PATH/transport');

Future<State> _readyWithTransport(
    Config config, LocationTransport transport) async {
  final options = config.toMap();
  if (options?['url'] != null || options?['http']?['url'] != null) {
    throw ArgumentError('Specify either an HTTP URL or a location transport.');
  }

  // Register before ready: a native queue may already have pending records.
  _transportChannel
      .setMethodCallHandler((call) => _dispatchBatch(call, transport));

  try {
    final state = await _transportChannel.invokeMapMethod('ready', options);
    if (state == null) throw StateError('Missing native transport state.');
    return State(state);
  } catch (error) {
    _transportChannel.setMethodCallHandler(null);
    if (error is MissingPluginException) {
      throw UnsupportedError('This native SDK has no location transport hook.');
    }
    rethrow;
  }
}

Future<String> _dispatchBatch(
    MethodCall call, LocationTransport transport) async {
  if (call.method != 'send') throw MissingPluginException();
  final rows = call.arguments;
  if (rows is! List || rows.isEmpty) return DeliveryResult.retry.name;

  final records = <LocationRecord>[];
  for (final row in rows) {
    if (row case {'uuid': String id, 'payloadJson': String payload}
        when id.isNotEmpty && payload.isNotEmpty) {
      records.add((uuid: id, payloadJson: payload));
    } else {
      return DeliveryResult.retry.name;
    }
  }

  try {
    return (await transport.send(List.unmodifiable(records))).name;
  } catch (_) {
    // Avoid relaying application exceptions or payloads over the channel.
    return DeliveryResult.retry.name;
  }
}

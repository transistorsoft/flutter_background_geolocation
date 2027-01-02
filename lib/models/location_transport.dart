part of '../flutter_background_geolocation.dart';

/// One queued record. `uuid` remains stable across attempts, even if a custom
/// persistence template omits it from the read-only `payload`.
///
/// The payload reflects the persisted fields. This prototype supports JSON
/// objects only. An array template causes the entire batch to be retried.
typedef LocationRecord = ({String uuid, Map<String, dynamic> payload});

/// Only [DeliveryResult.accepted] acknowledges the whole batch. A retry may repeat records
/// already stored by the backend, so deduplicate by [LocationRecord] UUID.
enum DeliveryResult { accepted, retry }

/// Supplies one delivery attempt to [BackgroundGeolocation.ready].
/// The SDK retains responsibility for the queue, deadlines and retries.
///
/// With the default location schema and an app's generated unary gRPC client:
/// ```dart
/// Future<DeliveryResult> sendBatch(List<LocationRecord> batch) async {
///   final locations = batch.map((record) {
///     final coords = record.payload['coords'] as Map<String, dynamic>;
///     return LocationReport(
///       uuid: record.uuid,
///       latitude: (coords['latitude'] as num).toDouble(),
///       longitude: (coords['longitude'] as num).toDouble(),
///       accuracy: (coords['accuracy'] as num).toDouble(),
///     );
///   });
///   await client.report(ReportRequest(locations: locations));
///   // This RPC returns OK only after the server commits the entire batch.
///   return DeliveryResult.accepted;
/// }
///
/// await BackgroundGeolocation.ready(config, transport: LocationTransport(sendBatch));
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

  try {
    final records = <LocationRecord>[];
    for (final row in rows) {
      if (row case {'uuid': String id, 'payloadJson': String json}
          when id.isNotEmpty) {
        final payload = jsonDecode(json, reviver: _freezePayload);
        if (payload is! Map<String, dynamic>) return DeliveryResult.retry.name;
        records.add((uuid: id, payload: payload));
      } else {
        return DeliveryResult.retry.name;
      }
    }
    return (await transport.send(List.unmodifiable(records))).name;
  } catch (_) {
    // Avoid relaying application exceptions or payloads over the channel.
    return DeliveryResult.retry.name;
  }
}

// Keep the native queue's JSON representation private to the plugin.
Object? _freezePayload(Object? key, Object? value) => switch (value) {
      Map<String, dynamic> map => Map<String, dynamic>.unmodifiable(map),
      List list => List.unmodifiable(list),
      _ => value,
    };

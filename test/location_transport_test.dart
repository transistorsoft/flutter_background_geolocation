import 'package:flutter/services.dart';
import 'package:flutter_background_geolocation/flutter_background_geolocation.dart';
import 'package:flutter_test/flutter_test.dart';

const _path = 'com.transistorsoft/flutter_background_geolocation';
const _methods = MethodChannel('$_path/methods');
const _transport = MethodChannel('$_path/transport');
const _state = {
  'enabled': false,
  'isFirstBoot': true,
  'trackingMode': 1,
  'schedulerEnabled': false,
  'odometer': 0.0,
};
const _row = {
  'uuid': 'a',
  'payloadJson': '{"coords":{"latitude":45.5,"longitude":-73.6,"accuracy":5}}',
};

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  Future<Object?> send(List<Object?> batch) async {
    final reply = await messenger.handlePlatformMessage(
      _transport.name,
      _transport.codec.encodeMethodCall(MethodCall('send', batch)),
      null,
    );
    return reply == null ? null : _transport.codec.decodeEnvelope(reply);
  }

  tearDown(() {
    messenger.setMockMethodCallHandler(_methods, null);
    messenger.setMockMethodCallHandler(_transport, null);
    _transport.setMethodCallHandler(null);
  });

  test('ordinary ready still uses the original HTTP configuration', () async {
    final config = Config(http: HttpConfig(url: 'https://example.org/report'));
    final calls = <MethodCall>[];
    messenger.setMockMethodCallHandler(_methods, (call) async {
      calls.add(call);
      return _state;
    });
    final state = await BackgroundGeolocation.ready(config);
    expect(state.enabled, isFalse);
    expect(calls.single.method, 'ready');
    expect(calls.single.arguments, config.toMap());
    expect(await send([_row]), isNull);
  });

  test('native can retry the same batch until the sender accepts it', () async {
    final config = Config(http: HttpConfig(batchSync: true));
    final rows = [
      _row,
      {'uuid': 'b', 'payloadJson': '{"tags":["walk",null],"moving":true}'},
    ];
    final attempts = <List<LocationRecord>>[];
    messenger.setMockMethodCallHandler(_transport, (call) async {
      expect(call.method, 'ready');
      expect(call.arguments, config.toMap());
      // A pending batch can arrive as soon as native initialization begins.
      expect(await send(rows), 'retry');
      return _state;
    });

    await BackgroundGeolocation.ready(
      config,
      transport: LocationTransport((batch) async {
        attempts.add(batch);
        if (attempts.length == 1) return DeliveryResult.retry;
        return DeliveryResult.accepted;
      }),
    );

    expect(await send(rows), 'accepted');
    expect(attempts, hasLength(2));
    for (final batch in attempts) {
      expect(batch.map((r) => r.uuid), ['a', 'b']);
      final coords = batch.first.payload['coords'] as Map<String, dynamic>;
      expect(coords, {'latitude': 45.5, 'longitude': -73.6, 'accuracy': 5});
      expect(batch.last.payload, {
        'tags': ['walk', null],
        'moving': true,
      });
      expect(batch.clear, throwsUnsupportedError);
      expect(batch.first.payload.clear, throwsUnsupportedError);
      expect(coords.clear, throwsUnsupportedError);
      expect(
          (batch.last.payload['tags'] as List).clear, throwsUnsupportedError);
    }
  });

  test('invalid batches and sender exceptions return retry', () async {
    messenger.setMockMethodCallHandler(_transport, (_) async => _state);
    var calls = 0;
    await BackgroundGeolocation.ready(
      Config(),
      transport: LocationTransport((_) async {
        calls++;
        throw StateError('unavailable');
      }),
    );
    expect(await send([]), 'retry');
    for (final invalid in [
      {'uuid': 'bad'},
      {..._row, 'uuid': ''},
      {..._row, 'payloadJson': '{'},
      {..._row, 'payloadJson': '[45.5,-73.6]'},
      {..._row, 'payloadJson': 'null'},
    ]) {
      expect(await send([_row, invalid]), 'retry');
    }
    expect(calls, 0);
    expect(await send([_row]), 'retry');
    expect(calls, 1);
  });

  test('rejects conflicting destinations before registration', () async {
    final config = Config(http: HttpConfig(url: 'https://example.org'));
    final transport = LocationTransport((_) async => DeliveryResult.accepted);
    await expectLater(
      BackgroundGeolocation.ready(config, transport: transport),
      throwsArgumentError,
    );
    expect(await send([_row]), isNull);
  });

  test('a missing hook detaches the sender without falling back to HTTP',
      () async {
    messenger.setMockMethodCallHandler(_methods, (call) async {
      fail('Unexpected HTTP initialization: ${call.method}');
    });
    final transport = LocationTransport((_) async => DeliveryResult.accepted);
    await expectLater(
      BackgroundGeolocation.ready(Config(), transport: transport),
      throwsUnsupportedError,
    );
    expect(await send([_row]), isNull);
  });
}

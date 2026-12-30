import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'guard_sound_stub.dart' if (dart.library.js_interop) 'guard_sound_web.dart';

/// What the guard's screens need from the phone: the alarm of an SOS and the
/// QR scanner. Native part: GuardTools.kt.
class GuardDevice {
  GuardDevice._();

  static const _channel = MethodChannel('jannet/guard');
  static bool get _android => !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

  /// Rings until [alarmOff]. Never throws.
  static Future<void> alarmOn() => _alarm('alarmOn', webAlarmOn);
  static Future<void> alarmOff() => _alarm('alarmOff', webAlarmOff);

  static Future<void> _alarm(String method, void Function() onWeb) async {
    try {
      if (kIsWeb) return onWeb();
      if (_android) await _channel.invokeMethod<void>(method);
    } catch (_) {
      // Without sound the red page still shows.
    }
  }

  /// Scanning works in the Android app; elsewhere the code is typed.
  static bool get canScan => _android;

  /// The text of a QR code, or null when the person went back. Throws a
  /// [PlatformException] when this phone has no scanner.
  static Future<String?> scan() => _channel.invokeMethod<String>('scan');
}

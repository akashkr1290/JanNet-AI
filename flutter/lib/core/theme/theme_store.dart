import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'jan_tokens.dart';

/// Light (blue), dark (green), or whatever the phone or browser uses.
enum ThemeChoice {
  device('Same as device'),
  light('Light'),
  dark('Dark');

  /// English label; shown translated.
  final String label;
  const ThemeChoice(this.label);
}

/// The theme chosen on this device. It is kept on the device, not in the
/// account: a person may want dark on the phone and light at work.
class ThemeStore {
  ThemeStore._();
  static final ThemeStore instance = ThemeStore._();

  static const _key = 'nagrikconnect_theme_v1';
  final _storage = const FlutterSecureStorage();

  final ValueNotifier<ThemeChoice> choice = ValueNotifier<ThemeChoice>(ThemeChoice.device);

  /// Applies the stored choice, if any. Never throws.
  Future<void> load() async {
    try {
      final stored = await _storage.read(key: _key);
      for (final c in ThemeChoice.values) {
        if (c.name == stored) choice.value = c;
      }
    } catch (_) {
      // Best effort: the app follows the device.
    }
  }

  /// Changes the theme everywhere and remembers it on this device.
  Future<void> choose(ThemeChoice value) async {
    choice.value = value;
    try {
      await _storage.write(key: _key, value: value.name);
    } catch (_) {
      // Best effort.
    }
  }

  /// The palette for the choice on a device that uses [device] brightness.
  JanPalette paletteFor(Brightness device) => switch (choice.value) {
        ThemeChoice.light => JanPalette.light,
        ThemeChoice.dark => JanPalette.dark,
        ThemeChoice.device => device == Brightness.dark ? JanPalette.dark : JanPalette.light,
      };
}

import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;

import '../api/api_config.dart';

/// A newer Android app on our own server (written by the release build, see
/// docs/APP_UPDATE.md).
class AppUpdate {
  final int build;
  final String version;

  /// Processor type (arm64-v8a, armeabi-v7a) to that file's address and SHA-256.
  final Map<String, ({String url, String sha256, int size})> files;
  const AppUpdate({required this.build, required this.version, required this.files});

  /// Number of this build; 0 for a build that did not come from a release.
  static const thisBuild = int.fromEnvironment('APP_BUILD');

  static const _base = '${ApiConfig.baseUrl}/public/app';

  /// Null when [text] is not a newer build than [current].
  static AppUpdate? newerThan(int current, String text) {
    final json = jsonDecode(text) as Map<String, dynamic>;
    final build = (json['build'] as num?)?.toInt() ?? 0;
    if (current <= 0 || build <= current) return null;
    final files = {
      for (final MapEntry(key: abi, :value) in (json['files'] as Map<String, dynamic>).entries)
        abi: (
          url: '$_base/${(value as Map<String, dynamic>)['name']}',
          sha256: value['sha256'] as String,
          size: (value['size'] as num).toInt(),
        ),
    };
    return AppUpdate(build: build, version: json['version'] as String? ?? '', files: files);
  }

  /// The newer app, or null (also on the web, on iOS, offline, and when the server has none).
  static Future<AppUpdate?> check() async {
    if (kIsWeb || defaultTargetPlatform != TargetPlatform.android || thisBuild == 0) return null;
    try {
      final answer = await http.get(Uri.parse('$_base/latest.json')).timeout(const Duration(seconds: 10));
      return answer.statusCode == 200 ? newerThan(thisBuild, answer.body) : null;
    } catch (_) {
      return null;
    }
  }

  static const _channel = MethodChannel('jannet/update');

  /// Downloads and starts the installation. Answers 'PERMISSION' when Android
  /// first needs the person to allow installs from this app (its settings page
  /// is then open), 'STARTED' when Android takes over, and 'CANCELLED' when the
  /// person said no. Throws [PlatformException] when it failed.
  Future<String> install(ValueChanged<double> onProgress) async {
    _channel.setMethodCallHandler((call) async {
      if (call.method == 'progress') onProgress((call.arguments as num).toDouble());
    });
    final answer = await _channel.invokeMethod<String>('install', {
      for (final MapEntry(key: abi, :value) in files.entries) abi: {'url': value.url, 'sha256': value.sha256},
    });
    return answer ?? 'STARTED';
  }
}

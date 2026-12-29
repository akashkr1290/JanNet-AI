import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;

import '../../features/notifications/notification_api.dart';
import '../api/api_config.dart';

/// Messages on the phone while the app is closed (Android). Our server says
/// which Firebase project to use (push.json, docs/PHONE_MESSAGES.md); without
/// that file, on the web and offline nothing happens. Native part: PushMessages.kt.
class PushMessages {
  PushMessages._();

  static const _channel = MethodChannel('jannet/push');
  static const _file = '${ApiConfig.baseUrl}/public/app/push.json';

  static bool get _android => !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

  /// The four values the native part needs, or null when one is missing.
  static Map<String, String>? values(String text) {
    final json = jsonDecode(text);
    if (json is! Map<String, dynamic>) return null;
    final values = {
      for (final key in const ['appId', 'apiKey', 'projectId', 'senderId'])
        if (json[key] is String && (json[key] as String).isNotEmpty) key: json[key] as String,
    };
    return values.length == 4 ? values : null;
  }

  /// After signing in and at every start: this phone gets the messages of this person. Never throws.
  static Future<void> start() async {
    if (!_android) return;
    try {
      final answer = await http.get(Uri.parse(_file)).timeout(const Duration(seconds: 10));
      final project = answer.statusCode == 200 ? values(answer.body) : null;
      if (project == null) return;
      final token = await _channel.invokeMethod<String>('start', project);
      if (token != null) await NotificationApi.instance.registerPhone(token);
    } catch (_) {
      // The list behind the bell still has every message.
    }
  }

  /// Signing out: this phone gets no more messages of this person. Never throws.
  static Future<void> stop() async {
    if (!_android) return;
    try {
      await _channel.invokeMethod<void>('stop').timeout(const Duration(seconds: 4));
    } catch (_) {
      // Offline: the next person who signs in here takes the phone over on the server.
    }
  }
}

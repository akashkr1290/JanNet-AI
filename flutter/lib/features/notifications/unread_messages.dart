import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'notification_api.dart';

/// Is there a message newer than the last one seen on this device? The server
/// has no "read" mark, so the newest number seen is kept here.
class UnreadMessages {
  UnreadMessages._();
  static final UnreadMessages instance = UnreadMessages._();

  static const _key = 'mynivjan_last_message_v1';
  final _storage = const FlutterSecureStorage();
  final ValueNotifier<bool> any = ValueNotifier<bool>(false);
  int _newest = 0;

  /// Looks for new messages. Never throws.
  Future<void> check() async {
    try {
      final latest = await NotificationApi.instance.list(pageSize: 1);
      _newest = latest.isEmpty ? 0 : latest.first.notificationId;
      final seen = int.tryParse(await _storage.read(key: _key) ?? '') ?? 0;
      any.value = _newest > seen;
    } catch (_) {
      // Offline: keep what is shown.
    }
  }

  /// The list was opened.
  Future<void> seen() async {
    any.value = false;
    try {
      if (_newest > 0) await _storage.write(key: _key, value: '$_newest');
    } catch (_) {
      // Best effort: the dot comes back once.
    }
  }
}

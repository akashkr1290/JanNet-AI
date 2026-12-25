import 'package:flutter/foundation.dart';

/// Why the server ended this device's sign-in.
enum SessionEnd {
  /// The account was opened on another device (one device at a time, V41).
  openedElsewhere,

  /// The saved sign-in is no longer valid: not used for several days, the
  /// password was changed, or an Admin ended it.
  expired,
}

/// Tells the app that the server refused to renew the sign-in, so it can show
/// the reason and the sign-in screen. ApiClient reports it; main.dart listens.
/// Never used for a weak connection or a busy server: those keep the session.
class SessionEvents {
  SessionEvents._();
  static final SessionEvents instance = SessionEvents._();

  final ValueNotifier<SessionEnd?> ended = ValueNotifier<SessionEnd?>(null);

  void report(SessionEnd reason) => ended.value = reason;

  /// The waiting event (once), or null.
  SessionEnd? take() {
    final value = ended.value;
    if (value != null) ended.value = null;
    return value;
  }
}

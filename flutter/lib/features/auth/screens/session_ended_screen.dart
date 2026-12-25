import 'package:flutter/material.dart' hide Text;

import '../../../core/auth/session_events.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../auth_navigation.dart';
import '../widgets/auth_layout.dart';

/// Shown when the server ended this device's sign-in, with the reason. The
/// only case where the app leaves the signed-in pages by itself.
class SessionEndedScreen extends StatelessWidget {
  final SessionEnd reason;
  const SessionEndedScreen({super.key, required this.reason});

  @override
  Widget build(BuildContext context) {
    final elsewhere = reason == SessionEnd.openedElsewhere;
    return JanAuthLayout(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          JanAuthHeader(
            title: elsewhere ? 'You are signed out on this device' : 'Please sign in again',
            subtitle: elsewhere
                ? 'Your account was opened on another device. One account works on one device at a time.'
                : 'Your sign-in on this device has ended. This happens after several days without use or when the password is changed.',
          ),
          if (elsewhere)
            const Text(
              'If this was not you, set a new password with Forgot Password on the sign-in screen.',
              textAlign: TextAlign.center,
              style: TextStyle(color: JanColors.slate, fontSize: 15, height: 1.4),
            ),
          const SizedBox(height: JanSpace.xl),
          FilledButton(
            onPressed: () => openSignIn(Navigator.of(context)),
            child: const Text('Sign in on this device'),
          ),
        ],
      ),
    );
  }
}

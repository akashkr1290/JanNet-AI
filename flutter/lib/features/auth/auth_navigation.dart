import 'package:flutter/material.dart' hide Text;

import '../../core/l10n/tr_text.dart';
import '../landing/landing_screen.dart';
import 'auth_api.dart';
import 'screens/login_screen.dart';

/// Opens [screen] as the only page, so Back can never return to the pages of
/// the previous state (the landing page behind a signed-in home, or a
/// signed-in page behind the sign-in form). In a browser the address becomes
/// the plain one again, so a reload does not reopen an invitation link.
void openAsOnlyPage(NavigatorState navigator, Widget screen) => navigator.pushAndRemoveUntil(
    MaterialPageRoute(settings: const RouteSettings(name: Navigator.defaultRouteName), builder: (_) => screen),
    (_) => false);

/// The sign-in form over the landing page: Back from it goes one step back.
void openSignIn(NavigatorState navigator) {
  openAsOnlyPage(navigator, const LandingScreen());
  navigator.push(MaterialPageRoute(builder: (_) => const LoginScreen()));
}

/// The Sign out button of every home screen. Asks first, so a wrong tap never
/// signs anyone out.
Future<void> confirmSignOut(BuildContext context) async {
  final navigator = Navigator.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: const Text('Sign out?'),
      content: const Text('You will need your password to sign in again.'),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Stay signed in')),
        FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Sign out')),
      ],
    ),
  );
  if (confirmed != true) return;
  await AuthApi.instance.logout();
  if (navigator.mounted) openSignIn(navigator);
}

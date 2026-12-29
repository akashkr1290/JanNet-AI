import 'package:flutter/widgets.dart';

import 'first_page_stub.dart' if (dart.library.js_interop) 'first_page_web.dart' as impl;

/// What a visitor can do on the website's 3D first page.
class FirstPageActions {
  /// The visitor is signed in already: the page hides Sign in.
  final bool signedIn;
  final VoidCallback onCivic;
  final VoidCallback onSociety;
  final VoidCallback onSignIn;
  final VoidCallback onPrivacy;
  final VoidCallback onTerms;

  /// The browser cannot show the 3D page (no WebGL, or the page did not load).
  final VoidCallback onUnavailable;

  const FirstPageActions({
    required this.signedIn,
    required this.onCivic,
    required this.onSociety,
    required this.onSignIn,
    required this.onPrivacy,
    required this.onTerms,
    required this.onUnavailable,
  });
}

/// True on the website; the Android app always shows the drawn first page.
bool get firstPageAvailable => impl.available;

/// The 3D page from web/first_page/. Only call it when [firstPageAvailable].
Widget firstPage(FirstPageActions actions) => impl.build(actions);

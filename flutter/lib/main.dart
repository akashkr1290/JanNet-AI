import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import 'core/app_preferences.dart';
import 'core/auth/session_events.dart';
import 'core/l10n/app_strings.dart';
import 'core/l10n/language_store.dart';
import 'core/theme/jan_theme.dart';
import 'core/theme/jan_tokens.dart';
import 'core/theme/theme_store.dart';
import 'core/widgets/jan_logo.dart';
import 'core/widgets/jan_surfaces.dart';
import 'features/auth/auth_api.dart';
import 'features/auth/auth_navigation.dart';
import 'features/auth/screens/session_ended_screen.dart';
import 'features/home_router.dart';
import 'features/landing/landing_screen.dart';
import 'features/onboarding/onboarding_screen.dart';
import 'features/onboarding/onboarding_store.dart';
import 'features/society/invitation_api.dart';
import 'features/society/invitation_screen.dart';
import 'features/society/society_api.dart';
import 'features/settings/screens/privacy_policy_screen.dart';
import 'core/l10n/tr_text.dart';

void main() {
  runApp(const JannetApp());
}

class JannetApp extends StatefulWidget {
  const JannetApp({super.key});

  @override
  State<JannetApp> createState() => _JannetAppState();
}

class _JannetAppState extends State<JannetApp> with WidgetsBindingObserver {
  final _navigator = GlobalKey<NavigatorState>();

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _usePalette();
    ThemeStore.instance.choice.addListener(_themeChanged);
    AppStrings.currentLanguage.addListener(_redrawAll);
    SessionEvents.instance.ended.addListener(_sessionEnded);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    ThemeStore.instance.choice.removeListener(_themeChanged);
    AppStrings.currentLanguage.removeListener(_redrawAll);
    SessionEvents.instance.ended.removeListener(_sessionEnded);
    super.dispose();
  }

  /// The server ended this device's sign-in: say why, then offer to sign in.
  void _sessionEnded() {
    final navigator = _navigator.currentState;
    if (navigator == null) return;
    final reason = SessionEvents.instance.take();
    if (reason == null) return;
    SocietySession.instance.clear();
    openAsOnlyPage(navigator, SessionEndedScreen(reason: reason));
  }

  /// The phone or browser switched between light and dark.
  @override
  void didChangePlatformBrightness() => _themeChanged();

  void _usePalette() => JanColors.use(
      ThemeStore.instance.paletteFor(WidgetsBinding.instance.platformDispatcher.platformBrightness));

  void _themeChanged() {
    final before = JanColors.palette;
    _usePalette();
    if (JanColors.palette == before) return;
    setState(() {}); // a new ThemeData for the Material widgets
    _redrawAll(); // and every widget that reads JanColors
  }

  /// A language or theme change redraws every screen on the stack (also the
  /// ones built with const widgets), so everything switches at once and no
  /// screen loses its state or place.
  void _redrawAll() {
    void rebuild(Element element) {
      element.markNeedsBuild();
      element.visitChildren(rebuild);
    }

    WidgetsBinding.instance.rootElement?.visitChildren(rebuild);
  }

  @override
  Widget build(BuildContext context) {
    // Gap-backlog Patch 46: the saved high-contrast setting is applied app-wide.
    // Text size follows the OS accessibility setting (no textScaler clamp).
    return LangScope(
      language: AppStrings.currentLanguage,
      child: _buildApp(),
    );
  }

  Widget _buildApp() {
    return ValueListenableBuilder<bool>(
      valueListenable: AppPreferences.highContrast,
      builder: (context, highContrast, _) => MaterialApp(
        title: 'NagrikConnect',
        navigatorKey: _navigator,
        debugShowCheckedModeBanner: false,
        // UI redesign: the NagrikConnect design system (lib/core/theme). The
        // high-contrast setting keeps the same components with deeper
        // text, borders and interactive colours.
        theme: JanTheme.current(highContrast: highContrast),
        themeAnimationDuration: Duration.zero, // colours outside the theme switch at once too
        // Clock and battery icons stay readable on screens without an app bar.
        builder: (context, child) => AnnotatedRegion<SystemUiOverlayStyle>(
          value: JanColors.isDark ? SystemUiOverlayStyle.light : SystemUiOverlayStyle.dark,
          child: child ?? const SizedBox.shrink(),
        ),
        home: const _StartupGate(),
        // Real addresses for the legal pages (/#/privacy and /#/terms on the
        // web), so they can be linked from outside the app.
        routes: {
          '/privacy': (_) => const PrivacyPolicyScreen(),
          '/terms': (_) => const TermsOfUseScreen(),
        },
        // Staff invitation links: /#/join/XXXX-XXXX-XXXX.
        onGenerateRoute: (settings) {
          final code = InvitationCode.fromRoute(settings.name);
          return code == null
              ? null
              : MaterialPageRoute(settings: settings, builder: (_) => InvitationScreen(code: code));
        },
      ),
    );
  }
}

/// Minimal splash/routing gate - if a token is already stored, skip
/// straight to the role-appropriate home shell (Phase 12: Citizen vs
/// Officer/Department Head, via resolveHomeScreen); otherwise show the
/// login screen. No token-expiry check here - ApiClient's refresh-on-401
/// handles an expired access token transparently on the first real API
/// call; a fully expired refresh token still routes back to LoginScreen at
/// that point via AuthApi's logout-on-refresh-failure path in
/// ApiClient._tryRefresh.
///
/// Post-UI gap fix - first-launch onboarding:
///  * signed in                        -> home (onboarding never shown)
///  * signed out, onboarding not done  -> OnboardingScreen -> LandingScreen
///  * signed out, onboarding done      -> LandingScreen (-> Login / Register)
/// The startup checks now run once (initState) instead of on every rebuild,
/// so a theme change (high contrast) no longer re-runs them.
class _StartupGate extends StatefulWidget {
  const _StartupGate();

  @override
  State<_StartupGate> createState() => _StartupGateState();
}

class _StartupGateState extends State<_StartupGate> {
  late final Future<Widget> _start = _decide();

  Future<Widget> _decide() async {
    await LanguageStore.instance.load();
    await ThemeStore.instance.load();
    if (await AuthApi.instance.isLoggedIn) {
      return resolveHomeScreen();
    }
    if (!await OnboardingStore.instance.isCompleted) {
      return OnboardingScreen(onFinished: _finishOnboarding);
    }
    return const LandingScreen();
  }

  Future<void> _finishOnboarding() async {
    await OnboardingStore.instance.markCompleted();
    if (!mounted) return;
    Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const LandingScreen()));
  }

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<Widget>(
      future: _start,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) {
          return const _SplashScreen();
        }
        return snapshot.data ?? const LandingScreen();
      },
    );
  }
}

/// UI redesign: the NagrikConnect mark, wordmark and tagline on
/// the city backdrop while the session is checked. Shown only for as long
/// as the startup checks above take.
class _SplashScreen extends StatelessWidget {
  const _SplashScreen();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: JanBackdrop(
        child: Center(
          child: Semantics(
            label: trs('NagrikConnect is starting'),
            liveRegion: true,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                const JanLogoMark(size: 96),
                const SizedBox(height: JanSpace.lg),
                const JanLogo(showMark: false, fontSize: 34),
                const SizedBox(height: JanSpace.xs),
                Text(
                  'Report civic issues. Track the fix.',
                  style: TextStyle(color: JanColors.muted, fontSize: 17, letterSpacing: 0.4),
                ),
                const SizedBox(height: JanSpace.xxl),
                const SizedBox(width: 28, height: 28, child: CircularProgressIndicator(strokeWidth: 3)),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

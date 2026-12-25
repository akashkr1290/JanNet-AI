import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/platform_status.dart';
import 'package:jannet_ai/core/theme/jan_theme.dart';
import 'package:jannet_ai/core/theme/jan_tokens.dart';
import 'package:jannet_ai/core/theme/theme_store.dart';
import 'package:jannet_ai/core/widgets/jan_theme_button.dart';
import 'package:jannet_ai/main.dart';

double _contrast(Color a, Color b) {
  final x = a.computeLuminance(), y = b.computeLuminance();
  return ((x > y ? x : y) + 0.05) / ((x > y ? y : x) + 0.05);
}

void main() {
  tearDown(() {
    ThemeStore.instance.choice.value = ThemeChoice.device;
    JanColors.use(JanPalette.light);
  });

  test('the theme follows the device until a person chooses one', () async {
    FlutterSecureStorage.setMockInitialValues({});
    final store = ThemeStore.instance;
    expect(store.paletteFor(Brightness.light), JanPalette.light);
    expect(store.paletteFor(Brightness.dark), JanPalette.dark);

    await store.choose(ThemeChoice.dark);
    expect(store.paletteFor(Brightness.light), JanPalette.dark);

    store.choice.value = ThemeChoice.device; // a new start of the app
    await store.load();
    expect(store.choice.value, ThemeChoice.dark);
  });

  test('text is readable in both themes', () {
    for (final p in [JanPalette.light, JanPalette.dark]) {
      final pairs = <String, (Color, Color)>{
        'text on page': (p.ink, p.background),
        'text on card': (p.ink, p.card),
        'small text on page': (p.muted, p.background),
        'small text on card': (p.muted, p.card),
        'hint in a field': (p.muted, p.inset),
        'main colour on page': (p.primary, p.background),
        'main button': (p.onPrimary, p.primary),
        'done': (p.teal, p.tealLight),
        'waiting': (p.amberDark, p.amberLight),
        'overdue': (p.orangeDark, p.orangeLight),
        'error': (p.error, p.errorLight),
        'white on a dark panel': (JanColors.white, p.contrast),
      };
      pairs.forEach((name, c) {
        expect(_contrast(c.$1, c.$2), greaterThanOrEqualTo(4.5), reason: '${p.brightness.name}: $name');
      });
    }
  });

  test('the Material theme takes the brightness and colour of the palette', () {
    for (final p in [JanPalette.light, JanPalette.dark]) {
      JanColors.use(p);
      for (final highContrast in [false, true]) {
        final theme = JanTheme.current(highContrast: highContrast);
        expect(theme.brightness, p.brightness);
        expect(theme.scaffoldBackgroundColor, p.background);
      }
    }
  });

  testWidgets('the button on the first page switches the whole app', (tester) async {
    FlutterSecureStorage.setMockInitialValues({'jannet_onboarding_done_v1': 'true'});
    tester.view.physicalSize = const Size(1200, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);

    await tester.pumpWidget(const JannetApp());
    for (var i = 0; i < 10; i++) {
      await tester.pump(const Duration(milliseconds: 200)); // the page has endless motion: no pumpAndSettle
    }
    expect(find.byType(JanThemeButton), findsOneWidget);
    expect(JanColors.isDark, isFalse);

    await tester.tap(find.byTooltip('Use dark theme'));
    await tester.pump();
    expect(JanColors.isDark, isTrue);
    expect(find.byTooltip('Use light theme'), findsOneWidget);
    expect(Theme.of(tester.element(find.byType(JanThemeButton))).brightness, Brightness.dark);

    PlatformStatusService.instance.stop();
  });
}

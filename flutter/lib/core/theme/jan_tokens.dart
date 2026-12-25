import 'package:flutter/material.dart';

/// NagrikConnect design tokens - the single source of truth for colour,
/// spacing, radius, elevation and breakpoints. Two palettes, approved by the
/// team on 25 Dec 2026: light = light blue, dark = green.
///
/// Accessibility: every text colour was measured against the page and all
/// surfaces of its own palette, on its own tint, and [JanPalette.onPrimary]
/// on every strong colour. All pairs are at least 4.5:1 (WCAG AA).
@immutable
class JanPalette {
  final Brightness brightness;

  /// Buttons, links, selected state.
  final Color primary;

  /// Text and icons on [primary], [teal], [error], [amberDark] and [orangeDark].
  final Color onPrimary;

  /// Quiet tint behind primary text and icons.
  final Color primaryLight;

  /// Darker end of the primary button gradient.
  final Color primaryDeep;

  /// Decoration only, never text.
  final Color sky;

  /// Bright brand colour. Decoration only, never text.
  final Color brand;

  /// Glows and small accents on [contrast]. Never text on the page.
  final Color glow;

  /// Marigold accent (logo, landing page).
  final Color hot;

  /// Panels that stay dark in both themes; they carry [white] text.
  final Color contrast;

  /// Darker end of a [contrast] gradient.
  final Color contrastDeep;

  /// Secondary text on [contrast].
  final Color onContrastSoft;

  /// Done: resolved, approved, completed. A clear green, apart from the action colour.
  final Color teal;
  final Color tealLight;

  /// Decoration, with dark text on it.
  final Color amber;

  /// Waiting and warnings, as text.
  final Color amberDark;
  final Color amberLight;

  /// Field error outline.
  final Color orange;

  /// Escalated, as text.
  final Color orangeDark;
  final Color orangeLight;
  final Color error;
  final Color errorLight;

  /// The page.
  final Color background;

  /// Raised surfaces: cards, dialogs, sheets.
  final Color surface;

  /// The brightest surface: photo tiles, option rows, map buttons.
  final Color card;
  final Color surfaceAlt;

  /// Pressed-in fields.
  final Color inset;

  /// Frosted glass; always used with an alpha.
  final Color glass;

  /// Rim of glass; always used with an alpha.
  final Color glassEdge;

  /// Thin light edge of raised cards.
  final Color rim;

  /// Light from the top left on raised surfaces.
  final Color neuLight;

  /// Shade to the bottom right of raised surfaces.
  final Color neuDark;

  /// Shadow colour; always used with an alpha.
  final Color shade;

  /// Soft wash behind banners and the landing hero.
  final Color washTop;
  final Color washEnd;

  /// Headings and strong icons.
  final Color navy;

  /// Body text.
  final Color ink;
  final Color slate;

  /// Secondary text.
  final Color muted;
  final Color border;
  final Color divider;
  final Color skeleton;

  const JanPalette({
    required this.brightness,
    required this.primary,
    required this.onPrimary,
    required this.primaryLight,
    required this.primaryDeep,
    required this.sky,
    required this.brand,
    required this.glow,
    required this.hot,
    required this.contrast,
    required this.contrastDeep,
    required this.onContrastSoft,
    required this.teal,
    required this.tealLight,
    required this.amber,
    required this.amberDark,
    required this.amberLight,
    required this.orange,
    required this.orangeDark,
    required this.orangeLight,
    required this.error,
    required this.errorLight,
    required this.background,
    required this.surface,
    required this.card,
    required this.surfaceAlt,
    required this.inset,
    required this.glass,
    required this.glassEdge,
    required this.rim,
    required this.neuLight,
    required this.neuDark,
    required this.shade,
    required this.washTop,
    required this.washEnd,
    required this.navy,
    required this.ink,
    required this.slate,
    required this.muted,
    required this.border,
    required this.divider,
    required this.skeleton,
  });

  bool get isDark => brightness == Brightness.dark;

  static const JanPalette light = JanPalette(
    brightness: Brightness.light,
    primary: Color(0xFF0F4FD8),
    onPrimary: Color(0xFFFFFFFF),
    primaryLight: Color(0xFFD6E5FF),
    primaryDeep: Color(0xFF0A3FAE),
    sky: Color(0xFF5C9FFF),
    brand: Color(0xFF2F7BFF),
    glow: Color(0xFF9CC5FF),
    hot: Color(0xFFFFA81F),
    contrast: Color(0xFF0A2A7A),
    contrastDeep: Color(0xFF071D5A),
    onContrastSoft: Color(0xFFD6E5FF),
    teal: Color(0xFF17693F),
    tealLight: Color(0xFFD9F2E4),
    amber: Color(0xFFFFA81F),
    amberDark: Color(0xFF825207),
    amberLight: Color(0xFFFFF0D6),
    orange: Color(0xFFE07B24),
    orangeDark: Color(0xFF96490A),
    orangeLight: Color(0xFFFCE9D8),
    error: Color(0xFFB3261E),
    errorLight: Color(0xFFFCE8E6),
    background: Color(0xFFEAF1FF),
    surface: Color(0xFFF8FBFF),
    card: Color(0xFFFFFFFF),
    surfaceAlt: Color(0xFFF0F5FF),
    inset: Color(0xFFDCE7FB),
    glass: Color(0xFFFFFFFF),
    glassEdge: Color(0xFFFFFFFF),
    rim: Color(0x99FFFFFF),
    neuLight: Color(0xF2FFFFFF),
    neuDark: Color(0x8C9DB3DB),
    shade: Color(0xFF9DB3DB),
    washTop: Color(0xFFD6E5FF),
    washEnd: Color(0xFFE3EDFF),
    navy: Color(0xFF0B1B3F),
    ink: Color(0xFF0B1B3F),
    slate: Color(0xFF33466F),
    muted: Color(0xFF475A82),
    border: Color(0xFFC3D3F0),
    divider: Color(0xFFD3DFF5),
    skeleton: Color(0xFFD5E1F7),
  );

  static const JanPalette dark = JanPalette(
    brightness: Brightness.dark,
    primary: Color(0xFF2FD6C4),
    onPrimary: Color(0xFF04211F),
    primaryLight: Color(0xFF12403F),
    primaryDeep: Color(0xFF1FAE9F),
    sky: Color(0xFF2FD6C4),
    brand: Color(0xFF2FD6C4),
    glow: Color(0xFF7FE9DD),
    hot: Color(0xFFFFB23E),
    contrast: Color(0xFF0B3F3B),
    contrastDeep: Color(0xFF082E2B),
    onContrastSoft: Color(0xFFCDEBE7),
    teal: Color(0xFF8FE08A),
    tealLight: Color(0xFF1B3B26),
    amber: Color(0xFFFFB23E),
    amberDark: Color(0xFFFFC56B),
    amberLight: Color(0xFF3D2E10),
    orange: Color(0xFFFFA05A),
    orangeDark: Color(0xFFFFB07A),
    orangeLight: Color(0xFF44291A),
    error: Color(0xFFFF9E96),
    errorLight: Color(0xFF472422),
    background: Color(0xFF0D1B20),
    surface: Color(0xFF15282E),
    card: Color(0xFF1A3037),
    surfaceAlt: Color(0xFF12262B),
    inset: Color(0xFF0A1519),
    glass: Color(0xFF1D363D),
    glassEdge: Color(0xFF4C6F76),
    rim: Color(0x1FFFFFFF),
    neuLight: Color(0x0DFFFFFF),
    neuDark: Color(0x73000000),
    shade: Color(0xFF000000),
    washTop: Color(0xFF12363A),
    washEnd: Color(0xFF102A30),
    navy: Color(0xFFF2FBFA),
    ink: Color(0xFFF2FBFA),
    slate: Color(0xFFD0E2E1),
    muted: Color(0xFFA9C2C1),
    border: Color(0xFF35525A),
    divider: Color(0xFF2A434A),
    skeleton: Color(0xFF1E353B),
  );
}

/// The colours of the palette in use. Widgets read them while building;
/// main.dart redraws every screen when [JanColors.use] changes the palette.
///
/// They are not constants, so an expression that uses them cannot be `const`.
/// Without the app around it (widget tests) the light palette is used.
class JanColors {
  JanColors._();

  static JanPalette _palette = JanPalette.light;
  static JanPalette get palette => _palette;
  static void use(JanPalette palette) => _palette = palette;

  static bool get isDark => _palette.isDark;

  /// Always white: on [contrast] panels, photos and maps.
  static const Color white = Color(0xFFFFFFFF);

  static Color get primary => _palette.primary;
  static Color get onPrimary => _palette.onPrimary;
  static Color get primaryLight => _palette.primaryLight;
  static Color get primaryDeep => _palette.primaryDeep;
  static Color get sky => _palette.sky;
  static Color get brand => _palette.brand;
  static Color get glow => _palette.glow;
  static Color get hot => _palette.hot;
  static Color get contrast => _palette.contrast;
  static Color get contrastDeep => _palette.contrastDeep;
  static Color get onContrastSoft => _palette.onContrastSoft;
  static Color get teal => _palette.teal;
  static Color get tealLight => _palette.tealLight;
  static Color get amber => _palette.amber;
  static Color get amberDark => _palette.amberDark;
  static Color get amberLight => _palette.amberLight;
  static Color get orange => _palette.orange;
  static Color get orangeDark => _palette.orangeDark;
  static Color get orangeLight => _palette.orangeLight;
  static Color get error => _palette.error;
  static Color get errorLight => _palette.errorLight;
  static Color get background => _palette.background;
  static Color get surface => _palette.surface;
  static Color get card => _palette.card;
  static Color get surfaceAlt => _palette.surfaceAlt;
  static Color get inset => _palette.inset;
  static Color get glass => _palette.glass;
  static Color get glassEdge => _palette.glassEdge;
  static Color get rim => _palette.rim;
  static Color get neuLight => _palette.neuLight;
  static Color get neuDark => _palette.neuDark;
  static Color get shade => _palette.shade;
  static Color get washTop => _palette.washTop;
  static Color get washEnd => _palette.washEnd;
  static Color get navy => _palette.navy;
  static Color get ink => _palette.ink;
  static Color get slate => _palette.slate;
  static Color get muted => _palette.muted;
  static Color get border => _palette.border;
  static Color get divider => _palette.divider;
  static Color get skeleton => _palette.skeleton;

  // Meanings
  static Color get success => teal;
  static Color get successLight => tealLight;
  static Color get warning => amberDark;
  static Color get warningLight => amberLight;
  static Color get info => primary;
  static Color get infoLight => primaryLight;
}

/// 4-point spacing scale.
class JanSpace {
  JanSpace._();
  static const double xxs = 4;
  static const double xs = 8;
  static const double sm = 12;
  static const double md = 16;
  static const double lg = 20;
  static const double xl = 24;
  static const double xxl = 32;
  static const double xxxl = 48;
}

class JanRadius {
  JanRadius._();
  static const double sm = 12;
  static const double md = 16;
  static const double lg = 22;
  static const double xl = 28;

  static const BorderRadius smAll = BorderRadius.all(Radius.circular(sm));
  static const BorderRadius mdAll = BorderRadius.all(Radius.circular(md));
  static const BorderRadius lgAll = BorderRadius.all(Radius.circular(lg));
  static const BorderRadius xlAll = BorderRadius.all(Radius.circular(xl));
}

class JanShadows {
  JanShadows._();

  /// Soft lift: light from the top left, shade to the bottom right. Looks best
  /// on surfaces close to the colour of the page.
  static List<BoxShadow> get card => [
        BoxShadow(color: JanColors.neuLight, blurRadius: 14, offset: const Offset(-6, -6)),
        BoxShadow(color: JanColors.neuDark, blurRadius: 14, offset: const Offset(6, 6)),
      ];

  static List<BoxShadow> get raised => [
        BoxShadow(color: JanColors.neuLight, blurRadius: 20, offset: const Offset(-8, -8)),
        BoxShadow(color: JanColors.shade.withValues(alpha: 0.55), blurRadius: 22, offset: const Offset(8, 10)),
      ];

  /// Glow under primary call-to-action buttons.
  static List<BoxShadow> get primaryGlow => [
        BoxShadow(color: JanColors.primary.withValues(alpha: 0.35), blurRadius: 18, offset: const Offset(0, 8)),
      ];

  /// Lifted card on hover / selection.
  static List<BoxShadow> get lifted => [
        BoxShadow(color: JanColors.neuLight, blurRadius: 22, offset: const Offset(-8, -8)),
        BoxShadow(color: JanColors.shade.withValues(alpha: 0.5), blurRadius: 26, offset: const Offset(10, 12)),
        BoxShadow(color: JanColors.brand.withValues(alpha: 0.15), blurRadius: 30, offset: const Offset(0, 10)),
      ];
}

/// Layout breakpoints (logical pixels).
class JanBreakpoints {
  JanBreakpoints._();

  /// Below this: phone layout (bottom navigation, single column).
  static const double medium = 720;

  /// At/above this: desktop/web layout (side navigation rail, multi-column).
  static const double expanded = 1024;

  /// Maximum readable width for page content on large screens.
  static const double contentMaxWidth = 1180;

  /// Maximum width for form-style pages (auth, settings, detail).
  static const double formMaxWidth = 560;

  static bool isExpanded(BuildContext context) => MediaQuery.sizeOf(context).width >= expanded;
  static bool isAtLeastMedium(BuildContext context) => MediaQuery.sizeOf(context).width >= medium;
}

/// Gradients are used sparingly: the primary hero button, dark panels and a
/// soft wash behind the landing hero. Never behind body text.
class JanGradients {
  JanGradients._();

  /// Primary button; [JanColors.onPrimary] text stays readable across it.
  static LinearGradient get electric => LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [JanColors.primary, JanColors.primaryDeep],
      );

  /// Dark panel in both themes, with white text.
  static LinearGradient get contrast => LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [JanColors.contrastDeep, JanColors.contrast],
      );

  static LinearGradient get heroWash => LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [JanColors.washTop, JanColors.washEnd, JanColors.background],
      );
}

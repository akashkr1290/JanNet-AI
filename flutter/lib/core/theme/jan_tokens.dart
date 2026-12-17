import 'package:flutter/material.dart';

/// JanNet AI design tokens - the single source of truth for colour, spacing,
/// radius, elevation and breakpoints. Palette: the approved "Teal soft liquid"
/// Figma design (soft grey page #E8EAEE, raised surfaces, teal accent,
/// liquid-glass bars).
///
/// Accessibility: bright teal (#0EA5A0) fails WCAG AA for small text
/// (2.5:1 on the page), so it is decoration only. Text-bearing teal uses
/// [primary] #0A7570 - every pair noted below was measured at >= 4.5:1.
///
/// These are plain constants (not a ThemeExtension) so every widget renders
/// correctly even without the JanNet theme installed - e.g. in widget tests
/// that pump a bare MaterialApp.
class JanColors {
  JanColors._();

  // Brand - "Teal soft liquid" (approved Figma, Dec 2026).
  // Text-bearing teal is #0A7570: 5.54:1 with white text, 4.60:1 on the grey
  // page and 4.95:1 on raised surfaces. The brighter teals are decoration
  // only (glows, blobs, icon tints) and never carry text.
  static const Color sky = Color(0xFF2CC5BE); // decorative highlight
  static const Color primary = Color(0xFF0A7570); // buttons, links, selected state
  static const Color primaryLight = Color(0xFFD2F1EE);
  static const Color navy = Color(0xFF33363B); // headings and dark surfaces (12.1:1 with white)
  static const Color navyDeep = Color(0xFF24272B);
  static const Color electricGlow = Color(0xFF7FDCD6); // glows and highlights only, never text
  static const Color tealBrand = Color(0xFF0EA5A0); // bright brand teal (decorative)
  // "Done" colour. Across the app `teal` has always meant resolved /
  // approved / completed (and `primary` meant action), so it is a clear
  // green here to stay apart from the teal brand: 6.08:1 with white,
  // 5.23:1 on [tealLight], 5.05:1 on the page.
  static const Color teal = Color(0xFF1B7046);
  static const Color tealLight = Color(0xFFDDF3E7);
  static const Color amber = Color(0xFFF3A83F); // use dark text on it
  static const Color amberDark = Color(0xFF8A5A0B); // amber-family text (4.91:1 on the page)
  static const Color amberLight = Color(0xFFFDF1DF);
  static const Color orange = Color(0xFFE07B24);

  // Neutrals - soft grey "neumorphic" page with raised and inset surfaces.
  static const Color white = Color(0xFFFFFFFF);
  static const Color background = Color(0xFFE8EAEE); // page
  static const Color surface = Color(0xFFF1F2F5); // raised Material surfaces (cards, dialogs, sheets)
  static const Color surfaceAlt = Color(0xFFEEF0F3);
  static const Color inset = Color(0xFFE1E4E9); // pressed-in fields
  static const Color neuLight = Color(0xF2FFFFFF); // top-left light of raised surfaces
  static const Color neuDark = Color(0x8CA6B0C0); // bottom-right shade of raised surfaces
  static const Color ink = Color(0xFF33363B); // body text (10.1:1 on the page)
  static const Color slate = Color(0xFF45484D);
  static const Color muted = Color(0xFF5F656E); // secondary text (4.88:1 on the page, 5.25:1 on surfaces)
  static const Color border = Color(0xFFD3D7DE);
  static const Color divider = Color(0xFFDADDE3);
  static const Color skeleton = Color(0xFFDDE0E5);

  // Semantic
  static const Color success = teal;
  static const Color successLight = tealLight;
  static const Color warning = amberDark;
  static const Color warningLight = amberLight;
  static const Color error = Color(0xFFB3261E);
  static const Color errorLight = Color(0xFFFBE9E7);
  static const Color info = primary;
  static const Color infoLight = primaryLight;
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

  /// Soft "neumorphic" lift: light from the top left, shade to the bottom
  /// right. Looks best on surfaces the colour of the page.
  static const List<BoxShadow> card = [
    BoxShadow(color: JanColors.neuLight, blurRadius: 14, offset: Offset(-6, -6)),
    BoxShadow(color: JanColors.neuDark, blurRadius: 14, offset: Offset(6, 6)),
  ];

  static const List<BoxShadow> raised = [
    BoxShadow(color: JanColors.neuLight, blurRadius: 20, offset: Offset(-8, -8)),
    BoxShadow(color: Color(0x99A6B0C0), blurRadius: 22, offset: Offset(8, 10)),
  ];

  /// Teal glow under primary call-to-action buttons.
  static const List<BoxShadow> primaryGlow = [
    BoxShadow(color: Color(0x590A7570), blurRadius: 18, offset: Offset(0, 8)),
  ];

  /// Lifted card on hover / selection.
  static const List<BoxShadow> lifted = [
    BoxShadow(color: JanColors.neuLight, blurRadius: 22, offset: Offset(-8, -8)),
    BoxShadow(color: Color(0x80A6B0C0), blurRadius: 26, offset: Offset(10, 12)),
    BoxShadow(color: Color(0x260EA5A0), blurRadius: 30, offset: Offset(0, 10)),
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

/// Gradients are used sparingly: the selected highlight, the primary hero
/// button and a soft wash behind the landing hero. Never behind body text.
class JanGradients {
  JanGradients._();

  /// Primary teal - white text stays above 4.5:1 across the whole gradient.
  static const LinearGradient electric = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [Color(0xFF0B827C), Color(0xFF0A6B66)],
  );

  static const LinearGradient navy = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [JanColors.navyDeep, JanColors.navy],
  );

  static const LinearGradient heroWash = LinearGradient(
    begin: Alignment.topCenter,
    end: Alignment.bottomCenter,
    colors: [Color(0xFFD9F1EE), Color(0xFFE4ECEE), JanColors.background],
  );
}

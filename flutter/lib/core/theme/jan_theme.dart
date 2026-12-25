import 'package:flutter/material.dart';

import 'jan_tokens.dart';

/// The NagrikConnect Material 3 theme. Every Material component (buttons, inputs,
/// cards, navigation, dialogs, sheets, chips, snack bars, tabs, switches)
/// takes its look from here, so screens stay consistent without per-screen
/// styling.
///
/// [highContrast] keeps the same shapes and hierarchy but deepens text,
/// borders and interactive colours (Gap-backlog Patch 46: the user's saved
/// high-contrast setting is applied app-wide from main.dart).
class JanTheme {
  JanTheme._();

  /// The theme of the palette in use ([JanColors.palette]).
  static ThemeData current({bool highContrast = false}) {
    final dark = JanColors.isDark;
    final primary = !highContrast ? JanColors.primary : (dark ? const Color(0xFF7DF0E3) : const Color(0xFF08318C));
    final ink = !highContrast ? JanColors.ink : (dark ? JanColors.white : const Color(0xFF040C20));
    final muted = !highContrast ? JanColors.muted : (dark ? const Color(0xFFDCEBEA) : const Color(0xFF26385F));
    final border = !highContrast ? JanColors.border : (dark ? const Color(0xFF9DB8B7) : const Color(0xFF475A82));
    final focus = highContrast ? ink : JanColors.primary;
    final shade = JanColors.shade.withValues(alpha: 0.5);

    final scheme = ColorScheme(
      brightness: JanColors.palette.brightness,
      primary: primary,
      onPrimary: JanColors.onPrimary,
      primaryContainer: JanColors.primaryLight,
      onPrimaryContainer: JanColors.navy,
      secondary: JanColors.teal,
      onSecondary: JanColors.onPrimary,
      secondaryContainer: JanColors.tealLight,
      onSecondaryContainer: JanColors.navy,
      tertiary: JanColors.amber,
      onTertiary: const Color(0xFF0B1B3F),
      tertiaryContainer: JanColors.amberLight,
      onTertiaryContainer: JanColors.amberDark,
      error: JanColors.error,
      onError: JanColors.onPrimary,
      errorContainer: JanColors.errorLight,
      onErrorContainer: JanColors.error,
      surface: JanColors.surface,
      onSurface: ink,
      onSurfaceVariant: muted,
      surfaceContainerLowest: JanColors.card,
      surfaceContainerLow: JanColors.surfaceAlt,
      surfaceContainer: JanColors.background,
      surfaceContainerHigh: JanColors.inset,
      surfaceContainerHighest: JanColors.divider,
      outline: border,
      outlineVariant: JanColors.divider,
      inverseSurface: JanColors.contrast,
      onInverseSurface: JanColors.white,
      inversePrimary: JanColors.glow,
      shadow: Colors.black,
      scrim: Colors.black,
      surfaceTint: Colors.transparent,
    );

    final textTheme = TextTheme(
      displaySmall: TextStyle(fontSize: 34, height: 1.15, fontWeight: FontWeight.w800, letterSpacing: -0.6, color: JanColors.navy),
      headlineLarge: TextStyle(fontSize: 30, height: 1.2, fontWeight: FontWeight.w800, letterSpacing: -0.5, color: JanColors.navy),
      headlineMedium: TextStyle(fontSize: 26, height: 1.2, fontWeight: FontWeight.w800, letterSpacing: -0.4, color: JanColors.navy),
      headlineSmall: TextStyle(fontSize: 22, height: 1.25, fontWeight: FontWeight.w700, letterSpacing: -0.2, color: JanColors.navy),
      titleLarge: TextStyle(fontSize: 19, height: 1.3, fontWeight: FontWeight.w700, color: JanColors.navy),
      titleMedium: TextStyle(fontSize: 16, height: 1.35, fontWeight: FontWeight.w700, color: ink),
      titleSmall: TextStyle(fontSize: 14, height: 1.35, fontWeight: FontWeight.w700, color: ink),
      bodyLarge: TextStyle(fontSize: 16, height: 1.45, fontWeight: FontWeight.w400, color: ink),
      bodyMedium: TextStyle(fontSize: 14, height: 1.45, fontWeight: FontWeight.w400, color: ink),
      bodySmall: TextStyle(fontSize: 12.5, height: 1.4, fontWeight: FontWeight.w400, color: muted),
      labelLarge: const TextStyle(fontSize: 15, height: 1.2, fontWeight: FontWeight.w600, letterSpacing: 0.1),
      labelMedium: TextStyle(fontSize: 12.5, height: 1.2, fontWeight: FontWeight.w600, letterSpacing: 0.2, color: muted),
      labelSmall: TextStyle(fontSize: 11, height: 1.2, fontWeight: FontWeight.w700, letterSpacing: 0.6, color: muted),
    );

    OutlineInputBorder inputBorder(Color color, [double width = 1.2]) => OutlineInputBorder(
          borderRadius: JanRadius.mdAll,
          borderSide: BorderSide(color: color, width: width),
        );

    return ThemeData(
      useMaterial3: true,
      colorScheme: scheme,
      scaffoldBackgroundColor: JanColors.background,
      canvasColor: JanColors.surface,
      textTheme: textTheme,
      visualDensity: VisualDensity.standard,
      splashFactory: InkRipple.splashFactory, // InkSparkle needs shader support not guaranteed on web
      iconTheme: IconThemeData(color: highContrast ? ink : JanColors.navy, size: 24),
      dividerTheme: DividerThemeData(color: JanColors.divider, thickness: 1, space: 24),
      appBarTheme: AppBarThemeData(
        backgroundColor: JanColors.background,
        foregroundColor: JanColors.navy,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
        titleSpacing: 16,
        toolbarHeight: 64,
        titleTextStyle: TextStyle(fontSize: 20, fontWeight: FontWeight.w700, color: JanColors.navy, letterSpacing: -0.2),
        iconTheme: IconThemeData(color: JanColors.navy),
        actionsIconTheme: IconThemeData(color: JanColors.navy),
      ),
      // Raised soft surface: a shade lighter than the page with a soft shade
      // below and a light top edge (Card cannot draw the two-sided JanCard
      // shadow, so it uses one cool shade).
      cardTheme: CardThemeData(
        color: JanColors.surface,
        surfaceTintColor: Colors.transparent,
        shadowColor: shade,
        elevation: 3,
        clipBehavior: Clip.antiAlias,
        shape: RoundedRectangleBorder(
          borderRadius: JanRadius.lgAll,
          side: BorderSide(color: highContrast ? border : JanColors.rim),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          backgroundColor: primary,
          foregroundColor: JanColors.onPrimary,
          disabledBackgroundColor: JanColors.divider,
          disabledForegroundColor: JanColors.muted,
          minimumSize: const Size(64, 52),
          padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 14),
          shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(18))),
          textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, letterSpacing: 0.1),
          elevation: 4,
          shadowColor: JanColors.primary.withValues(alpha: 0.5),
        ),
      ),
      elevatedButtonTheme: ElevatedButtonThemeData(
        style: ElevatedButton.styleFrom(
          backgroundColor: JanColors.surface,
          foregroundColor: primary,
          minimumSize: const Size(64, 50),
          elevation: 3,
          shadowColor: shade,
          shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(18))),
          textStyle: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          foregroundColor: primary,
          minimumSize: const Size(64, 50),
          padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 12),
          side: BorderSide(color: highContrast ? ink : primary, width: 1.4),
          shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(18))),
          textStyle: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700),
        ),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
          foregroundColor: primary,
          minimumSize: const Size(48, 44),
          textStyle: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w700),
          shape: const RoundedRectangleBorder(borderRadius: JanRadius.smAll),
        ),
      ),
      iconButtonTheme: IconButtonThemeData(
        style: IconButton.styleFrom(
          foregroundColor: JanColors.navy,
          minimumSize: const Size(44, 44),
        ),
      ),
      floatingActionButtonTheme: FloatingActionButtonThemeData(
        backgroundColor: primary,
        foregroundColor: JanColors.onPrimary,
        elevation: 4,
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(20))),
      ),
      inputDecorationTheme: InputDecorationThemeData(
        filled: true,
        // Pressed-in field: a shade darker than the page, no outline until
        // focus (high contrast keeps the outline).
        fillColor: JanColors.inset,
        contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 17),
        border: inputBorder(highContrast ? border : Colors.transparent),
        enabledBorder: inputBorder(highContrast ? border : Colors.transparent),
        focusedBorder: inputBorder(focus, 2),
        errorBorder: inputBorder(JanColors.amber, 1.6),
        focusedErrorBorder: inputBorder(JanColors.orange, 2),
        disabledBorder: inputBorder(highContrast ? JanColors.divider : Colors.transparent),
        labelStyle: TextStyle(color: muted, fontSize: 15),
        floatingLabelStyle: TextStyle(color: primary, fontWeight: FontWeight.w600),
        hintStyle: TextStyle(color: muted.withValues(alpha: 0.85), fontSize: 15),
        helperStyle: TextStyle(color: muted, fontSize: 12.5),
        errorStyle: TextStyle(color: JanColors.amberDark, fontSize: 12.5, fontWeight: FontWeight.w600),
        prefixIconColor: muted,
        suffixIconColor: muted,
        counterStyle: TextStyle(color: muted, fontSize: 12),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        height: 68,
        indicatorColor: JanColors.primaryLight,
        indicatorShape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(16))),
        labelTextStyle: WidgetStateProperty.resolveWith((states) => TextStyle(
              fontSize: 12,
              fontWeight: states.contains(WidgetState.selected) ? FontWeight.w700 : FontWeight.w500,
              color: states.contains(WidgetState.selected) ? primary : muted,
            )),
        iconTheme: WidgetStateProperty.resolveWith((states) => IconThemeData(
              size: 24,
              color: states.contains(WidgetState.selected) ? primary : muted,
            )),
      ),
      tabBarTheme: TabBarThemeData(
        labelColor: primary,
        unselectedLabelColor: muted,
        indicatorColor: primary,
        indicatorSize: TabBarIndicatorSize.label,
        dividerColor: Colors.transparent,
        labelStyle: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w700),
        unselectedLabelStyle: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w500),
      ),
      chipTheme: ChipThemeData(
        backgroundColor: JanColors.surface,
        selectedColor: JanColors.primaryLight,
        disabledColor: JanColors.surfaceAlt,
        side: BorderSide(color: highContrast ? border : JanColors.divider),
        shape: const RoundedRectangleBorder(borderRadius: JanRadius.smAll),
        labelStyle: TextStyle(color: ink, fontSize: 13, fontWeight: FontWeight.w600),
        secondaryLabelStyle: TextStyle(color: primary, fontSize: 13, fontWeight: FontWeight.w700),
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        checkmarkColor: primary,
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: JanColors.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 8,
        shape: const RoundedRectangleBorder(borderRadius: JanRadius.xlAll),
        titleTextStyle: TextStyle(fontSize: 20, fontWeight: FontWeight.w700, color: JanColors.navy),
        contentTextStyle: TextStyle(fontSize: 15, height: 1.45, color: ink),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: JanColors.surface,
        surfaceTintColor: Colors.transparent,
        showDragHandle: true,
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(JanRadius.xl))),
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: JanColors.contrast,
        contentTextStyle: const TextStyle(color: JanColors.white, fontSize: 14.5),
        actionTextColor: JanColors.glow,
        shape: const RoundedRectangleBorder(borderRadius: JanRadius.mdAll),
      ),
      listTileTheme: ListTileThemeData(
        iconColor: JanColors.navy,
        textColor: ink,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
        shape: const RoundedRectangleBorder(borderRadius: JanRadius.mdAll),
        titleTextStyle: TextStyle(fontSize: 15.5, fontWeight: FontWeight.w600, color: ink),
        subtitleTextStyle: TextStyle(fontSize: 13, height: 1.35, color: muted),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected) ? JanColors.onPrimary : muted),
        trackColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected) ? JanColors.teal : JanColors.divider),
        trackOutlineColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected) ? JanColors.teal : border),
      ),
      checkboxTheme: CheckboxThemeData(
        fillColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected) ? primary : Colors.transparent),
        side: BorderSide(color: border, width: 1.6),
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(5))),
      ),
      progressIndicatorTheme: ProgressIndicatorThemeData(
        color: JanColors.primary,
        linearTrackColor: JanColors.divider,
        circularTrackColor: Colors.transparent,
      ),
      tooltipTheme: TooltipThemeData(
        decoration: BoxDecoration(color: JanColors.contrast, borderRadius: JanRadius.smAll),
        textStyle: const TextStyle(color: JanColors.white, fontSize: 12.5),
      ),
      dropdownMenuTheme: DropdownMenuThemeData(
        menuStyle: MenuStyle(
          backgroundColor: WidgetStatePropertyAll(JanColors.surface),
          surfaceTintColor: const WidgetStatePropertyAll(Colors.transparent),
          shape: const WidgetStatePropertyAll(RoundedRectangleBorder(borderRadius: JanRadius.mdAll)),
        ),
      ),
    );
  }
}

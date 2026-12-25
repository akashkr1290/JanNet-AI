import 'package:flutter/material.dart' hide Text;

import '../l10n/tr_text.dart';
import '../theme/jan_tokens.dart';
import '../theme/theme_store.dart';

/// Switches between the light and the dark theme. Used where no settings page
/// exists yet: the landing page and sign-in.
class JanThemeButton extends StatelessWidget {
  const JanThemeButton({super.key});

  @override
  Widget build(BuildContext context) {
    final dark = JanColors.isDark;
    return IconButton(
      tooltip: context.tr(dark ? 'Use light theme' : 'Use dark theme'),
      icon: Icon(dark ? Icons.light_mode_outlined : Icons.dark_mode_outlined, color: JanColors.navy, size: 22),
      onPressed: () => ThemeStore.instance.choose(dark ? ThemeChoice.light : ThemeChoice.dark),
    );
  }
}

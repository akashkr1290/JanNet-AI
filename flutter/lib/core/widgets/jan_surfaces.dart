import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart' hide Text;

import '../theme/jan_tokens.dart';
import '../l10n/tr_text.dart';

/// The MyNivjan page background: the soft page with two faint
/// "liquid" glows (top right, and bottom left when [skyline] is on - the
/// name is kept from the earlier skyline design). Purely decorative.
class JanBackdrop extends StatelessWidget {
  final Widget child;
  final bool skyline;

  const JanBackdrop({super.key, required this.child, this.skyline = true});

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(color: JanColors.background),
      child: CustomPaint(
        painter: _BackdropPainter(skyline: skyline),
        // The tap effect of a row is drawn on the nearest Material. Without
        // this one it would be drawn under the page colour, so never seen.
        child: Material(type: MaterialType.transparency, child: child),
      ),
    );
  }
}

class _BackdropPainter extends CustomPainter {
  final bool skyline;
  final JanPalette _palette = JanColors.palette;
  _BackdropPainter({required this.skyline});

  void _glow(Canvas canvas, Offset center, double radius, Color color, double alpha) {
    if (radius <= 0) return;
    final paint = Paint()
      ..shader = ui.Gradient.radial(center, radius, [color.withValues(alpha: alpha), color.withValues(alpha: 0)]);
    canvas.drawCircle(center, radius, paint);
  }

  @override
  void paint(Canvas canvas, Size size) {
    final r = math.min(size.shortestSide * 0.6, 520.0);
    _glow(canvas, Offset(size.width * 0.94, size.height * 0.04), r, JanColors.brand, 0.16);
    if (skyline && size.height > 320) {
      _glow(canvas, Offset(size.width * 0.02, size.height * 0.82), r * 0.9, JanColors.sky, 0.12);
    }
  }

  @override
  bool shouldRepaint(covariant _BackdropPainter oldDelegate) =>
      oldDelegate.skyline != skyline || oldDelegate._palette != _palette;
}

/// Centres [child] and caps its width - keeps content readable on web and
/// tablets instead of stretching the phone layout edge to edge.
class ResponsiveCenter extends StatelessWidget {
  final Widget child;
  final double maxWidth;

  const ResponsiveCenter({super.key, required this.child, this.maxWidth = JanBreakpoints.contentMaxWidth});

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: Alignment.topCenter,
      child: ConstrainedBox(constraints: BoxConstraints(maxWidth: maxWidth), child: child),
    );
  }
}

/// Raised soft card: the colour of the page, lit from the top left with a
/// shade to the bottom right and a light rim. Tappable when [onTap] is set
/// (announced as a button, with [semanticLabel] if given).
class JanCard extends StatelessWidget {
  final Widget child;
  final EdgeInsetsGeometry padding;
  final VoidCallback? onTap;
  final Color? color;
  final Gradient? gradient;
  final Color? borderColor;
  final BorderRadius borderRadius;
  final bool elevated;
  final String? semanticLabel;

  const JanCard({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(JanSpace.md),
    this.onTap,
    this.color,
    this.gradient,
    this.borderColor,
    this.borderRadius = JanRadius.lgAll,
    this.elevated = true,
    this.semanticLabel,
  });

  @override
  Widget build(BuildContext context) {
    Widget content = Padding(padding: padding, child: child);
    if (onTap != null) {
      content = Semantics(
        button: true,
        label: trsN(semanticLabel),
        child: InkWell(onTap: onTap, borderRadius: borderRadius, child: content),
      );
    }
    return DecoratedBox(
      decoration: BoxDecoration(
        color: gradient == null ? (color ?? JanColors.background) : null,
        gradient: gradient,
        borderRadius: borderRadius,
        border: Border.all(color: borderColor ?? JanColors.rim),
        boxShadow: elevated ? JanShadows.card : null,
      ),
      child: Material(
        type: MaterialType.transparency,
        borderRadius: borderRadius,
        clipBehavior: Clip.antiAlias,
        child: content,
      ),
    );
  }
}

/// Small uppercase section title with an optional trailing action, as used
/// for "COMPLAINT STATISTICS", "RECENT COMPLAINTS" etc. in the references.
class JanSectionHeader extends StatelessWidget {
  final String title;
  final Widget? trailing;
  final EdgeInsetsGeometry padding;

  const JanSectionHeader({
    super.key,
    required this.title,
    this.trailing,
    this.padding = const EdgeInsets.only(top: JanSpace.lg, bottom: JanSpace.sm),
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: padding,
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              header: true,
              child: Text(
                title.toUpperCase(),
                style: TextStyle(
                  fontSize: 13.5,
                  fontWeight: FontWeight.w800,
                  letterSpacing: 0.9,
                  color: JanColors.navy,
                ),
              ),
            ),
          ),
          if (trailing != null) trailing!,
        ],
      ),
    );
  }
}

/// Large page heading with optional subtitle ("Report an Issue", "My Complaints").
class JanPageHeading extends StatelessWidget {
  final String title;
  final String? subtitle;

  const JanPageHeading({super.key, required this.title, this.subtitle});

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Semantics(
          header: true,
          child: Text(
            title,
            style: theme.textTheme.headlineMedium?.copyWith(color: JanColors.navy, fontWeight: FontWeight.w800),
          ),
        ),
        if (subtitle != null) ...[
          const SizedBox(height: 4),
          Text(subtitle!, style: theme.textTheme.bodyLarge?.copyWith(color: JanColors.muted)),
        ],
      ],
    );
  }
}

/// A visible field label placed above an input, as in the reference forms.
class JanFieldLabel extends StatelessWidget {
  final String text;
  const JanFieldLabel(this.text, {super.key});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 6, left: 2),
      child: Text(
        text,
        style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: JanColors.slate),
      ),
    );
  }
}

/// Standard pushed-page scaffold: themed app bar, JanNet backdrop, content
/// centred and width-capped for web/tablet.
class JanPage extends StatelessWidget {
  final String title;
  final Widget body;
  final List<Widget>? actions;
  final double maxWidth;
  final Widget? bottomBar;
  final Widget? floatingActionButton;

  const JanPage({
    super.key,
    required this.title,
    required this.body,
    this.actions,
    this.maxWidth = JanBreakpoints.contentMaxWidth,
    this.bottomBar,
    this.floatingActionButton,
  });

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(title), actions: actions),
      body: JanBackdrop(child: ResponsiveCenter(maxWidth: maxWidth, child: body)),
      bottomNavigationBar: bottomBar,
      floatingActionButton: floatingActionButton,
    );
  }
}

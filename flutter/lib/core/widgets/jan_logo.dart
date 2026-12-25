import 'package:flutter/material.dart';

import '../theme/jan_tokens.dart';

/// NagrikConnect brand mark: an "N" whose top corners connect through a small
/// network of nodes, drawn as vectors so it is crisp at every size on Android
/// and Web. Same geometry as web/icons/nagrikconnect-logo.svg and the Android
/// launcher icon.
class JanLogoMark extends StatelessWidget {
  final double size;

  /// White variant for panels that are dark in both themes.
  final bool onDark;

  const JanLogoMark({super.key, this.size = 36, this.onDark = false});

  @override
  Widget build(BuildContext context) {
    return SizedBox.square(
      dimension: size,
      child: CustomPaint(
        painter: _LogoMarkPainter(
          stem: onDark ? JanColors.white : JanColors.primary,
          node: onDark ? JanColors.glow : JanColors.hot,
        ),
      ),
    );
  }
}

class _LogoMarkPainter extends CustomPainter {
  final Color stem;
  final Color node;
  const _LogoMarkPainter({required this.stem, required this.node});

  @override
  void paint(Canvas canvas, Size size) {
    final s = size.shortestSide / 100;
    Offset at(double x, double y) => Offset(x * s, y * s);

    final link = Paint()
      ..color = node
      ..strokeWidth = 3.5 * s
      ..strokeCap = StrokeCap.round;
    canvas.drawLine(at(74, 20), at(48, 26), link);
    canvas.drawLine(at(48, 26), at(26, 20), link);

    final letter = Path()
      ..moveTo(26 * s, 84 * s)
      ..lineTo(26 * s, 42 * s)
      ..lineTo(74 * s, 84 * s)
      ..lineTo(74 * s, 38 * s);
    canvas.drawPath(
      letter,
      Paint()
        ..color = stem
        ..style = PaintingStyle.stroke
        ..strokeWidth = 14 * s
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );

    for (final (x, y, r) in const [(74.0, 20.0, 8.0), (48.0, 26.0, 6.0), (26.0, 20.0, 5.0)]) {
      canvas.drawCircle(at(x, y), r * s, Paint()..color = node);
    }
  }

  @override
  bool shouldRepaint(covariant _LogoMarkPainter oldDelegate) => oldDelegate.stem != stem || oldDelegate.node != node;
}

/// Mark + "NagrikConnect" wordmark. Announced once to screen readers.
class JanLogo extends StatelessWidget {
  final double markSize;
  final double fontSize;
  final bool onDark;
  final bool showMark;

  const JanLogo({super.key, this.markSize = 34, this.fontSize = 22, this.onDark = false, this.showMark = true});

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'NagrikConnect',
      excludeSemantics: true,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (showMark) ...[
            JanLogoMark(size: markSize, onDark: onDark),
            const SizedBox(width: 8),
          ],
          // A name: the same in every language.
          Text.rich(
            TextSpan(
              style: TextStyle(fontSize: fontSize, fontWeight: FontWeight.w800, letterSpacing: -0.3, height: 1.1),
              children: [
                TextSpan(text: 'Nagrik', style: TextStyle(color: onDark ? JanColors.white : JanColors.navy)),
                TextSpan(text: 'Connect', style: TextStyle(color: onDark ? JanColors.glow : JanColors.primary)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

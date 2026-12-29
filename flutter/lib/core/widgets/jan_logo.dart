import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import '../theme/jan_tokens.dart';

/// MyNivjan brand mark: two neighbours, one blue and one orange, whose joined
/// arms make the "N". Drawn as vectors so it is crisp at every size on Android
/// and Web. Same geometry as web/icons/mynivjan-logo.svg and the Android
/// launcher icon. The brand colours are the same in both themes.
class JanLogoMark extends StatelessWidget {
  final double size;

  /// White ribbon, for panels that are dark in both themes.
  final bool onDark;

  const JanLogoMark({super.key, this.size = 36, this.onDark = false});

  @override
  Widget build(BuildContext context) {
    return SizedBox.square(
      dimension: size,
      child: CustomPaint(painter: _LogoMarkPainter(onDark: onDark || JanColors.isDark)),
    );
  }
}

const _blueBall = [Color(0xFFBFE0FF), Color(0xFF4FA3FF), Color(0xFF0F4FD8)];
const _orangeBall = [Color(0xFFFFE2A3), Color(0xFFFFB02E), Color(0xFFF28A12)];

void _ball(Canvas canvas, Offset center, double radius, List<Color> colors) {
  final light = center + Offset(-0.3 * radius, -0.4 * radius);
  canvas.drawCircle(
    center,
    radius,
    Paint()..shader = ui.Gradient.radial(light, 1.6 * radius, colors, const [0, 0.45, 1]),
  );
}

class _LogoMarkPainter extends CustomPainter {
  final bool onDark;
  const _LogoMarkPainter({required this.onDark});

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.shortestSide / 100);

    void body(double left, List<Color> colors) => canvas.drawRRect(
          RRect.fromLTRBR(left, 38, left + 18, 92, const Radius.circular(9)),
          Paint()..shader = ui.Gradient.linear(const Offset(0, 38), const Offset(0, 92), colors),
        );
    body(17, const [Color(0xFF4FA3FF), Color(0xFF0F4FD8)]);
    body(65, const [Color(0xFFFFC24D), Color(0xFFFF8A1F)]);

    final ribbon = Paint()
      ..strokeWidth = 18
      ..strokeCap = StrokeCap.round;
    if (onDark) {
      ribbon.color = JanColors.white;
    } else {
      ribbon.shader = ui.Gradient.linear(
        const Offset(26, 47),
        const Offset(74, 83),
        const [Color(0xFF0A3FAE), Color(0xFF1B62EE), Color(0xFF2F7BFF)],
        const [0, 0.55, 1],
      );
    }
    canvas.drawLine(const Offset(26, 47), const Offset(74, 83), ribbon);

    _ball(canvas, const Offset(26, 21), 11, _blueBall);
    _ball(canvas, const Offset(74, 21), 11, _orangeBall);
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _LogoMarkPainter oldDelegate) => oldDelegate.onDark != onDark;
}

/// Mark + "MyNivjan" wordmark. Announced once to screen readers.
class JanLogo extends StatelessWidget {
  final double markSize;
  final double fontSize;
  final bool onDark;
  final bool showMark;

  const JanLogo({super.key, this.markSize = 34, this.fontSize = 22, this.onDark = false, this.showMark = true});

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'MyNivjan',
      excludeSemantics: true,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (showMark) ...[
            JanLogoMark(size: markSize, onDark: onDark),
            const SizedBox(width: 8),
          ],
          // A name: the same in every language.
          CustomPaint(
            size: Size(_WordmarkPainter.width * fontSize, 1.1 * fontSize),
            painter: _WordmarkPainter(onDark: onDark || JanColors.isDark),
          ),
        ],
      ),
    );
  }
}

/// The letters of the logo as shapes (Nunito Black, SIL Open Font License), so
/// the app needs no extra font. 100 units are one font size; y = 0 is the line
/// the letters stand on.
class _WordmarkPainter extends CustomPainter {
  static const double width = 4.397;

  final bool onDark;
  const _WordmarkPainter({required this.onDark});

  static final Path _my = _outline(
    'M14.9,0.9 Q10.9,0.9,8.75,-1.3 Q6.6,-3.5,6.6,-7.5 L6.6,-63 Q6.6,-67.1,8.9,-69.25 Q11.2,-71.4,15.4,-71.4 '
    'Q18.9,-71.4,20.95,-70.05 Q23,-68.7,24.7,-65.6 L46.2,-27 L42.7,-27 L64.1,-65.6 Q65.9,-68.7,67.95,-70.05 '
    'Q70,-71.4,73.5,-71.4 Q77.5,-71.4,79.65,-69.25 Q81.8,-67.1,81.8,-63 L81.8,-7.5 Q81.8,-3.5,79.7,-1.3 '
    'Q77.6,0.9,73.5,0.9 Q69.5,0.9,67.35,-1.3 Q65.2,-3.5,65.2,-7.5 L65.2,-41.9 L67.3,-41.9 L51.2,-13.9 '
    'Q49.8,-11.7,48.25,-10.6 Q46.7,-9.5,44.1,-9.5 Q41.6,-9.5,40,-10.6 Q38.4,-11.7,37.1,-13.9 L20.9,-42 L23.2,-42 '
    'L23.2,-7.5 Q23.2,-3.5,21.1,-1.3 Q19,0.9,14.9,0.9 Z M106.7,18.9 Q103.6,18.9,101.7,17.3 Q99.8,15.7,99.35,13.1 '
    'Q98.9,10.5,100.2,7.6 L106.9,-6.9 L106.9,0.3 L89.8,-38.8 Q88.5,-41.8,88.95,-44.4 Q89.4,-47,91.6,-48.55 '
    'Q93.8,-50.1,97.6,-50.1 Q100.8,-50.1,102.75,-48.65 Q104.7,-47.2,106.3,-43 L116.3,-17 L112.9,-17 L123.5,-43.1 '
    'Q125.1,-47.2,127.15,-48.65 Q129.2,-50.1,132.7,-50.1 Q135.7,-50.1,137.5,-48.55 Q139.3,-47,139.7,-44.4 '
    'Q140.1,-41.8,138.8,-38.8 L116.1,12.2 Q114.3,16.2,112.15,17.55 Q110,18.9,106.7,18.9 Z ',
  );
  static final Path _nivjan = _outline(
    'M157.68,0.9 Q153.48,0.9,151.28,-1.3 Q149.08,-3.5,149.08,-7.8 L149.08,-62.3 Q149.08,-66.7,151.28,-69.05 '
    'Q153.48,-71.4,157.08,-71.4 Q160.28,-71.4,162.08,-70.2 Q163.88,-69,166.08,-66.2 L197.78,-26.6 L194.98,-26.6 '
    'L194.98,-62.8 Q194.98,-67,197.13,-69.2 Q199.28,-71.4,203.48,-71.4 Q207.68,-71.4,209.83,-69.2 '
    'Q211.98,-67,211.98,-62.8 L211.98,-7.4 Q211.98,-3.6,209.98,-1.35 Q207.98,0.9,204.58,0.9 '
    'Q201.18,0.9,199.23,-0.35 Q197.28,-1.6,195.08,-4.3 L163.38,-44 L166.18,-44 L166.18,-7.8 '
    'Q166.18,-3.5,164.03,-1.3 Q161.88,0.9,157.68,0.9 Z M231.28,0.9 Q227.08,0.9,224.78,-1.6 '
    'Q222.48,-4.1,222.48,-8.8 L222.48,-40.4 Q222.48,-45.1,224.78,-47.6 Q227.08,-50.1,231.28,-50.1 '
    'Q235.58,-50.1,237.93,-47.6 Q240.28,-45.1,240.28,-40.4 L240.28,-8.8 Q240.28,-4.1,237.98,-1.6 '
    'Q235.68,0.9,231.28,0.9 Z M271.18,0.9 Q267.68,0.9,265.23,-0.85 Q262.78,-2.6,261.18,-6.1 L246.88,-38.8 '
    'Q245.68,-41.8,246.08,-44.4 Q246.48,-47,248.63,-48.55 Q250.78,-50.1,254.58,-50.1 Q257.78,-50.1,259.73,-48.65 '
    'Q261.68,-47.2,263.28,-43 L273.38,-17 L269.98,-17 L280.58,-43.1 Q282.18,-47.2,284.18,-48.65 '
    'Q286.18,-50.1,289.68,-50.1 Q292.68,-50.1,294.53,-48.55 Q296.38,-47,296.78,-44.4 Q297.18,-41.8,295.78,-38.8 '
    'L281.18,-6 Q279.68,-2.5,277.23,-0.8 Q274.78,0.9,271.18,0.9 Z M299.48,18.7 Q296.38,18.8,294.53,17.6 '
    'Q292.68,16.4,291.98,14.6 Q291.28,12.8,291.63,10.95 Q291.98,9.1,293.28,7.75 Q294.58,6.4,296.58,6.2 '
    'Q299.88,6,301.38,4.45 Q302.88,2.9,302.88,-0.3 L302.88,-41.2 Q302.88,-45.5,305.18,-47.8 '
    'Q307.48,-50.1,311.78,-50.1 Q316.08,-50.1,318.38,-47.8 Q320.68,-45.5,320.68,-41.2 L320.68,-2 '
    'Q320.68,4.7,318.38,9.25 Q316.08,13.8,311.43,16.15 Q306.78,18.5,299.48,18.7 Z M346.98,1.1 '
    'Q341.28,1.1,336.93,-1 Q332.58,-3.1,330.13,-6.75 Q327.68,-10.4,327.68,-15.1 Q327.68,-20.5,330.48,-23.6 '
    'Q333.28,-26.7,339.48,-28.05 Q345.68,-29.4,355.98,-29.4 L361.48,-29.4 L361.48,-21 L355.98,-21 '
    'Q352.08,-21,349.53,-20.45 Q346.98,-19.9,345.78,-18.75 Q344.58,-17.6,344.58,-15.8 Q344.58,-13.5,346.23,-12 '
    'Q347.88,-10.5,350.98,-10.5 Q353.48,-10.5,355.43,-11.6 Q357.38,-12.7,358.58,-14.65 Q359.78,-16.6,359.78,-19.2 '
    'L359.78,-30.8 Q359.78,-34.4,357.93,-35.9 Q356.08,-37.4,351.58,-37.4 Q349.18,-37.4,346.18,-36.85 '
    'Q343.18,-36.3,339.48,-34.9 Q336.78,-33.9,334.88,-34.6 Q332.98,-35.3,331.93,-37 Q330.88,-38.7,330.93,-40.7 '
    'Q330.98,-42.7,332.23,-44.5 Q333.48,-46.3,336.08,-47.3 Q340.88,-49.1,344.93,-49.7 Q348.98,-50.3,352.38,-50.3 '
    'Q360.58,-50.3,365.93,-47.95 Q371.28,-45.6,373.93,-40.75 Q376.58,-35.9,376.58,-28.3 L376.58,-8.1 '
    'Q376.58,-3.7,374.48,-1.4 Q372.38,0.9,368.38,0.9 Q364.28,0.9,362.13,-1.4 Q359.98,-3.7,359.98,-8.1 '
    'L359.98,-10.7 L360.58,-9.3 Q360.08,-6.1,358.28,-3.8 Q356.48,-1.5,353.58,-0.2 Q350.68,1.1,346.98,1.1 Z '
    'M394.28,0.9 Q390.08,0.9,387.78,-1.4 Q385.48,-3.7,385.48,-8.1 L385.48,-41.2 Q385.48,-45.5,387.73,-47.8 '
    'Q389.98,-50.1,394.18,-50.1 Q398.38,-50.1,400.58,-47.8 Q402.78,-45.5,402.78,-41.2 L402.78,-36.5 L401.68,-40.6 '
    'Q404.08,-45.3,408.53,-47.8 Q412.98,-50.3,418.68,-50.3 Q424.58,-50.3,428.38,-48.05 '
    'Q432.18,-45.8,434.08,-41.05 Q435.98,-36.3,435.98,-29.1 L435.98,-8.1 Q435.98,-3.7,433.68,-1.4 '
    'Q431.38,0.9,427.08,0.9 Q422.78,0.9,420.48,-1.4 Q418.18,-3.7,418.18,-8.1 L418.18,-28.4 '
    'Q418.18,-32.9,416.63,-34.8 Q415.08,-36.7,412.08,-36.7 Q408.08,-36.7,405.68,-34.15 Q403.28,-31.6,403.28,-27.3 '
    'L403.28,-8.1 Q403.28,0.9,394.28,0.9 Z ',
  );

  /// Reads "M x,y", "L x,y", "Q x,y,x,y" and "Z".
  static Path _outline(String shape) {
    final path = Path();
    for (final step in shape.trim().split(' ')) {
      final n = [for (final v in step.substring(1).split(',')) if (v.isNotEmpty) double.parse(v)];
      switch (step[0]) {
        case 'M':
          path.moveTo(n[0], n[1]);
        case 'L':
          path.lineTo(n[0], n[1]);
        case 'Q':
          path.quadraticBezierTo(n[0], n[1], n[2], n[3]);
        default:
          path.close();
      }
    }
    return path;
  }

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.translate(0, 0.9 * size.height / 1.1);
    canvas.scale(size.height / 110);
    canvas.drawPath(_my, Paint()..color = onDark ? const Color(0xFF6FB2FF) : const Color(0xFF1B62EE));
    canvas.drawPath(_nivjan, Paint()..color = onDark ? JanColors.white : const Color(0xFF0B1B3F));
    _ball(canvas, const Offset(231.33, -65.75), 9.57, _blueBall);
    _ball(canvas, const Offset(311.68, -65.75), 9.59, _orangeBall);
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _WordmarkPainter oldDelegate) => oldDelegate.onDark != onDark;
}

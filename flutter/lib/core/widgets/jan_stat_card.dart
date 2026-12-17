import 'package:flutter/material.dart' hide Text;

import '../theme/jan_tokens.dart';
import 'jan_motion.dart';
import '../l10n/tr_text.dart';

/// Colour tones for statistic cards ("Total", "Pending", "In Progress",
/// "Resolved" ...). On the soft surface the tone is an accent - the icon,
/// its tinted well and nothing behind text - so every value and label is
/// ink or muted grey on the raised tile (>= 4.5:1).
enum JanTone { navy, amber, blue, teal, slate, light }

extension JanToneColors on JanTone {
  /// The tone's accent colour (icon and icon well).
  Color get background => switch (this) {
        JanTone.navy => JanColors.navy,
        JanTone.amber => JanColors.amberDark,
        JanTone.blue => JanColors.primary,
        JanTone.teal => JanColors.success,
        JanTone.slate => JanColors.slate,
        JanTone.light => JanColors.primary,
      };

  /// Text on the tile.
  Color get foreground => JanColors.ink;
}

/// Soft statistic tile: tinted icon well, large value, label. Read by screen
/// readers as one phrase ("Pending: 8").
///
/// The tile is raised from the page (light top left, shade bottom right). A
/// tile with [onTap] (it opens the complaints or the explanation behind the
/// number) lifts with a teal glow on hover, sinks when pressed and shows an
/// arrow.
class JanStatCard extends StatefulWidget {
  final String label;
  final String value;
  final IconData icon;
  final JanTone tone;
  final String? caption;
  final VoidCallback? onTap;

  const JanStatCard({
    super.key,
    required this.label,
    required this.value,
    required this.icon,
    this.tone = JanTone.navy,
    this.caption,
    this.onTap,
  });

  @override
  State<JanStatCard> createState() => _JanStatCardState();
}

class _JanStatCardState extends State<JanStatCard> {
  bool _hover = false;
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    final accent = widget.tone.background;
    final tappable = widget.onTap != null;
    final card = AnimatedContainer(
      duration: const Duration(milliseconds: 180),
      constraints: const BoxConstraints(minHeight: 112),
      decoration: BoxDecoration(
        color: JanColors.background,
        borderRadius: JanRadius.lgAll,
        border: Border.all(color: const Color(0x99FFFFFF)),
        boxShadow: _hover && tappable ? JanShadows.lifted : JanShadows.card,
      ),
      child: Padding(
        padding: const EdgeInsets.all(JanSpace.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(children: [
              Container(
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  color: accent.withValues(alpha: 0.12),
                  borderRadius: const BorderRadius.all(Radius.circular(14)),
                ),
                child: Icon(widget.icon, color: accent, size: 22),
              ),
              const Spacer(),
              if (tappable)
                AnimatedSlide(
                  duration: const Duration(milliseconds: 180),
                  offset: Offset(_hover ? 0.15 : 0, 0),
                  child: const Icon(Icons.arrow_forward_rounded, color: JanColors.muted, size: 18),
                ),
            ]),
            const SizedBox(height: JanSpace.sm),
            FittedBox(
              fit: BoxFit.scaleDown,
              alignment: Alignment.centerLeft,
              child: Text(
                widget.value,
                style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w800, color: JanColors.ink, height: 1.05),
              ),
            ),
            const SizedBox(height: 2),
            Text(
              widget.label,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600, color: JanColors.muted),
            ),
            if (widget.caption != null)
              Text(widget.caption!, style: const TextStyle(fontSize: 12, color: JanColors.muted)),
          ],
        ),
      ),
    );
    return Semantics(
      label: '${trs(widget.label)}: ${widget.value}${widget.caption != null ? ', ${widget.caption}' : ''}',
      button: tappable,
      excludeSemantics: true,
      child: !tappable
          ? card
          : MouseRegion(
              cursor: SystemMouseCursors.click,
              onEnter: (_) => setState(() => _hover = true),
              onExit: (_) => setState(() => _hover = false),
              child: AnimatedScale(
                duration: const Duration(milliseconds: 140),
                scale: _pressed ? 0.97 : (_hover ? 1.02 : 1.0),
                child: Material(
                  type: MaterialType.transparency,
                  child: InkWell(
                    onTap: widget.onTap,
                    onHighlightChanged: (v) => setState(() => _pressed = v),
                    borderRadius: JanRadius.lgAll,
                    child: card,
                  ),
                ),
              ),
            ),
    );
  }
}

/// Lays stat cards out as a responsive grid: 2 columns on phones, up to
/// [maxColumns] on wider screens.
class JanStatGrid extends StatelessWidget {
  final List<Widget> children;
  final int maxColumns;

  const JanStatGrid({super.key, required this.children, this.maxColumns = 4});

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(builder: (context, constraints) {
      final width = constraints.maxWidth;
      final columns = (width >= 900 ? maxColumns : (width >= 560 ? 3 : 2)).clamp(1, maxColumns);
      const gap = JanSpace.sm;
      // Floored so rounding never pushes the last card onto a new row.
      final itemWidth = ((width - gap * (columns - 1)) / columns).floorToDouble();
      return Wrap(
        spacing: gap,
        runSpacing: gap,
        children: [
          for (var i = 0; i < children.length; i++)
            SizedBox(
              width: itemWidth,
              child: JanReveal(delay: JanReveal.stagger(i, step: const Duration(milliseconds: 60)), child: children[i]),
            ),
        ],
      );
    });
  }
}

/// A tile that is a rate or a measure (no list behind it) explains itself on
/// tap: what the number means and how it is worked out.
Future<void> showJanStatInfo(BuildContext context,
    {required String title, required String value, required String explanation, IconData icon = Icons.insights_rounded}) {
  return showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    builder: (context) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(JanSpace.lg, 0, JanSpace.lg, JanSpace.lg),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            Icon(icon, color: JanColors.primary),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: Text(title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: JanColors.navy))),
          ]),
          const SizedBox(height: JanSpace.sm),
          Text(value, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w800, color: JanColors.ink)),
          const SizedBox(height: JanSpace.xs),
          Text(explanation, style: const TextStyle(color: JanColors.slate, height: 1.4)),
        ]),
      ),
    ),
  );
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'helpdesk_api.dart';

/// Shared helpdesk widgets, matching the Figma file "JanNet Society - App
/// screens" (page "Helpdesk (Section 3)"): status chip, category tile,
/// complaint card, filter chip, AI note and photo strip.

/// Status chip colours: blue open/assigned, amber waiting or in progress,
/// teal resolved, grey closed, red past the time limit.
class HelpdeskStatusChip extends StatelessWidget {
  final String status;
  final bool pastLimit;
  const HelpdeskStatusChip({super.key, required this.status, this.pastLimit = false});

  @override
  Widget build(BuildContext context) {
    final (Color bg, Color fg) = pastLimit
        ? (JanColors.errorLight, JanColors.error)
        : switch (status) {
            HelpdeskStatus.needsCategory || HelpdeskStatus.inProgress => (JanColors.amberLight, JanColors.amberDark),
            HelpdeskStatus.resolved => (JanColors.tealLight, JanColors.teal),
            HelpdeskStatus.closed || HelpdeskStatus.cancelled => (JanColors.surfaceAlt, JanColors.muted),
            _ => (JanColors.primaryLight, JanColors.primary),
          };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(8)),
      child: Text(pastLimit ? 'Past time limit' : HelpdeskStatus.label(status),
          style: TextStyle(color: fg, fontSize: 12, fontWeight: FontWeight.w700)),
    );
  }
}

/// Category icon in a rounded tile. A null category shows a question mark.
class CategoryTile extends StatelessWidget {
  final String? code;
  final double size;
  const CategoryTile({super.key, required this.code, this.size = 44});

  static (IconData, Color, Color) styleFor(String? code) => switch (code) {
        'PLUMBING' => (Icons.water_drop_rounded, JanColors.primaryLight, JanColors.primary),
        'ELECTRICAL' => (Icons.bolt_rounded, JanColors.amberLight, JanColors.amberDark),
        'LIFT' => (Icons.elevator_rounded, JanColors.tealLight, JanColors.teal),
        'CLEANING' => (Icons.delete_outline_rounded, JanColors.tealLight, JanColors.teal),
        'SECURITY' => (Icons.shield_outlined, JanColors.primaryLight, JanColors.navy),
        'PARKING' => (Icons.directions_car_outlined, JanColors.amberLight, JanColors.amberDark),
        'WATER' => (Icons.water_rounded, JanColors.primaryLight, JanColors.primary),
        'OTHER' => (Icons.more_horiz_rounded, JanColors.surfaceAlt, JanColors.muted),
        null || '' => (Icons.help_outline_rounded, JanColors.amberLight, JanColors.amberDark),
        _ => (Icons.handyman_outlined, JanColors.primaryLight, JanColors.primary), // added by the society
      };

  @override
  Widget build(BuildContext context) {
    final (icon, bg, fg) = styleFor(code);
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(size * 0.27)),
      child: Icon(icon, color: fg, size: size * 0.5),
    );
  }
}

/// "Inside flat" or "Common area" (English; the Text widget translates it).
String locationLabel(bool commonArea) => commonArea ? 'Common area' : 'Inside flat';

/// Short age of a time: Just now, 12 min ago, 3 h ago, Yesterday, 4 days ago.
String timeAgo(DateTime? time, {DateTime? now}) {
  if (time == null) return '';
  final diff = (now ?? DateTime.now()).difference(time);
  if (diff.inMinutes < 1) return trs('Just now');
  if (diff.inMinutes < 60) return trs('{0} min ago').replaceAll('{0}', '${diff.inMinutes}');
  if (diff.inHours < 24) return trs('{0} h ago').replaceAll('{0}', '${diff.inHours}');
  if (diff.inDays == 1) return trs('Yesterday');
  return trs('{0} days ago').replaceAll('{0}', '${diff.inDays}');
}

/// One complaint in a list (Figma component "Complaint card").
class ComplaintCard extends StatelessWidget {
  final ComplaintSummary complaint;
  final VoidCallback onTap;
  const ComplaintCard({super.key, required this.complaint, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final c = complaint;
    final meta = [c.number, c.unitLabel, trs(locationLabel(c.commonArea))].join('  |  ');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.sm),
      child: JanCard(
        onTap: onTap,
        semanticLabel: '${c.number}, ${c.title}',
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            CategoryTile(code: c.categoryCode),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(c.title,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                  const SizedBox(height: 2),
                  Text(meta, style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                  if (c.workerName != null) ...[
                    const SizedBox(height: 2),
                    Text('Worker: {0}'.replaceAll('{0}', c.workerName!),
                        style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                  ],
                  const SizedBox(height: 6),
                  Wrap(
                    spacing: JanSpace.xs,
                    runSpacing: 4,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      HelpdeskStatusChip(status: c.status),
                      Text(timeAgo(c.createdAt), style: TextStyle(fontSize: 12, color: JanColors.muted)),
                      if (c.escalated) HelpdeskStatusChip(status: c.status, pastLimit: true),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Filter chip: navy when selected, white with a border otherwise, with an
/// optional count badge.
class HelpdeskFilterChip extends StatelessWidget {
  final String label;
  final bool selected;
  final int? count;
  final VoidCallback onTap;
  const HelpdeskFilterChip({super.key, required this.label, required this.selected, required this.onTap, this.count});

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      selected: selected,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(10),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
          decoration: BoxDecoration(
            color: selected ? JanColors.primary : JanColors.card,
            borderRadius: BorderRadius.circular(10),
            border: selected ? null : Border.all(color: JanColors.border),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(label,
                  style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600,
                      color: selected ? JanColors.onPrimary : JanColors.ink)),
              if (count != null && count! > 0) ...[
                const SizedBox(width: 6),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                  decoration: BoxDecoration(
                    color: selected ? JanColors.card : JanColors.amberLight,
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text('$count',
                      style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700,
                          color: selected ? JanColors.primary : JanColors.amberDark)),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// Coloured note with the AI sparkle icon (Figma "AI note").
class AiNote extends StatelessWidget {
  final String text;
  final Color? background;
  final Color? foreground;
  final IconData icon;
  const AiNote({
    super.key,
    required this.text,
    this.background,
    this.foreground,
    this.icon = Icons.auto_awesome,
  });

  @override
  Widget build(BuildContext context) {
    final foreground = this.foreground ?? JanColors.teal;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(color: background ?? JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
      child: Row(
        children: [
          Icon(icon, color: foreground, size: 20),
          const SizedBox(width: 10),
          Expanded(child: Text(text, style: TextStyle(color: foreground, fontSize: 13))),
        ],
      ),
    );
  }
}

/// Small grey section label in capitals (Figma "FLAT", "WHAT IS WRONG?").
class HelpdeskLabel extends StatelessWidget {
  final String text;
  const HelpdeskLabel(this.text, {super.key});

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: JanSpace.md, bottom: JanSpace.xs),
        child: Text(text,
            style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: JanColors.muted, letterSpacing: 0.4)),
      );
}

/// Photo thumbnails from short-lived URLs; tap opens the photo full screen.
class PhotoStrip extends StatelessWidget {
  final List<ComplaintPhoto> photos;
  final String label;
  const PhotoStrip({super.key, required this.photos, required this.label});

  @override
  Widget build(BuildContext context) {
    if (photos.isEmpty) return const SizedBox.shrink();
    return Wrap(
      spacing: 10,
      runSpacing: 10,
      children: [
        for (final p in photos)
          Semantics(
            button: true,
            label: trs(label),
            child: InkWell(
              onTap: () => showDialog<void>(
                context: context,
                builder: (_) => Dialog(
                  insetPadding: const EdgeInsets.all(JanSpace.md),
                  child: InteractiveViewer(child: Image.network(p.url, fit: BoxFit.contain, semanticLabel: trs(label))),
                ),
              ),
              borderRadius: BorderRadius.circular(12),
              child: ClipRRect(
                borderRadius: BorderRadius.circular(12),
                child: Image.network(
                  p.url,
                  excludeFromSemantics: true,
                  width: 96,
                  height: 96,
                  fit: BoxFit.cover,
                  errorBuilder: (context, error, stack) => Container(
                    width: 96,
                    height: 96,
                    color: JanColors.surfaceAlt,
                    child: Icon(Icons.broken_image_outlined, color: JanColors.muted),
                  ),
                ),
              ),
            ),
          ),
      ],
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'community_api.dart';

/// "2 h ago", "Yesterday", "5 Dec".
String agoLabel(DateTime? time, {DateTime? now}) {
  if (time == null) return '';
  final n = now ?? DateTime.now();
  final d = n.difference(time);
  if (d.inMinutes < 1) return trs('Just now');
  if (d.inMinutes < 60) return trs('{0} min ago').replaceAll('{0}', '${d.inMinutes}');
  if (d.inHours < 24) return trs('{0} h ago').replaceAll('{0}', '${d.inHours}');
  if (d.inDays == 1) return trs('Yesterday');
  return '${time.day}/${time.month}';
}

/// One post, notice or poll on the board (Figma "Resident: Community board").
class PostCard extends StatelessWidget {
  final CommunityPost post;
  final VoidCallback? onTap;
  final ValueChanged<int>? onVote;
  const PostCard({super.key, required this.post, this.onTap, this.onVote});

  @override
  Widget build(BuildContext context) {
    final p = post;
    final (Color bg, Color fg) = switch (p.kind) {
      PostKind.notice => (JanColors.primaryLight, JanColors.primary),
      PostKind.poll => (JanColors.amberLight, JanColors.amberDark),
      _ => (JanColors.surfaceAlt, JanColors.muted),
    };
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        onTap: onTap,
        semanticLabel: p.title ?? p.body,
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                if (p.pinned) ...[
                  const Icon(Icons.push_pin_rounded, size: 18, color: JanColors.primary),
                  const SizedBox(width: 6),
                ],
                Expanded(
                  child: Text(
                    [
                      p.byline,
                      agoLabel(p.createdAt),
                      if (p.kind == PostKind.poll && p.pollClosesAt != null)
                        p.pollOpen ? trs('Closes {0}').replaceAll('{0}', _when(p.pollClosesAt!)) : trs('Closed'),
                    ].where((s) => s.isNotEmpty).join('  |  '),
                    style: const TextStyle(fontSize: 12.5, color: JanColors.muted),
                  ),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                  decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(8)),
                  child: Text(PostKind.label(p.kind), style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: fg)),
                ),
              ],
            ),
            if (p.held) ...[
              const SizedBox(height: 6),
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(color: JanColors.amberLight, borderRadius: BorderRadius.circular(8)),
                child: Text(
                  p.mine
                      ? trs('Waiting for the Society Admin. Only you can see it now.')
                      : (p.moderationNote ?? trs('Waiting for review')),
                  style: const TextStyle(fontSize: 12.5, color: JanColors.amberDark),
                ),
              ),
            ],
            if (p.title != null) ...[
              const SizedBox(height: 6),
              Text(p.title!, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
            ],
            if (p.body.isNotEmpty) ...[
              const SizedBox(height: 4),
              Text(p.body, style: const TextStyle(fontSize: 14, color: JanColors.ink)),
            ],
            if (p.kind == PostKind.poll) ...[
              const SizedBox(height: JanSpace.xs),
              for (final o in p.options) PollBar(option: o, mine: p.myOptionId == o.optionId,
                  onTap: p.pollOpen && onVote != null ? () => onVote!(o.optionId) : null),
              Text(trs('{0} votes').replaceAll('{0}', '${p.totalVotes}'),
                  style: const TextStyle(fontSize: 12, color: JanColors.muted)),
            ],
            if (p.kind != PostKind.poll || p.commentCount > 0) ...[
              const SizedBox(height: 6),
              Row(
                children: [
                  const Icon(Icons.chat_bubble_outline_rounded, size: 16, color: JanColors.muted),
                  const SizedBox(width: 6),
                  Text(trs('{0} comments').replaceAll('{0}', '${p.commentCount}'),
                      style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }

  static String _when(DateTime t) => '${t.day}/${t.month}';
}

/// A poll option with its share of the votes; tap to vote while the poll is open.
class PollBar extends StatelessWidget {
  final PollOption option;
  final bool mine;
  final VoidCallback? onTap;
  const PollBar({super.key, required this.option, this.mine = false, this.onTap});

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: onTap != null,
      selected: mine,
      label: '${option.label}, ${option.percent}%',
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(8),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 5),
          child: ExcludeSemantics(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    if (mine) ...[
                      const Icon(Icons.check_circle_rounded, size: 16, color: JanColors.primary),
                      const SizedBox(width: 4),
                    ],
                    Expanded(
                      child: Text(option.label,
                          style: TextStyle(fontWeight: mine ? FontWeight.w800 : FontWeight.w500, color: JanColors.ink)),
                    ),
                    Text('${option.percent}%  |  ${option.votes}',
                        style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                  ],
                ),
                const SizedBox(height: 4),
                ClipRRect(
                  borderRadius: BorderRadius.circular(4),
                  child: LinearProgressIndicator(
                    value: option.percent / 100,
                    minHeight: 8,
                    backgroundColor: JanColors.surfaceAlt,
                    color: mine ? JanColors.primary : JanColors.border,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

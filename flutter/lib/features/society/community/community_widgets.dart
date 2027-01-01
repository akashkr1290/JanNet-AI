import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart' show openFile;
import '../gate/gate_widgets.dart';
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

/// "13/1/2027, 07:00 PM"
String eventTime(DateTime time) {
  final t = time.toLocal();
  return '${t.day}/${t.month}/${t.year}, ${clockTime(t)}';
}

/// One post, notice, poll or event on the board (Figma "Resident: Community board").
class PostCard extends StatelessWidget {
  final CommunityPost post;
  final VoidCallback? onTap;
  final ValueChanged<int>? onVote;
  final ValueChanged<bool>? onComing;

  /// Buttons under the post (the review list).
  final Widget? actions;
  const PostCard({super.key, required this.post, this.onTap, this.onVote, this.onComing, this.actions});

  @override
  Widget build(BuildContext context) {
    final p = post;
    final n = p.notice;
    final (Color bg, Color fg) = switch (p.kind) {
      PostKind.notice when n?.urgent ?? false => (JanColors.errorLight, JanColors.error),
      PostKind.notice => (JanColors.primaryLight, JanColors.primary),
      PostKind.poll => (JanColors.amberLight, JanColors.amberDark),
      PostKind.event => (JanColors.tealLight, JanColors.teal),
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
                  Icon(Icons.push_pin_rounded, size: 18, color: JanColors.primary),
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
                    style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                  ),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                  decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(8)),
                  child: Text((n?.urgent ?? false) ? 'Urgent' : PostKind.label(p.kind), style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: fg)),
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
                      : trs(p.moderationNote ?? 'Waiting for review'),
                  style: TextStyle(fontSize: 12.5, color: JanColors.amberDark),
                ),
              ),
            ],
            if (p.title != null) ...[
              const SizedBox(height: 6),
              Text(p.title!, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
            ],
            if (p.eventAt != null) ...[
              const SizedBox(height: 4),
              Text([eventTime(p.eventAt!), if (p.eventPlace != null) p.eventPlace!].join('  |  '),
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w700, color: JanColors.ink)),
            ],
            if (p.body.isNotEmpty) ...[
              const SizedBox(height: 4),
              Text(p.body, style: TextStyle(fontSize: 14, color: JanColors.ink)),
            ],
            if (n?.fileName != null) ...[
              const SizedBox(height: JanSpace.xs),
              OutlinedButton.icon(
                onPressed: () => openFile(context, () => CommunityApi.instance.noticeFile(p.postId)),
                icon: Icon(n!.fileName == 'PDF' ? Icons.picture_as_pdf_outlined : Icons.image_outlined),
                label: Text(n.fileName == 'PDF' ? 'Open the PDF' : 'Open the photo'),
              ),
            ],
            if (n?.audience != null) ...[
              const SizedBox(height: 6),
              Text(
                [
                  n!.audienceLabel ?? trs(NoticeAudience.label(n.audience!)),
                  if (p.planned && n.sendAt != null)
                    trs('Will be sent {0}').replaceAll('{0}', eventTime(n.sendAt!))
                  else if (n.people > 0)
                    trs('Opened by {0} of {1} people').replaceAll('{0}', '${n.seen}').replaceAll('{1}', '${n.people}'),
                ].join('  |  '),
                style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: JanColors.teal),
              ),
            ],
            if (p.kind == PostKind.poll) ...[
              const SizedBox(height: JanSpace.xs),
              for (final o in p.options) PollBar(option: o, mine: p.myOptionId == o.optionId,
                  onTap: p.pollOpen && onVote != null ? () => onVote!(o.optionId) : null),
              Text(trs('{0} votes').replaceAll('{0}', '${p.totalVotes}'),
                  style: TextStyle(fontSize: 12, color: JanColors.muted)),
            ],
            if (p.eventAt != null) ...[
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.sm,
                runSpacing: JanSpace.xs,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  if (p.eventOpen && onComing != null)
                    p.iCome
                        ? FilledButton.icon(
                            onPressed: () => onComing!(false),
                            icon: const Icon(Icons.check_rounded),
                            label: const Text('I will come'),
                          )
                        : OutlinedButton(onPressed: () => onComing!(true), child: const Text('I will come')),
                  Text(
                    p.coming == 1
                        ? trs('1 person is coming')
                        : trs('{0} people are coming').replaceAll('{0}', '${p.coming}'),
                    style: TextStyle(fontSize: 13, color: JanColors.muted),
                  ),
                ],
              ),
            ],
            if (actions != null) ...[
              const SizedBox(height: JanSpace.sm),
              actions!,
            ] else if (p.kind != PostKind.poll || p.commentCount > 0) ...[
              const SizedBox(height: 6),
              Row(
                children: [
                  Icon(Icons.chat_bubble_outline_rounded, size: 16, color: JanColors.muted),
                  const SizedBox(width: 6),
                  Text(trs('{0} comments').replaceAll('{0}', '${p.commentCount}'),
                      style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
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
                      Icon(Icons.check_circle_rounded, size: 16, color: JanColors.primary),
                      const SizedBox(width: 4),
                    ],
                    Expanded(
                      child: Text(option.label,
                          style: TextStyle(fontWeight: mine ? FontWeight.w800 : FontWeight.w500, color: JanColors.ink)),
                    ),
                    Text('${option.percent}%  |  ${option.votes}',
                        style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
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

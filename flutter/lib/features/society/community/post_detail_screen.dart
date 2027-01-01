import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'community_api.dart';
import 'community_widgets.dart';

/// One post with its comments. Authors and the Society Admin delete; the
/// Society Admin pins notices and posts, approves or hides what was held.
class PostDetailScreen extends StatefulWidget {
  final String postId;
  const PostDetailScreen({super.key, required this.postId});

  @override
  State<PostDetailScreen> createState() => _PostDetailScreenState();
}

class _PostDetailScreenState extends State<PostDetailScreen> {
  final _comment = TextEditingController();
  PostDetail? _detail;
  Object? _loadError;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final d = await CommunityApi.instance.detail(widget.postId);
      if (mounted) {
        setState(() {
          _detail = d;
          _loadError = null;
        });
      }
    } catch (e) {
      if (mounted) setState(() => _loadError = e);
    }
  }

  Future<void> _act(Future<void> Function() work, {bool close = false}) async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
      if (close) {
        if (mounted) Navigator.of(context).pop();
        return;
      }
      await _load();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _send() async {
    final text = _comment.text.trim();
    if (text.isEmpty) return;
    await _act(() async {
      final c = await CommunityApi.instance.comment(widget.postId, text);
      _comment.clear();
      if (c.held && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(content: Text(trs('Your comment is waiting for the Society Admin. Only you can see it now.'))));
      }
    });
  }

  Future<bool> _confirm(String question) async =>
      await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(question),
          actions: [
            TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Keep')),
            FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Yes')),
          ],
        ),
      ) ==
      true;

  @override
  Widget build(BuildContext context) {
    final d = _detail;
    Widget body;
    if (d == null && _loadError != null) {
      body = JanErrorState(message: _loadError.toString(), onRetry: _load);
    } else if (d == null) {
      body = const JanLoadingView();
    } else {
      final p = d.post;
      body = ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          PostCard(
            post: p,
            onVote: (o) => _act(() async {
              await CommunityApi.instance.vote(p.postId, o);
            }),
            onComing: (coming) => _act(() => CommunityApi.instance.setComing(p.postId, coming)),
          ),
          Wrap(
            spacing: JanSpace.xs,
            children: [
              if (p.canModerate && p.held)
                FilledButton.icon(
                  onPressed: _busy ? null : () => _act(() => CommunityApi.instance.moderatePost(p.postId, 'APPROVE')),
                  icon: const Icon(Icons.check_rounded),
                  label: const Text('Approve'),
                ),
              if (p.notice != null && p.notice!.people > p.notice!.seen)
                FilledButton.icon(
                  onPressed: _busy
                      ? null
                      : () => _act(() async {
                            final messenger = ScaffoldMessenger.of(context);
                            final n = await CommunityApi.instance.remindNotice(p.postId);
                            messenger.showSnackBar(
                                SnackBar(content: Text(trs('{0} people reminded').replaceAll('{0}', '$n'))));
                          }),
                  icon: const Icon(Icons.notifications_active_outlined),
                  label: Text(trs('Remind {0} people')
                      .replaceAll('{0}', '${p.notice!.people - p.notice!.seen}')),
                ),
              if (p.canModerate && !p.planned)
                OutlinedButton.icon(
                  onPressed: _busy
                      ? null
                      : () async {
                          if (await _confirm(trs('Hide this from the board?'))) {
                            await _act(() => CommunityApi.instance.moderatePost(p.postId, 'HIDE'), close: true);
                          }
                        },
                  icon: const Icon(Icons.visibility_off_outlined),
                  label: const Text('Hide'),
                ),
              if (p.canPin)
                TextButton.icon(
                  onPressed: _busy ? null : () => _act(() => CommunityApi.instance.pin(p.postId, !p.pinned)),
                  icon: Icon(p.pinned ? Icons.push_pin_outlined : Icons.push_pin_rounded),
                  label: Text(p.pinned ? 'Unpin' : 'Pin'),
                ),
              if (p.canDelete)
                TextButton.icon(
                  onPressed: _busy
                      ? null
                      : () async {
                          if (await _confirm(trs('Delete this?'))) {
                            await _act(() => CommunityApi.instance.delete(p.postId), close: true);
                          }
                        },
                  icon: const Icon(Icons.delete_outline_rounded),
                  label: const Text('Delete'),
                ),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          Text(trs('{0} comments').replaceAll('{0}', '${d.comments.where((c) => !c.held).length}'),
              style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
          const SizedBox(height: JanSpace.xs),
          for (final c in d.comments)
            Padding(
              padding: const EdgeInsets.only(bottom: JanSpace.xs),
              child: JanCard(
                padding: const EdgeInsets.all(12),
                borderRadius: JanRadius.mdAll,
                color: c.held ? JanColors.amberLight : null,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      [c.authorUnitLabel == null ? c.authorName : '${c.authorName}, ${c.authorUnitLabel}', agoLabel(c.createdAt)]
                          .join('  |  '),
                      style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                    ),
                    const SizedBox(height: 2),
                    Text(c.body),
                    if (c.held) Text('Waiting for review', style: TextStyle(fontSize: 12, color: JanColors.amberDark)),
                    if (c.canDelete || c.canModerate)
                      Wrap(
                        spacing: JanSpace.xs,
                        children: [
                          if (c.canModerate && c.held)
                            TextButton(
                              onPressed: _busy
                                  ? null
                                  : () => _act(() => CommunityApi.instance.moderateComment(c.commentId, 'APPROVE')),
                              child: const Text('Approve'),
                            ),
                          if (c.canModerate)
                            TextButton(
                              onPressed:
                                  _busy ? null : () => _act(() => CommunityApi.instance.moderateComment(c.commentId, 'HIDE')),
                              child: const Text('Hide'),
                            ),
                          if (c.canDelete)
                            TextButton(
                              onPressed: _busy ? null : () => _act(() => CommunityApi.instance.deleteComment(c.commentId)),
                              child: const Text('Delete'),
                            ),
                        ],
                      ),
                  ],
                ),
              ),
            ),
          if (_error != null) ErrorText(_error!),
          if (!p.held && !p.planned) ...[
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _comment,
              maxLength: 500,
              minLines: 1,
              maxLines: 4,
              decoration: InputDecoration(
                labelText: trs('Write a comment'),
                suffixIcon: IconButton(
                    tooltip: trs('Send'), onPressed: _busy ? null : _send, icon: const Icon(Icons.send_rounded)),
              ),
            ),
          ],
        ],
      );
    }
    return JanPage(title: 'Post', body: body, maxWidth: 760);
  }
}

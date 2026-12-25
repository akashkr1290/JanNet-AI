import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'community_api.dart';
import 'community_widgets.dart';

/// Society Admin: the board's two switches, and the posts and comments that
/// wait for approval.
class ReviewPostsScreen extends StatefulWidget {
  const ReviewPostsScreen({super.key});

  @override
  State<ReviewPostsScreen> createState() => _ReviewPostsScreenState();
}

class _ReviewPostsScreenState extends State<ReviewPostsScreen> {
  late Future<void> _future = _load();
  BoardSettings _settings = const BoardSettings();
  ReviewList _waiting = const ReviewList(posts: [], comments: []);
  bool _busy = false;
  String? _error;

  Future<void> _load() async {
    final settings = await CommunityApi.instance.settings();
    final waiting = await CommunityApi.instance.review();
    _settings = settings;
    _waiting = waiting;
  }

  void _reload() => setState(() {
        _future = _load();
      });

  Future<void> _run(Future<void> Function() work) async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
    } on ApiException catch (e) {
      _error = e.message;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save(BoardSettings wanted) => _run(() async {
        _settings = await CommunityApi.instance.saveSettings(wanted);
      });

  Future<void> _decide(Future<void> Function() decision) => _run(() async {
        await decision();
        _waiting = await CommunityApi.instance.review();
      });

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Review posts',
      maxWidth: 760,
      body: FutureBuilder<void>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          return ListView(
            padding: const EdgeInsets.all(JanSpace.md),
            children: [
              BoardSettingsCard(settings: _settings, onChanged: _busy ? null : _save),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
              JanSectionHeader(title: trs('Waiting for approval ({0})').replaceAll('{0}', '${_waiting.count}')),
              if (_waiting.count == 0)
                Text('Nothing is waiting for review.', style: TextStyle(color: JanColors.muted)),
              for (final p in _waiting.posts)
                PostCard(
                  post: p,
                  actions: _Decision(
                    busy: _busy,
                    onDecide: (action) => _decide(() => CommunityApi.instance.moderatePost(p.postId, action)),
                  ),
                ),
              for (final c in _waiting.comments)
                Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.xs),
                  child: JanCard(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                            [trs('Comment'), c.authorName, agoLabel(c.createdAt)]
                                .where((s) => s.isNotEmpty)
                                .join('  |  '),
                            style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                        const SizedBox(height: 4),
                        Text(c.body),
                        const SizedBox(height: JanSpace.sm),
                        _Decision(
                          busy: _busy,
                          onDecide: (action) => _decide(() => CommunityApi.instance.moderateComment(c.commentId, action)),
                        ),
                      ],
                    ),
                  ),
                ),
              const SizedBox(height: JanSpace.xs),
              Text('The writer is told if a post is hidden. Each decision goes into the audit log.',
                  style: TextStyle(color: JanColors.muted)),
            ],
          );
        },
      ),
    );
  }
}

class BoardSettingsCard extends StatelessWidget {
  final BoardSettings settings;
  final ValueChanged<BoardSettings>? onChanged;
  const BoardSettingsCard({super.key, required this.settings, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    final s = settings;
    return JanCard(
      padding: const EdgeInsets.symmetric(vertical: JanSpace.xs),
      child: Column(
        children: [
          SwitchListTile(
            title: const Text('Approve every post first'),
            subtitle: Text(s.approveEveryPost
                ? 'On: every post and poll of a member waits here.'
                : 'Off: only posts that the safety check stops wait here.'),
            value: s.approveEveryPost,
            onChanged: onChanged == null
                ? null
                : (on) => onChanged!(BoardSettings(approveEveryPost: on, residentPolls: s.residentPolls)),
          ),
          SwitchListTile(
            title: const Text('Let residents start polls'),
            subtitle: const Text('The Society Admin can always start one.'),
            value: s.residentPolls,
            onChanged: onChanged == null
                ? null
                : (on) => onChanged!(BoardSettings(approveEveryPost: s.approveEveryPost, residentPolls: on)),
          ),
        ],
      ),
    );
  }
}

class _Decision extends StatelessWidget {
  final bool busy;
  final ValueChanged<String> onDecide;
  const _Decision({required this.busy, required this.onDecide});

  @override
  Widget build(BuildContext context) => Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          FilledButton.icon(
            onPressed: busy ? null : () => onDecide('APPROVE'),
            icon: const Icon(Icons.check_rounded),
            label: const Text('Approve'),
          ),
          OutlinedButton.icon(
            onPressed: busy ? null : () => onDecide('HIDE'),
            icon: const Icon(Icons.visibility_off_outlined),
            label: const Text('Hide'),
          ),
        ],
      );
}

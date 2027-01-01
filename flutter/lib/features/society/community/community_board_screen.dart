import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'community_api.dart';
import 'community_widgets.dart';
import 'new_notice_screen.dart';
import 'new_post_screen.dart';
import 'post_detail_screen.dart';
import 'review_posts_screen.dart';

/// The community board: notices (pinned) and events from the Society Admin,
/// polls and posts from members. The Society Admin also sees how many posts
/// wait for approval and opens them with the board's settings.
class CommunityBoardScreen extends StatefulWidget {
  final bool embedded;
  const CommunityBoardScreen({super.key, this.embedded = false});

  @override
  State<CommunityBoardScreen> createState() => _CommunityBoardScreenState();
}

class _CommunityBoardScreenState extends State<CommunityBoardScreen> {
  static const _filters = [null, PostKind.notice, PostKind.poll, PostKind.event, PostKind.post];

  String? _filter;
  List<CommunityPost>? _posts;
  int _waiting = 0;
  BoardSettings _settings = const BoardSettings();
  Object? _loadError;

  bool get _admin => SocietySession.instance.isAdmin;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final waiting = _admin ? (await CommunityApi.instance.review()).count : 0;
      final settings = await CommunityApi.instance.settings();
      final posts = await CommunityApi.instance.feed(kind: _filter);
      if (!mounted) return;
      setState(() {
        _posts = posts;
        _waiting = waiting;
        _settings = settings;
        _loadError = null;
      });
      CommunityApi.instance.seen(posts);
    } catch (e) {
      if (mounted) setState(() => _loadError = e);
    }
  }

  void _setFilter(String? f) {
    setState(() {
      _filter = f;
      _posts = null;
    });
    _load();
  }

  Future<void> _open(CommunityPost p) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => PostDetailScreen(postId: p.postId)));
    _load();
  }

  Future<void> _review() async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ReviewPostsScreen()));
    _load();
  }

  Future<void> _change(CommunityPost p, Future<CommunityPost> Function() call) async {
    try {
      final updated = await call();
      if (!mounted) return;
      setState(() => _posts = [for (final x in _posts ?? const <CommunityPost>[]) x.postId == p.postId ? updated : x]);
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _notice() async {
    final sent =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => const NewNoticeScreen()));
    if (sent == true && mounted) _load();
  }

  Future<void> _new() async {
    final created = await Navigator.of(context).push<CommunityPost>(MaterialPageRoute(builder: (_) => NewPostScreen(settings: _settings)));
    if (created == null || !mounted) return;
    if (created.held) {
      ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(trs('Your post is waiting for the Society Admin. Only you can see it now.'))));
    }
    _load();
  }

  @override
  Widget build(BuildContext context) {
    final posts = _posts;
    Widget list;
    if (posts == null && _loadError != null) {
      list = JanErrorState(message: _loadError.toString(), onRetry: _load);
    } else if (posts == null) {
      list = const JanLoadingView();
    } else {
      list = RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, 96),
          children: [
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                for (final f in _filters)
                  HelpdeskFilterChip(label: f == null ? 'All' : PostKind.label(f), selected: _filter == f, onTap: () => _setFilter(f)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            if (_admin)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: JanCard(
                  onTap: _review,
                  color: _waiting > 0 ? JanColors.amberLight : null,
                  padding: const EdgeInsets.all(14),
                  borderRadius: JanRadius.mdAll,
                  child: Row(
                    children: [
                      Icon(Icons.fact_check_outlined, color: _waiting > 0 ? JanColors.amberDark : JanColors.muted),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Text(
                          switch (_waiting) {
                            0 => trs('Approval and board settings'),
                            1 => trs('1 post waits for your approval'),
                            _ => trs('{0} posts wait for your approval').replaceAll('{0}', '$_waiting'),
                          },
                          style: TextStyle(
                              fontWeight: FontWeight.w700, color: _waiting > 0 ? JanColors.amberDark : JanColors.ink),
                        ),
                      ),
                      Icon(Icons.chevron_right_rounded, color: JanColors.muted),
                    ],
                  ),
                ),
              ),
            if (_admin)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: Align(
                  alignment: Alignment.centerLeft,
                  child: FilledButton.icon(
                      onPressed: _notice,
                      icon: const Icon(Icons.campaign_outlined),
                      label: const Text('New notice')),
                ),
              ),
            if (posts.isEmpty)
              Text(_filter == null ? 'Nothing here yet. Start with a post or a poll.' : 'Nothing here yet.',
                  style: TextStyle(color: JanColors.muted)),
            for (final p in posts)
              PostCard(
                post: p,
                onTap: () => _open(p),
                onVote: (o) => _change(p, () => CommunityApi.instance.vote(p.postId, o)),
                onComing: (coming) => _change(p, () => CommunityApi.instance.setComing(p.postId, coming)),
              ),
          ],
        ),
      );
    }
    final fab = FloatingActionButton.extended(
      heroTag: 'community-new-post',
      onPressed: _new,
      icon: const Icon(Icons.add_rounded),
      label: Text(_admin ? 'New poll, event or post' : 'New post'),
    );
    if (widget.embedded) {
      return Stack(children: [Positioned.fill(child: list), Positioned(right: 16, bottom: 16, child: fab)]);
    }
    return JanPage(title: 'Community Board', body: list, maxWidth: 760, floatingActionButton: fab);
  }
}

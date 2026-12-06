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
import 'new_post_screen.dart';
import 'post_detail_screen.dart';

/// The community board (Figma "Resident: Community board"): notices from the
/// Society Admin (pinned), polls and posts from members. The Society Admin
/// also sees what the abuse/spam check held back ("To review").
class CommunityBoardScreen extends StatefulWidget {
  final bool embedded;
  const CommunityBoardScreen({super.key, this.embedded = false});

  @override
  State<CommunityBoardScreen> createState() => _CommunityBoardScreenState();
}

class _CommunityBoardScreenState extends State<CommunityBoardScreen> {
  static const _filters = [null, PostKind.notice, PostKind.poll, PostKind.post];
  static const _review = 'REVIEW';

  String? _filter;
  List<CommunityPost>? _posts;
  ReviewList? _reviewList;
  Object? _loadError;

  bool get _admin => SocietySession.instance.isAdmin;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final review = _admin ? await CommunityApi.instance.review() : null;
      final posts = _filter == _review ? review!.posts : await CommunityApi.instance.feed(kind: _filter);
      if (!mounted) return;
      setState(() {
        _posts = posts;
        _reviewList = review;
        _loadError = null;
      });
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

  Future<void> _vote(CommunityPost p, int optionId) async {
    try {
      final updated = await CommunityApi.instance.vote(p.postId, optionId);
      if (!mounted) return;
      setState(() => _posts = [for (final x in _posts ?? const <CommunityPost>[]) x.postId == p.postId ? updated : x]);
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _new() async {
    final created = await Navigator.of(context).push<CommunityPost>(MaterialPageRoute(builder: (_) => const NewPostScreen()));
    if (created == null || !mounted) return;
    if (created.held) {
      ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(trs('Your post is waiting for the Society Admin. Only you can see it now.'))));
    }
    _load();
  }

  static String _filterLabel(String? f) => switch (f) {
        null => 'All',
        PostKind.notice => 'Notices',
        PostKind.poll => 'Polls',
        _ => 'Posts',
      };

  @override
  Widget build(BuildContext context) {
    final posts = _posts;
    final reviewCount = _reviewList?.count ?? 0;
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
                  HelpdeskFilterChip(label: _filterLabel(f), selected: _filter == f, onTap: () => _setFilter(f)),
                if (_admin)
                  HelpdeskFilterChip(
                      label: 'To review', count: reviewCount, selected: _filter == _review, onTap: () => _setFilter(_review)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            if (posts.isEmpty)
              Text(_filter == _review ? 'Nothing is waiting for review.' : 'Nothing here yet. Start with a post or a poll.',
                  style: const TextStyle(color: JanColors.muted)),
            for (final p in posts) PostCard(post: p, onTap: () => _open(p), onVote: (o) => _vote(p, o)),
            if (_filter == _review && (_reviewList?.comments.isNotEmpty ?? false)) ...[
              const SizedBox(height: JanSpace.sm),
              Text(trs('{0} comments wait for review. Open the post to see them.')
                  .replaceAll('{0}', '${_reviewList!.comments.length}'),
                  style: const TextStyle(color: JanColors.muted)),
            ],
          ],
        ),
      );
    }
    final fab = FloatingActionButton.extended(
      heroTag: 'community-new-post',
      onPressed: _new,
      icon: const Icon(Icons.add_rounded),
      label: const Text('New post'),
    );
    if (widget.embedded) {
      return Stack(children: [Positioned.fill(child: list), Positioned(right: 16, bottom: 16, child: fab)]);
    }
    return JanPage(title: 'Community', body: list, maxWidth: 760, floatingActionButton: fab);
  }
}

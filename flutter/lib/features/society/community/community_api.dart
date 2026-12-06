import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../society_api.dart';

/// JanNet Society Section 5: the community board.
class PostKind {
  static const post = 'POST';
  static const poll = 'POLL';
  static const notice = 'NOTICE';

  /// English label; the Text widget translates it.
  static String label(String kind) => switch (kind) {
        poll => 'Poll',
        notice => 'Notice',
        _ => 'Post',
      };
}

class PollOption {
  final int optionId;
  final String label;
  final int votes;
  final int percent;
  const PollOption({required this.optionId, required this.label, this.votes = 0, this.percent = 0});

  factory PollOption.fromJson(Map<String, dynamic> json) => PollOption(
        optionId: (json['optionId'] as num).toInt(),
        label: json['label'] as String? ?? '',
        votes: (json['votes'] as num?)?.toInt() ?? 0,
        percent: (json['percent'] as num?)?.toInt() ?? 0,
      );
}

class CommunityPost {
  final String postId;
  final String kind;
  final String? title;
  final String body;
  final String authorName;
  final String? authorUnitLabel;
  final String status;
  final String? moderationNote;
  final bool pinned;
  final DateTime? createdAt;
  final DateTime? pollClosesAt;
  final bool pollOpen;
  final List<PollOption> options;
  final int totalVotes;
  final int? myOptionId;
  final int commentCount;
  final bool mine;
  final bool canDelete;
  final bool canPin;
  final bool canModerate;

  const CommunityPost({
    required this.postId,
    required this.kind,
    required this.body,
    required this.authorName,
    required this.status,
    this.title,
    this.authorUnitLabel,
    this.moderationNote,
    this.pinned = false,
    this.createdAt,
    this.pollClosesAt,
    this.pollOpen = false,
    this.options = const [],
    this.totalVotes = 0,
    this.myOptionId,
    this.commentCount = 0,
    this.mine = false,
    this.canDelete = false,
    this.canPin = false,
    this.canModerate = false,
  });

  factory CommunityPost.fromJson(Map<String, dynamic> json) => CommunityPost(
        postId: json['postId'] as String,
        kind: json['kind'] as String? ?? PostKind.post,
        title: json['title'] as String?,
        body: json['body'] as String? ?? '',
        authorName: json['authorName'] as String? ?? 'Member',
        authorUnitLabel: json['authorUnitLabel'] as String?,
        status: json['status'] as String? ?? 'VISIBLE',
        moderationNote: json['moderationNote'] as String?,
        pinned: json['pinned'] == true,
        createdAt: parseApiTimestamp(json['createdAt']),
        pollClosesAt: parseApiTimestamp(json['pollClosesAt']),
        pollOpen: json['pollOpen'] == true,
        options: (json['options'] as List<dynamic>? ?? const [])
            .map((e) => PollOption.fromJson(e as Map<String, dynamic>))
            .toList(),
        totalVotes: (json['totalVotes'] as num?)?.toInt() ?? 0,
        myOptionId: (json['myOptionId'] as num?)?.toInt(),
        commentCount: (json['commentCount'] as num?)?.toInt() ?? 0,
        mine: json['mine'] == true,
        canDelete: json['canDelete'] == true,
        canPin: json['canPin'] == true,
        canModerate: json['canModerate'] == true,
      );

  bool get held => status == 'HELD';

  /// "Asha, B-204"
  String get byline => authorUnitLabel == null ? authorName : '$authorName, $authorUnitLabel';
}

class CommunityComment {
  final String commentId;
  final String authorName;
  final String? authorUnitLabel;
  final String body;
  final String status;
  final DateTime? createdAt;
  final bool mine;
  final bool canDelete;
  final bool canModerate;

  const CommunityComment({required this.commentId, required this.authorName, required this.body, required this.status,
      this.authorUnitLabel, this.createdAt, this.mine = false, this.canDelete = false, this.canModerate = false});

  factory CommunityComment.fromJson(Map<String, dynamic> json) => CommunityComment(
        commentId: json['commentId'] as String,
        authorName: json['authorName'] as String? ?? 'Member',
        authorUnitLabel: json['authorUnitLabel'] as String?,
        body: json['body'] as String? ?? '',
        status: json['status'] as String? ?? 'VISIBLE',
        createdAt: parseApiTimestamp(json['createdAt']),
        mine: json['mine'] == true,
        canDelete: json['canDelete'] == true,
        canModerate: json['canModerate'] == true,
      );

  bool get held => status == 'HELD';
}

class PostDetail {
  final CommunityPost post;
  final List<CommunityComment> comments;
  const PostDetail({required this.post, required this.comments});

  factory PostDetail.fromJson(Map<String, dynamic> json) => PostDetail(
        post: CommunityPost.fromJson(json['post'] as Map<String, dynamic>),
        comments: (json['comments'] as List<dynamic>? ?? const [])
            .map((e) => CommunityComment.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

class ReviewList {
  final List<CommunityPost> posts;
  final List<CommunityComment> comments;
  const ReviewList({required this.posts, required this.comments});

  factory ReviewList.fromJson(Map<String, dynamic> json) => ReviewList(
        posts: (json['posts'] as List<dynamic>? ?? const [])
            .map((e) => CommunityPost.fromJson(e as Map<String, dynamic>))
            .toList(),
        comments: (json['comments'] as List<dynamic>? ?? const [])
            .map((e) => CommunityComment.fromJson(e as Map<String, dynamic>))
            .toList(),
      );

  int get count => posts.length + comments.length;
}

class CommunityApi {
  CommunityApi._();
  static final CommunityApi instance = CommunityApi._();

  static const _base = '/society/community';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  CommunityPost _post(dynamic json) => CommunityPost.fromJson(json as Map<String, dynamic>);

  Future<List<CommunityPost>> feed({String? kind, int page = 0}) async {
    final json = await _society.inSociety((t) => _api.get('$_base/posts',
        query: {if (kind != null) 'kind': kind, if (page > 0) 'page': '$page'}, bearer: t)) as List<dynamic>;
    return json.map(_post).toList();
  }

  Future<PostDetail> detail(String postId) async => PostDetail.fromJson(
      await _society.inSociety((t) => _api.get('$_base/posts/$postId', bearer: t)) as Map<String, dynamic>);

  /// closesAt is sent as UTC wall-clock time without an offset, which is how the backend stores times.
  Future<CommunityPost> create({required String kind, String? title, String? body, List<String>? options,
          DateTime? closesAt}) async =>
      _post(await _society.inSociety((t) => _api.post('$_base/posts', bearer: t, body: {
            'kind': kind,
            if (title != null && title.trim().isNotEmpty) 'title': title.trim(),
            if (body != null && body.trim().isNotEmpty) 'body': body.trim(),
            if (options != null) 'options': options.map((o) => o.trim()).where((o) => o.isNotEmpty).toList(),
            if (closesAt != null) 'closesAt': utcWallClock(closesAt),
          })));

  Future<void> delete(String postId) async => _society.inSociety((t) => _api.delete('$_base/posts/$postId', bearer: t));

  Future<CommunityPost> vote(String postId, int optionId) async => _post(await _society
      .inSociety((t) => _api.post('$_base/posts/$postId/vote', bearer: t, body: {'optionId': optionId})));

  Future<CommunityComment> comment(String postId, String body) async => CommunityComment.fromJson(await _society
      .inSociety((t) => _api.post('$_base/posts/$postId/comments', bearer: t, body: {'body': body.trim()}))
      as Map<String, dynamic>);

  Future<CommunityPost> pin(String postId, bool pinned) async =>
      _post(await _society.inSociety((t) => _api.post('$_base/posts/$postId/pin', bearer: t, body: {'pinned': pinned})));

  /// action: APPROVE or HIDE (Society Admin).
  Future<CommunityPost> moderatePost(String postId, String action) async => _post(await _society
      .inSociety((t) => _api.post('$_base/posts/$postId/moderate', bearer: t, body: {'action': action})));

  Future<void> deleteComment(String commentId) async =>
      _society.inSociety((t) => _api.delete('$_base/comments/$commentId', bearer: t));

  Future<CommunityComment> moderateComment(String commentId, String action) async => CommunityComment.fromJson(
      await _society.inSociety((t) => _api.post('$_base/comments/$commentId/moderate', bearer: t, body: {'action': action}))
          as Map<String, dynamic>);

  Future<ReviewList> review() async => ReviewList.fromJson(
      await _society.inSociety((t) => _api.get('$_base/review', bearer: t)) as Map<String, dynamic>);
}

/// "2026-12-10T15:30:00": the UTC wall-clock time the backend's LocalDateTime fields expect.
String utcWallClock(DateTime time) {
  final u = time.toUtc();
  String two(int v) => v.toString().padLeft(2, '0');
  return '${u.year.toString().padLeft(4, '0')}-${two(u.month)}-${two(u.day)}T${two(u.hour)}:${two(u.minute)}:${two(u.second)}';
}

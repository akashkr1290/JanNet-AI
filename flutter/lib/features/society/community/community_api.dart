import '../../../core/api/api_client.dart';
import '../../../core/api/api_config.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../society_api.dart';

/// JanNet Society Section 5: the community board.
class PostKind {
  static const post = 'POST';
  static const poll = 'POLL';
  static const notice = 'NOTICE';
  static const event = 'EVENT';

  /// Only the Society Admin makes these.
  static const official = [notice, event];

  /// English label; the Text widget translates it.
  static String label(String kind) => switch (kind) {
        poll => 'Poll',
        notice => 'Notice',
        event => 'Event',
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

/// Who a notice is for.
class NoticeAudience {
  static const all = 'ALL';
  static const units = 'UNITS';
  static const choices = [all, units, 'OWNERS', 'LATE', 'STAFF'];

  static String label(String audience) => switch (audience) {
        units => 'Some flats',
        'OWNERS' => 'Only owners',
        'LATE' => 'Flats with late bills',
        'STAFF' => 'Staff',
        _ => 'Everybody',
      };
}

/// [people] and [seen] are filled for the Society Admin only; 0 people: an old
/// notice from before they were counted.
class NoticeInfo {
  final bool urgent;
  final String? fileName;
  final String? audience;
  final String? audienceLabel;
  final DateTime? sendAt;
  final int people;
  final int seen;
  const NoticeInfo({
    this.urgent = false,
    this.fileName,
    this.audience,
    this.audienceLabel,
    this.sendAt,
    this.people = 0,
    this.seen = 0,
  });

  factory NoticeInfo.fromJson(Map<String, dynamic> json) => NoticeInfo(
        urgent: json['urgent'] == true,
        fileName: json['fileName'] as String?,
        audience: json['audience'] as String?,
        audienceLabel: json['audienceLabel'] as String?,
        sendAt: parseApiTimestamp(json['sendAt']),
        people: (json['people'] as num?)?.toInt() ?? 0,
        seen: (json['seen'] as num?)?.toInt() ?? 0,
      );
}

/// A notice to send. [sendAt] null: now.
class NoticeDraft {
  final String title;
  final String body;
  final String audience;
  final List<String> unitIds;
  final bool urgent;
  final DateTime? sendAt;
  final UploadFile? file;
  const NoticeDraft({
    required this.title,
    required this.body,
    this.audience = NoticeAudience.all,
    this.unitIds = const [],
    this.urgent = false,
    this.sendAt,
    this.file,
  });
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

  /// Only for an event: when, where, how many come, and whether I do.
  final DateTime? eventAt;
  final String? eventPlace;
  final int coming;
  final bool iCome;
  final bool eventOpen;
  final int commentCount;
  final bool mine;
  final bool canDelete;
  final bool canPin;
  final bool canModerate;
  final NoticeInfo? notice;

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
    this.eventAt,
    this.eventPlace,
    this.coming = 0,
    this.iCome = false,
    this.eventOpen = false,
    this.commentCount = 0,
    this.mine = false,
    this.canDelete = false,
    this.canPin = false,
    this.canModerate = false,
    this.notice,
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
        eventAt: parseApiTimestamp(json['eventAt']),
        eventPlace: json['eventPlace'] as String?,
        coming: (json['coming'] as num?)?.toInt() ?? 0,
        iCome: json['iCome'] == true,
        eventOpen: json['eventOpen'] == true,
        commentCount: (json['commentCount'] as num?)?.toInt() ?? 0,
        mine: json['mine'] == true,
        canDelete: json['canDelete'] == true,
        canPin: json['canPin'] == true,
        canModerate: json['canModerate'] == true,
        notice: json['notice'] is Map<String, dynamic>
            ? NoticeInfo.fromJson(json['notice'] as Map<String, dynamic>)
            : null,
      );

  bool get held => status == 'HELD';

  /// A notice that is sent later; only the Society Admin sees it.
  bool get planned => status == 'PLANNED';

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

/// What the Society Admin decided for the board.
class BoardSettings {
  final bool approveEveryPost;
  final bool residentPolls;
  const BoardSettings({this.approveEveryPost = false, this.residentPolls = true});

  factory BoardSettings.fromJson(Map<String, dynamic> json) =>
      BoardSettings(approveEveryPost: json['approveEveryPost'] == true, residentPolls: json['residentPolls'] != false);

  Map<String, dynamic> toJson() => {'approveEveryPost': approveEveryPost, 'residentPolls': residentPolls};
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

  Future<BoardSettings> settings() async => BoardSettings.fromJson(
      await _society.inSociety((t) => _api.get('$_base/settings', bearer: t)) as Map<String, dynamic>);

  Future<BoardSettings> saveSettings(BoardSettings settings) async => BoardSettings.fromJson(await _society
      .inSociety((t) => _api.put('$_base/settings', bearer: t, body: settings.toJson())) as Map<String, dynamic>);

  /// closesAt and eventAt are sent as UTC wall-clock time without an offset, which is how the backend stores times.
  Future<CommunityPost> create({required String kind, String? title, String? body, List<String>? options,
          DateTime? closesAt, DateTime? eventAt, String? eventPlace}) async =>
      _post(await _society.inSociety((t) => _api.post('$_base/posts', bearer: t, body: {
            'kind': kind,
            if (title != null && title.trim().isNotEmpty) 'title': title.trim(),
            if (body != null && body.trim().isNotEmpty) 'body': body.trim(),
            if (options != null) 'options': options.map((o) => o.trim()).where((o) => o.isNotEmpty).toList(),
            if (closesAt != null) 'closesAt': utcWallClock(closesAt),
            if (eventAt != null) 'eventAt': utcWallClock(eventAt),
            if (eventPlace != null && eventPlace.trim().isNotEmpty) 'eventPlace': eventPlace.trim(),
          })));

  Future<void> sendNotice(NoticeDraft d) => _society.inSociety((t) => _api.postMultipartFiles('$_base/notices',
      fields: {
        'title': d.title,
        'body': d.body,
        'audience': d.audience,
        if (d.unitIds.isNotEmpty) 'unitIds': d.unitIds.join(','),
        'urgent': '${d.urgent}',
        if (d.sendAt != null) 'sendAt': utcWallClock(d.sendAt!),
      },
      filePart: 'file',
      files: [if (d.file != null) d.file!],
      bearer: t));

  /// Best effort: the notices among these posts were shown to me.
  Future<void> seen(List<CommunityPost> posts) async {
    final ids = [
      for (final p in posts)
        if (p.kind == PostKind.notice && !p.planned) p.postId
    ];
    if (ids.isEmpty) return;
    try {
      await _society.inSociety((t) => _api.post('$_base/notices/seen', bearer: t, body: {'postIds': ids}));
    } catch (_) {
      // Counted the next time.
    }
  }

  /// Tells everybody who has not opened it. Returns how many.
  Future<int> remindNotice(String postId) async => ((await _society
              .inSociety((t) => _api.post('$_base/notices/$postId/remind', bearer: t, body: const {}))
          as Map<String, dynamic>)['count'] as num)
      .toInt();

  Future<Uri> noticeFile(String postId) async => Uri.parse(ApiConfig.resolve((await _society
      .inSociety((t) => _api.post('$_base/notices/$postId/file', bearer: t, body: const {}))
      as Map<String, dynamic>)['url'] as String));

  Future<void> delete(String postId) async => _society.inSociety((t) => _api.delete('$_base/posts/$postId', bearer: t));

  Future<CommunityPost> vote(String postId, int optionId) async => _post(await _society
      .inSociety((t) => _api.post('$_base/posts/$postId/vote', bearer: t, body: {'optionId': optionId})));

  Future<CommunityPost> setComing(String postId, bool coming) async => _post(await _society
      .inSociety((t) => _api.post('$_base/posts/$postId/coming', bearer: t, body: {'coming': coming})));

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

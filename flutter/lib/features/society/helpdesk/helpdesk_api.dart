import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../society_api.dart';

/// JanNet Society helpdesk: statuses as sent by the backend (HelpdeskStatus).
class HelpdeskStatus {
  static const needsCategory = 'NEEDS_CATEGORY';
  static const open = 'OPEN';
  static const assigned = 'ASSIGNED';
  static const inProgress = 'IN_PROGRESS';
  static const resolved = 'RESOLVED';
  static const closed = 'CLOSED';
  static const cancelled = 'CANCELLED';

  /// English label; the Text widget translates it.
  static String label(String status) => switch (status) {
        needsCategory => 'Needs category',
        open => 'Open',
        assigned => 'Assigned',
        inProgress => 'In progress',
        resolved => 'Resolved',
        closed => 'Closed',
        cancelled => 'Cancelled',
        _ => status,
      };
}

/// Buttons the viewer may use for one complaint (the server checks again).
class ComplaintActions {
  final bool canCancel;
  final bool canClose;
  final bool canReopen;
  final bool canSetCategory;
  final bool canAssign;
  final bool canStart;
  final bool canResolve;

  const ComplaintActions({
    this.canCancel = false,
    this.canClose = false,
    this.canReopen = false,
    this.canSetCategory = false,
    this.canAssign = false,
    this.canStart = false,
    this.canResolve = false,
  });

  bool get any => canCancel || canClose || canReopen || canSetCategory || canAssign || canStart || canResolve;

  factory ComplaintActions.fromJson(Map<String, dynamic>? json) => json == null
      ? const ComplaintActions()
      : ComplaintActions(
          canCancel: json['canCancel'] == true,
          canClose: json['canClose'] == true,
          canReopen: json['canReopen'] == true,
          canSetCategory: json['canSetCategory'] == true,
          canAssign: json['canAssign'] == true,
          canStart: json['canStart'] == true,
          canResolve: json['canResolve'] == true,
        );
}

class HelpdeskCategory {
  final String code;
  final String name;
  final int slaHours;

  const HelpdeskCategory({required this.code, required this.name, required this.slaHours});

  factory HelpdeskCategory.fromJson(Map<String, dynamic> json) => HelpdeskCategory(
        code: json['code'] as String? ?? '',
        name: json['name'] as String? ?? '',
        slaHours: (json['slaHours'] as num?)?.toInt() ?? 0,
      );
}

/// One complaint in a list.
class ComplaintSummary {
  final String complaintId;
  final String number;
  final String status;
  final String? categoryCode;
  final String? categoryName;
  final String unitLabel;
  final String locationType;
  final String title;
  final String? workerName;
  final bool escalated;
  final DateTime? createdAt;
  final DateTime? dueAt;

  const ComplaintSummary({
    required this.complaintId,
    required this.number,
    required this.status,
    this.categoryCode,
    this.categoryName,
    required this.unitLabel,
    required this.locationType,
    required this.title,
    this.workerName,
    this.escalated = false,
    this.createdAt,
    this.dueAt,
  });

  bool get commonArea => locationType == 'COMMON';

  factory ComplaintSummary.fromJson(Map<String, dynamic> json) => ComplaintSummary(
        complaintId: json['complaintId'] as String? ?? '',
        number: json['number'] as String? ?? '',
        status: json['status'] as String? ?? '',
        categoryCode: json['categoryCode'] as String?,
        categoryName: json['categoryName'] as String?,
        unitLabel: json['unitLabel'] as String? ?? '',
        locationType: json['locationType'] as String? ?? 'FLAT',
        title: json['title'] as String? ?? '',
        workerName: json['workerName'] as String?,
        escalated: json['escalated'] == true,
        createdAt: parseApiTimestamp(json['createdAt']),
        dueAt: parseApiTimestamp(json['dueAt']),
      );
}

class ComplaintPhoto {
  final String kind;
  final String url;

  const ComplaintPhoto({required this.kind, required this.url});

  bool get isAfter => kind == 'AFTER';

  factory ComplaintPhoto.fromJson(Map<String, dynamic> json) =>
      ComplaintPhoto(kind: json['kind'] as String? ?? 'BEFORE', url: json['url'] as String? ?? '');
}

class ComplaintEvent {
  final String type;
  final String? fromStatus;
  final String? toStatus;
  final String actorRole;
  final String? note;
  final DateTime? at;

  const ComplaintEvent({required this.type, this.fromStatus, this.toStatus, required this.actorRole, this.note, this.at});

  factory ComplaintEvent.fromJson(Map<String, dynamic> json) => ComplaintEvent(
        type: json['type'] as String? ?? '',
        fromStatus: json['fromStatus'] as String?,
        toStatus: json['toStatus'] as String?,
        actorRole: json['actorRole'] as String? ?? '',
        note: json['note'] as String?,
        at: parseApiTimestamp(json['at']),
      );

  /// English label of the step; the Text widget translates it.
  String get label => switch (type) {
        'FILED' => 'Filed',
        'CATEGORY_SET' => 'Category set',
        'ASSIGNED' => 'Assigned to a worker',
        'REASSIGNED' => 'Given to another worker',
        'STARTED' => 'Work started',
        'RESOLVED' => 'Marked as fixed',
        'CLOSED' => 'Closed by the resident',
        'AUTO_CLOSED' => 'Closed automatically',
        'REOPENED' => 'Reopened by the resident',
        'CANCELLED' => 'Cancelled by the resident',
        'ESCALATED' => 'Past the time limit',
        _ => type,
      };
}

class ComplaintDetail {
  final String complaintId;
  final String number;
  final String status;
  final String? categoryCode;
  final String? categoryName;
  final String? categorySource;
  final double? aiConfidence;
  final String? aiSummary;
  final String unitLabel;
  final String locationType;
  final String description;
  final String? raisedByName;
  final String? workerMembershipId;
  final String? workerName;
  final String? resolutionNote;
  final int? rating;
  final String? ratingComment;
  final int reopenCount;
  final bool escalated;
  final DateTime? createdAt;
  final DateTime? dueAt;
  final DateTime? resolvedAt;
  final DateTime? closedAt;
  final String? closedBy;
  final List<ComplaintPhoto> photos;
  final List<ComplaintEvent> history;
  final ComplaintActions actions;

  const ComplaintDetail({
    required this.complaintId,
    required this.number,
    required this.status,
    this.categoryCode,
    this.categoryName,
    this.categorySource,
    this.aiConfidence,
    this.aiSummary,
    required this.unitLabel,
    required this.locationType,
    required this.description,
    this.raisedByName,
    this.workerMembershipId,
    this.workerName,
    this.resolutionNote,
    this.rating,
    this.ratingComment,
    this.reopenCount = 0,
    this.escalated = false,
    this.createdAt,
    this.dueAt,
    this.resolvedAt,
    this.closedAt,
    this.closedBy,
    this.photos = const [],
    this.history = const [],
    this.actions = const ComplaintActions(),
  });

  bool get commonArea => locationType == 'COMMON';
  bool get categoryByAi => categorySource == 'AI';
  List<ComplaintPhoto> get beforePhotos => photos.where((p) => !p.isAfter).toList();
  List<ComplaintPhoto> get afterPhotos => photos.where((p) => p.isAfter).toList();

  factory ComplaintDetail.fromJson(Map<String, dynamic> json) => ComplaintDetail(
        complaintId: json['complaintId'] as String? ?? '',
        number: json['number'] as String? ?? '',
        status: json['status'] as String? ?? '',
        categoryCode: json['categoryCode'] as String?,
        categoryName: json['categoryName'] as String?,
        categorySource: json['categorySource'] as String?,
        aiConfidence: (json['aiConfidence'] as num?)?.toDouble(),
        aiSummary: json['aiSummary'] as String?,
        unitLabel: json['unitLabel'] as String? ?? '',
        locationType: json['locationType'] as String? ?? 'FLAT',
        description: json['description'] as String? ?? '',
        raisedByName: json['raisedByName'] as String?,
        workerMembershipId: json['workerMembershipId'] as String?,
        workerName: json['workerName'] as String?,
        resolutionNote: json['resolutionNote'] as String?,
        rating: (json['rating'] as num?)?.toInt(),
        ratingComment: json['ratingComment'] as String?,
        reopenCount: (json['reopenCount'] as num?)?.toInt() ?? 0,
        escalated: json['escalated'] == true,
        createdAt: parseApiTimestamp(json['createdAt']),
        dueAt: parseApiTimestamp(json['dueAt']),
        resolvedAt: parseApiTimestamp(json['resolvedAt']),
        closedAt: parseApiTimestamp(json['closedAt']),
        closedBy: json['closedBy'] as String?,
        photos: ((json['photos'] as List?) ?? const [])
            .map((e) => ComplaintPhoto.fromJson(e as Map<String, dynamic>))
            .toList(),
        history: ((json['history'] as List?) ?? const [])
            .map((e) => ComplaintEvent.fromJson(e as Map<String, dynamic>))
            .toList(),
        actions: ComplaintActions.fromJson(json['actions'] as Map<String, dynamic>?),
      );
}

/// A worker the maintenance team can give a job to.
class WorkerOption {
  final String membershipId;
  final String name;

  /// Codes of the categories this worker does, and their names to show.
  final List<String> trades;
  final List<String> tradeNames;
  final int openJobs;
  final bool matchesCategory;
  final bool suggested;

  const WorkerOption({
    required this.membershipId,
    required this.name,
    this.trades = const [],
    this.tradeNames = const [],
    this.openJobs = 0,
    this.matchesCategory = false,
    this.suggested = false,
  });

  factory WorkerOption.fromJson(Map<String, dynamic> json) => WorkerOption(
        membershipId: json['membershipId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        trades: (json['trades'] as List?)?.cast<String>() ?? const [],
        tradeNames: (json['tradeNames'] as List?)?.cast<String>() ?? const [],
        openJobs: (json['openJobs'] as num?)?.toInt() ?? 0,
        matchesCategory: json['matchesCategory'] == true,
        suggested: json['suggested'] == true,
      );
}

/// Calls for the helpdesk inside the current society (society token).
class HelpdeskApi {
  HelpdeskApi._();
  static final HelpdeskApi instance = HelpdeskApi._();

  static const _base = '/society/helpdesk';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  List<ComplaintSummary> _summaries(dynamic json) =>
      (json as List<dynamic>).map((e) => ComplaintSummary.fromJson(e as Map<String, dynamic>)).toList();

  ComplaintDetail _detail(dynamic json) => ComplaintDetail.fromJson(json as Map<String, dynamic>);

  Future<List<HelpdeskCategory>> categories() async {
    final json = await _society.inSociety((t) => _api.get('$_base/categories', bearer: t)) as List<dynamic>;
    return json.map((e) => HelpdeskCategory.fromJson(e as Map<String, dynamic>)).toList();
  }

  /// Society Admin: adds a category, or changes the one with [code].
  Future<void> saveCategory({String? code, required String name, required int slaHours}) async {
    final body = {'name': name, 'slaHours': slaHours};
    await _society.inSociety((t) => code == null
        ? _api.post('$_base/categories', bearer: t, body: body)
        : _api.put('$_base/categories/$code', bearer: t, body: body));
  }

  Future<void> removeCategory(String code) async {
    await _society.inSociety((t) => _api.delete('$_base/categories/$code', bearer: t));
  }

  // ---- residents ----

  Future<ComplaintDetail> file({
    required String unitId,
    required String locationType,
    required String description,
    List<UploadFile> photos = const [],
  }) async {
    return _detail(await _society.inSociety((t) => _api.postMultipartFiles('$_base/complaints',
        fields: {'unitId': unitId, 'locationType': locationType, 'description': description},
        files: photos,
        bearer: t)));
  }

  Future<List<ComplaintSummary>> mine(String group) async =>
      _summaries(await _society.inSociety((t) => _api.get('$_base/complaints/mine', query: {'group': group}, bearer: t)));

  /// Owner or co-owner: repairs inside their flat, also those the tenant filed.
  Future<List<ComplaintSummary>> ofFlat(String unitId) async => _summaries(
      await _society.inSociety((t) => _api.get('$_base/complaints/of-flat', query: {'unitId': unitId}, bearer: t)));

  Future<ComplaintDetail> detail(String id) async =>
      _detail(await _society.inSociety((t) => _api.get('$_base/complaints/$id', bearer: t)));

  Future<ComplaintDetail> cancel(String id) async =>
      _detail(await _society.inSociety((t) => _api.post('$_base/complaints/$id/cancel', bearer: t)));

  Future<ComplaintDetail> close(String id, {int? rating, String? comment}) async =>
      _detail(await _society.inSociety((t) => _api.post('$_base/complaints/$id/close', bearer: t, body: {
            if (rating != null) 'rating': rating,
            if (comment != null && comment.trim().isNotEmpty) 'comment': comment.trim(),
          })));

  Future<ComplaintDetail> reopen(String id, String reason) async => _detail(await _society
      .inSociety((t) => _api.post('$_base/complaints/$id/reopen', bearer: t, body: {'reason': reason})));

  // ---- maintenance team and Society Admin ----

  Future<List<ComplaintSummary>> queue({String status = 'ACTIVE', bool escalated = false}) async =>
      _summaries(await _society.inSociety((t) => _api.get('$_base/queue',
          query: {'status': status, if (escalated) 'escalated': 'true'}, bearer: t)));

  Future<ComplaintDetail> setCategory(String id, String categoryCode) async => _detail(await _society.inSociety(
      (t) => _api.post('$_base/complaints/$id/category', bearer: t, body: {'categoryCode': categoryCode})));

  Future<List<WorkerOption>> workersFor(String id) async {
    final json = await _society.inSociety((t) => _api.get('$_base/complaints/$id/workers', bearer: t)) as List<dynamic>;
    return json.map((e) => WorkerOption.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<ComplaintDetail> assign(String id, String workerMembershipId) async => _detail(await _society.inSociety(
      (t) => _api.post('$_base/complaints/$id/assign', bearer: t, body: {'workerMembershipId': workerMembershipId})));

  Future<List<WorkerOption>> workers() async {
    final json = await _society.inSociety((t) => _api.get('$_base/workers', bearer: t)) as List<dynamic>;
    return json.map((e) => WorkerOption.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<WorkerOption> setTrades(String membershipId, List<String> categoryCodes) async {
    final json = await _society.inSociety((t) =>
        _api.put('$_base/workers/$membershipId/trades', bearer: t, body: {'categoryCodes': categoryCodes}));
    return WorkerOption.fromJson(json as Map<String, dynamic>);
  }

  // ---- workers ----

  Future<List<ComplaintSummary>> jobs(String group) async =>
      _summaries(await _society.inSociety((t) => _api.get('$_base/jobs', query: {'group': group}, bearer: t)));

  Future<ComplaintDetail> start(String id) async =>
      _detail(await _society.inSociety((t) => _api.post('$_base/complaints/$id/start', bearer: t)));

  Future<ComplaintDetail> resolve(String id, {String? note, required List<UploadFile> photos}) async {
    return _detail(await _society.inSociety((t) => _api.postMultipartFiles('$_base/complaints/$id/resolve',
        fields: {if (note != null && note.trim().isNotEmpty) 'note': note.trim()}, files: photos, bearer: t)));
  }
}

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../core/api/api_client.dart';
import '../../core/api/api_config.dart';
import '../../core/api/api_exception.dart';
import '../../core/api/upload_file.dart';

/// JanNet Society: roles a person can hold inside a society (backend SocietyRole).
class SocietyRole {
  static const admin = 'SOCIETY_ADMIN';
  static const treasurer = 'TREASURER';
  static const committee = 'COMMITTEE';
  static const maintenance = 'MAINTENANCE';
  static const worker = 'WORKER';
  static const guard = 'GUARD';
  static const owner = 'OWNER';
  static const coOwner = 'CO_OWNER';
  static const tenant = 'TENANT';
  static const family = 'FAMILY';

  static const residents = [owner, coOwner, tenant, family];

  /// What a person can ask to join as; a co-owner is invited by the owner.
  static const joinable = [owner, tenant, family];
  static const staff = [admin, maintenance, worker, guard];

  /// Who leads the society.
  static const team = [admin, treasurer, committee];

  /// English label; the Text widget translates it.
  static String label(String role) => switch (role) {
        admin => 'Society Admin',
        treasurer => 'Treasurer',
        committee => 'Committee member',
        maintenance => 'Maintenance',
        worker => 'Worker',
        guard => 'Guard',
        owner => 'Owner',
        coOwner => 'Co-owner',
        tenant => 'Tenant',
        family => 'Family member',
        _ => role,
      };
}

/// One of my memberships or join requests (GET /societies/mine).
class SocietyMembership {
  final String membershipId;
  final String societyId;
  final String societyName;
  final String societyStatus;
  final String role;
  final String status;
  final String? unitLabel;
  final String? unitId;

  /// While the request waits: is a proof added, and did the Society Admin ask for one?
  final bool proofAdded;
  final bool proofRequested;

  const SocietyMembership({
    required this.membershipId,
    required this.societyId,
    required this.societyName,
    required this.societyStatus,
    required this.role,
    required this.status,
    this.unitLabel,
    this.unitId,
    this.proofAdded = false,
    this.proofRequested = false,
  });

  bool get isApproved => status == 'APPROVED';
  bool get isPending => status == 'PENDING';
  bool get societyActive => societyStatus == 'ACTIVE';

  factory SocietyMembership.fromJson(Map<String, dynamic> json) => SocietyMembership(
        membershipId: json['membershipId'] as String? ?? '',
        societyId: json['societyId'] as String? ?? '',
        societyName: json['societyName'] as String? ?? '',
        societyStatus: json['societyStatus'] as String? ?? '',
        role: json['role'] as String? ?? '',
        status: json['status'] as String? ?? '',
        unitLabel: json['unitLabel'] as String?,
        unitId: json['unitId'] as String?,
        proofAdded: json['proofAdded'] as bool? ?? false,
        proofRequested: json['proofRequested'] as bool? ?? false,
      );
}

/// A society I can enter: one society, with all my approved roles in it.
class EnterableSociety {
  final String societyId;
  final String name;
  final List<String> roles;

  const EnterableSociety({required this.societyId, required this.name, required this.roles});

  /// Groups approved memberships of ACTIVE societies by society.
  static List<EnterableSociety> fromMemberships(List<SocietyMembership> memberships) {
    final byId = <String, EnterableSociety>{};
    for (final m in memberships) {
      if (!m.isApproved || !m.societyActive) continue;
      final existing = byId[m.societyId];
      byId[m.societyId] = EnterableSociety(
        societyId: m.societyId,
        name: m.societyName,
        roles: [...?existing?.roles, if (!(existing?.roles.contains(m.role) ?? false)) m.role],
      );
    }
    return byId.values.toList();
  }
}

class SocietySearchResult {
  final String societyId;
  final String name;
  final String? city;
  final String? state;
  final String? pincode;

  const SocietySearchResult({required this.societyId, required this.name, this.city, this.state, this.pincode});

  String get place => [city, state, pincode].whereType<String>().where((s) => s.isNotEmpty).join(', ');

  factory SocietySearchResult.fromJson(Map<String, dynamic> json) => SocietySearchResult(
        societyId: json['societyId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        city: json['city'] as String?,
        state: json['state'] as String?,
        pincode: json['pincode'] as String?,
      );
}

class UnitOption {
  final String unitId;
  final String label;
  final String? blockName;
  final String? unitType;
  final int? floor;
  final String? blockId;

  /// People living in the unit and open join requests; only the Society Admin gets them.
  final int? residents;
  final int? waiting;

  const UnitOption({
    required this.unitId,
    required this.label,
    this.blockName,
    this.unitType,
    this.floor,
    this.blockId,
    this.residents,
    this.waiting,
  });

  factory UnitOption.fromJson(Map<String, dynamic> json) => UnitOption(
        unitId: (json['unitId'] as String?) ?? '',
        label: json['label'] as String? ?? '',
        blockName: (json['blockName'] as String?),
        unitType: json['unitType'] as String?,
        floor: (json['floor'] as num?)?.toInt(),
        blockId: json['blockId'] as String?,
        residents: (json['residents'] as num?)?.toInt(),
        waiting: (json['waiting'] as num?)?.toInt(),
      );
}

class BlockInfo {
  final String blockId;
  final String name;
  final String kind;
  final int unitCount;

  const BlockInfo({required this.blockId, required this.name, required this.kind, required this.unitCount});

  factory BlockInfo.fromJson(Map<String, dynamic> json) => BlockInfo(
        blockId: json['blockId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        kind: json['kind'] as String? ?? 'TOWER',
        unitCount: (json['unitCount'] as num?)?.toInt() ?? 0,
      );
}

class BulkUnitsResult {
  final int created;
  final int skipped;
  final int blocksCreated;
  final List<String> errors;

  const BulkUnitsResult({required this.created, required this.skipped, required this.blocksCreated, required this.errors});

  factory BulkUnitsResult.fromJson(Map<String, dynamic> json) => BulkUnitsResult(
        created: (json['created'] as num?)?.toInt() ?? 0,
        skipped: (json['skipped'] as num?)?.toInt() ?? 0,
        blocksCreated: (json['blocksCreated'] as num?)?.toInt() ?? 0,
        errors: (json['errors'] as List?)?.cast<String>() ?? const [],
      );
}

/// What a resident may add as proof of the flat (backend ProofType).
class ProofType {
  static const rentAgreement = 'RENT_AGREEMENT';
  static const electricityBill = 'ELECTRICITY_BILL';
  static const all = [rentAgreement, electricityBill];

  /// English label; the Text widget translates it.
  static String label(String? type) => switch (type) {
        rentAgreement => 'Rent agreement',
        electricityBill => 'Electricity bill',
        _ => 'Proof',
      };

  /// Owners and tenants add a proof; a family member lives with one of them.
  static bool neededFor(String role) => role == SocietyRole.owner || role == SocietyRole.tenant;
}

/// What the Society Admin can check before approving a request.
class RequestChecks {
  final bool contactVerified;
  final String? flatOwner;
  final bool proofNeeded;
  final String? proofType;
  final bool proofAdded;
  final bool proofRequested;

  const RequestChecks({
    this.contactVerified = false,
    this.flatOwner,
    this.proofNeeded = false,
    this.proofType,
    this.proofAdded = false,
    this.proofRequested = false,
  });

  /// The server refuses an approval by the Society Admin without the proof.
  bool get mayApprove => proofAdded || !proofNeeded;

  factory RequestChecks.fromJson(Map<String, dynamic> json) => RequestChecks(
        contactVerified: json['contactVerified'] as bool? ?? false,
        flatOwner: json['flatOwner'] as String?,
        proofNeeded: json['proofNeeded'] as bool? ?? false,
        proofType: json['proofType'] as String?,
        proofAdded: json['proofAdded'] as bool? ?? false,
        proofRequested: json['proofRequested'] as bool? ?? false,
      );
}

class MemberInfo {
  final String membershipId;
  final int? userId;
  final String fullName;
  final String? mobileLast4;
  final String role;
  final String status;
  final String? unitLabel;

  /// Only for waiting requests, and only the Society Admin gets them.
  final RequestChecks? checks;

  /// Another Society Admin wants to remove this one; a second yes is missing.
  final String? removalAskedBy;

  const MemberInfo({
    required this.membershipId,
    this.userId,
    required this.fullName,
    this.mobileLast4,
    required this.role,
    required this.status,
    this.unitLabel,
    this.checks,
    this.removalAskedBy,
  });

  factory MemberInfo.fromJson(Map<String, dynamic> json) => MemberInfo(
        membershipId: json['membershipId'] as String? ?? '',
        userId: (json['userId'] as num?)?.toInt(),
        fullName: json['fullName'] as String? ?? '',
        mobileLast4: json['mobileLast4'] as String?,
        role: json['role'] as String? ?? '',
        status: json['status'] as String? ?? '',
        unitLabel: json['unitLabel'] as String?,
        removalAskedBy: json['removalAskedBy'] as String?,
        checks: json['checks'] == null ? null : RequestChecks.fromJson(json['checks'] as Map<String, dynamic>),
      );
}

class SocietyInfo {
  final String societyId;
  final String name;
  final String slug;
  final String status;
  final String? city;

  const SocietyInfo({required this.societyId, required this.name, required this.slug, required this.status, this.city});

  factory SocietyInfo.fromJson(Map<String, dynamic> json) => SocietyInfo(
        societyId: json['societyId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        slug: json['slug'] as String? ?? '',
        status: json['status'] as String? ?? '',
        city: json['city'] as String?,
      );
}

/// Preview of the unit generator, same rule as the backend's UnitLabelGenerator:
/// floors give prefix + floor + 2-digit number (floor 0 is G), series give prefix + number.
class UnitLabelPreview {
  static List<String> floors(String prefix, int fromFloor, int toFloor, int perFloor) {
    final labels = <String>[];
    for (var f = fromFloor; f <= toFloor; f++) {
      for (var n = 1; n <= perFloor; n++) {
        labels.add('$prefix${f == 0 ? 'G' : f}${n.toString().padLeft(2, '0')}');
      }
    }
    return labels;
  }

  static List<String> series(String prefix, int start, int end) =>
      [for (var n = start; n <= end; n++) '$prefix$n'];
}

/// The society the app is working in, with its society token. The token is
/// kept in memory; the society id and the last Public/Society choice are kept
/// on the device so the app can open the same mode next time.
class SocietySession {
  SocietySession._();
  static final SocietySession instance = SocietySession._();

  static const _modeKey = 'jannet_mode';
  static const _societyKey = 'jannet_society_id';
  static const _invitationKey = 'jannet_society_invitation';
  static const modePublic = 'PUBLIC';
  static const modeSociety = 'SOCIETY';

  final _storage = const FlutterSecureStorage();

  String? societyId;
  String? societyName;
  List<String> roles = const [];
  String? _token;

  bool hasRole(String role) => roles.contains(role);
  bool get isAdmin => hasRole(SocietyRole.admin);
  bool get isTeam => roles.any(SocietyRole.team.contains);
  bool get isResident => roles.any(SocietyRole.residents.contains);

  Future<String?> get lastMode => _storage.read(key: _modeKey);
  Future<String?> get lastSocietyId => _storage.read(key: _societyKey);

  Future<void> rememberPublic() async {
    clear();
    await _storage.write(key: _modeKey, value: modePublic);
  }

  /// Society chosen before signing in: open my society after sign-in.
  Future<void> rememberSociety() => _storage.write(key: _modeKey, value: modeSociety);

  Future<void> _remember(String id) async {
    await _storage.write(key: _modeKey, value: modeSociety);
    await _storage.write(key: _societyKey, value: id);
  }

  /// Code of the staff invitation the person is signing in or registering for.
  Future<String?> get pendingInvitation => _storage.read(key: _invitationKey);
  Future<void> rememberInvitation(String code) => _storage.write(key: _invitationKey, value: code);
  Future<void> forgetInvitation() => _storage.delete(key: _invitationKey);

  /// On logout: forget the society and the last mode, so the next person
  /// to sign in on this device starts from the picker.
  Future<void> forget() async {
    clear();
    await _storage.delete(key: _modeKey);
    await _storage.delete(key: _societyKey);
    await forgetInvitation();
  }

  void clear() {
    societyId = null;
    societyName = null;
    roles = const [];
    _token = null;
  }
}

/// Calls for JanNet Society. Calls "inside a society" carry the society token
/// and enter the society again once if it has expired.
class SocietyApi {
  SocietyApi._();
  static final SocietyApi instance = SocietyApi._();

  final ApiClient _api = ApiClient.instance;
  final SocietySession _session = SocietySession.instance;

  // ---- before entering a society (normal login token) ----

  Future<List<SocietyMembership>> mine() async {
    final json = await _api.get('/societies/mine') as List<dynamic>;
    return json.map((e) => SocietyMembership.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<List<SocietySearchResult>> search(String query) async {
    final json = await _api.get('/societies/search', query: {'q': query}) as List<dynamic>;
    return json.map((e) => SocietySearchResult.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<List<UnitOption>> joinableUnits(String societyId, String query) async {
    final json = await _api.get('/societies/$societyId/units', query: {'q': query}) as List<dynamic>;
    return json.map((e) => UnitOption.fromJson(e as Map<String, dynamic>)).toList();
  }

  /// [familyOf]: for a family member, 'OWNER' or 'TENANT'.
  Future<SocietyMembership> join(String societyId, String unitId, String role, {String? familyOf}) async {
    final json = await _api.post('/societies/$societyId/join',
        body: {'unitId': unitId, 'role': role, if (familyOf != null) 'familyOf': familyOf});
    return SocietyMembership.fromJson(json as Map<String, dynamic>);
  }

  /// Adds a photo of the proof to my waiting request, or replaces it.
  Future<void> addProof(String membershipId, String proofType, UploadFile photo) async {
    await _api.postMultipart('/societies/memberships/$membershipId/proof',
        fields: {'proofType': proofType}, photo: photo);
  }

  Future<void> cancelRequest(String membershipId) async {
    await _api.post('/societies/memberships/$membershipId/cancel');
  }

  /// Enters a society: gets its token and remembers it as the last choice.
  Future<void> enter(String societyId) async {
    final json = await _api.post('/societies/$societyId/enter') as Map<String, dynamic>;
    _session
      ..societyId = json['societyId'] as String? ?? societyId
      ..societyName = json['societyName'] as String?
      ..roles = (json['roles'] as List?)?.cast<String>() ?? const []
      .._token = json['accessToken'] as String?;
    await _session._remember(societyId);
  }

  // ---- inside the current society (society token) ----

  Future<List<BlockInfo>> blocks() async {
    final json = await _inside((t) => _api.get('/society/blocks', bearer: t)) as List<dynamic>;
    return json.map((e) => BlockInfo.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<void> createBlock(String name, String kind) async {
    await _inside((t) => _api.post('/society/blocks', body: {'name': name, 'kind': kind}, bearer: t));
  }

  Future<void> updateBlock(String blockId, String name, String kind) async {
    await _inside((t) => _api.put('/society/blocks/$blockId', body: {'name': name, 'kind': kind}, bearer: t));
  }

  /// Only an empty block; otherwise the server answers with the reason.
  Future<void> deleteBlock(String blockId) async {
    await _inside((t) => _api.delete('/society/blocks/$blockId', bearer: t));
  }

  /// Adds a unit, or changes the one with [unitId].
  Future<void> saveUnit({
    String? unitId,
    required String label,
    String? blockId,
    required String unitType,
    int? floor,
  }) async {
    final body = {'label': label, 'blockId': blockId, 'unitType': unitType, 'floor': floor};
    await _inside((t) => unitId == null
        ? _api.post('/society/units', body: body, bearer: t)
        : _api.put('/society/units/$unitId', body: body, bearer: t));
  }

  /// Only a unit nobody lives in; otherwise the server answers with the reason.
  Future<void> deleteUnit(String unitId) async {
    await _inside((t) => _api.delete('/society/units/$unitId', bearer: t));
  }

  /// [blockId] value for the units that belong to no block.
  static const noBlock = 'none';

  /// The server sends at most this many units at once.
  static const maxUnits = 1000;

  Future<List<UnitOption>> units({String? blockId, String? query}) async {
    final json = await _inside(
        (t) => _api.get('/society/units', query: {'blockId': blockId, 'q': query}, bearer: t)) as List<dynamic>;
    return json.map((e) => UnitOption.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<BulkUnitsResult> generateFloors({
    String? blockId,
    required String prefix,
    required int fromFloor,
    required int toFloor,
    required int unitsPerFloor,
  }) async {
    final json = await _inside((t) => _api.post('/society/units/generate', bearer: t, body: {
          'mode': 'FLOORS',
          'blockId': blockId,
          'prefix': prefix,
          'fromFloor': fromFloor,
          'toFloor': toFloor,
          'unitsPerFloor': unitsPerFloor,
          'unitType': 'FLAT',
        }));
    return BulkUnitsResult.fromJson(json as Map<String, dynamic>);
  }

  Future<BulkUnitsResult> generateSeries({
    String? blockId,
    required String prefix,
    required int startNumber,
    required int endNumber,
    required String unitType,
  }) async {
    final json = await _inside((t) => _api.post('/society/units/generate', bearer: t, body: {
          'mode': 'SERIES',
          'blockId': blockId,
          'prefix': prefix,
          'startNumber': startNumber,
          'endNumber': endNumber,
          'unitType': unitType,
        }));
    return BulkUnitsResult.fromJson(json as Map<String, dynamic>);
  }

  Future<BulkUnitsResult> importCsv(String csv) async {
    final json = await _inside((t) => _api.post('/society/units/import', body: {'csv': csv}, bearer: t));
    return BulkUnitsResult.fromJson(json as Map<String, dynamic>);
  }

  Future<List<MemberInfo>> members(String status) async {
    final json = await _inside((t) => _api.get('/society/members', query: {'status': status}, bearer: t))
        as List<dynamic>;
    return json.map((e) => MemberInfo.fromJson(e as Map<String, dynamic>)).toList();
  }

  /// Link to the proof of a waiting request; it works for a few minutes.
  Future<String> proofUrl(String membershipId) async {
    final json = await _inside((t) => _api.get('/society/members/$membershipId/proof', bearer: t));
    return ApiConfig.resolve((json as Map<String, dynamic>)['url'] as String);
  }

  Future<void> askForProof(String membershipId) =>
      _inside((t) => _api.post('/society/members/$membershipId/ask-proof', bearer: t));

  Future<void> approve(String membershipId) =>
      _inside((t) => _api.post('/society/members/$membershipId/approve', bearer: t));

  Future<void> reject(String membershipId) =>
      _inside((t) => _api.post('/society/members/$membershipId/reject', bearer: t));

  /// False: it is another Society Admin and a second admin has to agree first.
  Future<bool> remove(String membershipId) async {
    final json = await _inside((t) => _api.post('/society/members/$membershipId/remove', bearer: t));
    return (json as Map<String, dynamic>)['status'] == 'REMOVED';
  }

  /// A Society Admin somebody wants to remove stays.
  Future<void> keepAdmin(String membershipId) =>
      _inside((t) => _api.post('/society/members/$membershipId/keep', bearer: t));

  Future<void> addStaff(String mobileNumber, String role) => _inside(
      (t) => _api.post('/society/members/staff', body: {'mobileNumber': mobileNumber, 'role': role}, bearer: t));

  // ---- Super Admin ----

  Future<List<SocietyInfo>> adminList() async {
    final json = await _api.get('/admin/societies') as List<dynamic>;
    return json.map((e) => SocietyInfo.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<SocietyInfo> adminCreate({
    required String name,
    required String slug,
    String? city,
    String? state,
    String? pincode,
  }) async {
    final json = await _api.post('/admin/societies', body: {
      'name': name,
      'slug': slug,
      if (city != null && city.isNotEmpty) 'city': city,
      if (state != null && state.isNotEmpty) 'state': state,
      if (pincode != null && pincode.isNotEmpty) 'pincode': pincode,
    });
    return SocietyInfo.fromJson(json as Map<String, dynamic>);
  }

  Future<void> adminAddSocietyAdmin(String societyId, int userId) async {
    await _api.post('/admin/societies/$societyId/admins', body: {'userId': userId});
  }

  /// The Society Admins of a society: membership id and name.
  Future<List<(String, String)>> adminSocietyAdmins(String societyId) async =>
      _admins(await _api.get('/admin/societies/$societyId/admins'));

  Future<List<(String, String)>> adminRemoveSocietyAdmin(String societyId, String membershipId) async =>
      _admins(await _api.delete('/admin/societies/$societyId/admins/$membershipId'));

  static List<(String, String)> _admins(dynamic json) => [
        for (final a in json as List<dynamic>) (a['membershipId'] as String? ?? '', a['fullName'] as String? ?? ''),
      ];

  /// For other society features (helpdesk, gate): runs [call] with the
  /// current society token, entering the society again once on 401.
  Future<dynamic> inSociety(Future<dynamic> Function(String token) call) => _inside(call);

  /// Runs a society call with the society token; on 401 enters the society
  /// again once (token expired) and retries.
  Future<dynamic> _inside(Future<dynamic> Function(String token) call) async {
    final id = _session.societyId;
    if (id == null) {
      throw ApiException(status: 403, error: 'NO_SOCIETY', message: 'Enter a society first');
    }
    if (_session._token == null) await enter(id);
    try {
      return await call(_session._token!);
    } on ApiException catch (e) {
      if (e.status != 401) rethrow;
      await enter(id);
      return call(_session._token!);
    }
  }
}

import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../gate/gate_api.dart';
import '../invitation_api.dart';
import '../society_api.dart';

/// What a person may do for the flat. Owners and co-owners may do everything.
class HomeRights {
  final bool admit;
  final bool makeCodes;
  final bool manageHelp;
  final bool pay;
  const HomeRights({this.admit = false, this.makeCodes = false, this.manageHelp = false, this.pay = false});

  factory HomeRights.fromJson(Map<String, dynamic> json) => HomeRights(
        admit: json['admit'] == true,
        makeCodes: json['makeCodes'] == true,
        manageHelp: json['manageHelp'] == true,
        pay: json['pay'] == true,
      );

  Map<String, dynamic> toJson() =>
      {'admit': admit, 'makeCodes': makeCodes, 'manageHelp': manageHelp, 'pay': pay};

  HomeRights copyWith({bool? admit, bool? makeCodes, bool? manageHelp, bool? pay}) => HomeRights(
        admit: admit ?? this.admit,
        makeCodes: makeCodes ?? this.makeCodes,
        manageHelp: manageHelp ?? this.manageHelp,
        pay: pay ?? this.pay,
      );
}

/// Someone living in the flat. [rights] is only known for me and for people I manage.
class HomePerson {
  final String membershipId;
  final String fullName;
  final String? mobileLast4;
  final String role;

  /// For a family member: 'OWNER' or 'TENANT', whose family.
  final String? familyOf;
  final bool me;
  final DateTime? stayUntil;
  final HomeRights? rights;
  final bool mayChange;

  const HomePerson({
    required this.membershipId,
    required this.fullName,
    this.mobileLast4,
    required this.role,
    this.familyOf,
    this.me = false,
    this.stayUntil,
    this.rights,
    this.mayChange = false,
  });

  factory HomePerson.fromJson(Map<String, dynamic> json) => HomePerson(
        membershipId: json['membershipId'] as String? ?? '',
        fullName: json['fullName'] as String? ?? '',
        mobileLast4: json['mobileLast4'] as String?,
        role: json['role'] as String? ?? '',
        familyOf: json['familyOf'] as String?,
        me: json['me'] == true,
        stayUntil: DateTime.tryParse(json['stayUntil'] as String? ?? ''),
        rights: json['rights'] == null ? null : HomeRights.fromJson(json['rights'] as Map<String, dynamic>),
        mayChange: json['mayChange'] == true,
      );
}

class HomeInvitation {
  final String invitationId;
  final String role;
  final String? mobileLast4;
  final DateTime? expiresAt;
  const HomeInvitation({required this.invitationId, required this.role, this.mobileLast4, this.expiresAt});

  factory HomeInvitation.fromJson(Map<String, dynamic> json) => HomeInvitation(
        invitationId: json['invitationId'] as String? ?? '',
        role: json['role'] as String? ?? '',
        mobileLast4: json['mobileLast4'] as String?,
        expiresAt: parseApiTimestamp(json['expiresAt']),
      );
}

/// One of my flats, with its people as far as I may see them.
class Home {
  final String unitId;
  final String unitLabel;
  final String role;
  final String? familyOf;
  final bool hasTenant;

  /// The tenant and their family run the flat; the owner can only look at the activity.
  final bool rentedOut;
  final bool askedAtGate;
  final HomeRights rights;
  final DateTime? stayUntil;
  final bool mayRentOut;
  final List<String> mayInvite;
  final List<HomePerson> people;
  final List<HomeInvitation> invitations;

  const Home({
    required this.unitId,
    required this.unitLabel,
    required this.role,
    this.familyOf,
    this.hasTenant = false,
    this.rentedOut = false,
    this.askedAtGate = true,
    this.rights = const HomeRights(),
    this.stayUntil,
    this.mayRentOut = false,
    this.mayInvite = const [],
    this.people = const [],
    this.invitations = const [],
  });

  bool get tenantSide => role == SocietyRole.tenant || familyOf == 'TENANT';

  /// My household runs the flat: the tenant's while it is rented out, the owners' otherwise.
  bool get atHome => tenantSide == rentedOut;

  /// Owner or co-owner of a rented flat: may look at the activity.
  bool get mayWatch => rentedOut && (role == SocietyRole.owner || role == SocietyRole.coOwner);

  factory Home.fromJson(Map<String, dynamic> json) => Home(
        unitId: json['unitId'] as String? ?? '',
        unitLabel: json['unitLabel'] as String? ?? '',
        role: json['role'] as String? ?? '',
        familyOf: json['familyOf'] as String?,
        hasTenant: json['hasTenant'] == true,
        rentedOut: json['rentedOut'] == true,
        askedAtGate: json['askedAtGate'] == true,
        rights: HomeRights.fromJson(json['rights'] as Map<String, dynamic>? ?? const {}),
        stayUntil: DateTime.tryParse(json['stayUntil'] as String? ?? ''),
        mayRentOut: json['mayRentOut'] == true,
        mayInvite: (json['mayInvite'] as List<dynamic>? ?? const []).cast<String>(),
        people: (json['people'] as List<dynamic>? ?? const [])
            .map((e) => HomePerson.fromJson(e as Map<String, dynamic>))
            .toList(),
        invitations: (json['invitations'] as List<dynamic>? ?? const [])
            .map((e) => HomeInvitation.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

/// My flats where my household decides and I hold this right.
Future<List<Home>> homesWhere(bool Function(HomeRights r) right) async =>
    (await HouseholdApi.instance.mine()).where((h) => h.atHome && right(h.rights)).toList();

/// What happened in a rented flat, for its owner to look at.
class FlatActivity {
  /// Without photo and phone number.
  final List<GateEntry> visitors;
  final List<({String name, String kind, bool inside, DateTime? lastInAt, DateTime? lastOutAt})> helpers;
  final List<({String display, String vehicleType, String? note})> vehicles;
  const FlatActivity({this.visitors = const [], this.helpers = const [], this.vehicles = const []});

  factory FlatActivity.fromJson(Map<String, dynamic> json) {
    List<Map<String, dynamic>> list(String key) =>
        (json[key] as List<dynamic>? ?? const []).cast<Map<String, dynamic>>();
    return FlatActivity(
      visitors: [
        for (final v in list('visitors')) GateEntry.fromJson({...v, 'vehiclePlate': v['vehicle']}),
      ],
      helpers: [
        for (final h in list('helpers'))
          (
            name: h['name'] as String? ?? '',
            kind: h['kind'] as String? ?? '',
            inside: h['inside'] == true,
            lastInAt: parseApiTimestamp(h['lastInAt']),
            lastOutAt: parseApiTimestamp(h['lastOutAt']),
          ),
      ],
      vehicles: [
        for (final v in list('vehicles'))
          (
            display: v['display'] as String? ?? '',
            vehicleType: v['vehicleType'] as String? ?? '',
            note: v['note'] as String?,
          ),
      ],
    );
  }
}

/// "My flat": who lives there and what each person may do.
class HouseholdApi {
  HouseholdApi._();
  static final HouseholdApi instance = HouseholdApi._();

  static const _base = '/society/household';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  static List<Home> _homes(dynamic json) =>
      (json as List<dynamic>).map((e) => Home.fromJson(e as Map<String, dynamic>)).toList();

  static String? _day(DateTime? day) => day?.toIso8601String().substring(0, 10);

  Future<List<Home>> mine() async => _homes(await _society.inSociety((t) => _api.get(_base, bearer: t)));

  Future<List<Home>> setRentedOut(String unitId, bool rentedOut) async => _homes(await _society
      .inSociety((t) => _api.put('$_base/$unitId/rented-out', body: {'rentedOut': rentedOut}, bearer: t)));

  Future<FlatActivity> activity(String unitId, int days) async => FlatActivity.fromJson(
      await _society.inSociety((t) => _api.get('$_base/$unitId/activity?days=$days', bearer: t))
          as Map<String, dynamic>);

  Future<List<Home>> setRights(String membershipId, HomeRights rights) async => _homes(await _society
      .inSociety((t) => _api.put('$_base/members/$membershipId/rights', body: rights.toJson(), bearer: t)));

  Future<List<Home>> setStay(String membershipId, DateTime? until) async => _homes(await _society
      .inSociety((t) => _api.put('$_base/members/$membershipId/stay', body: {'stayUntil': _day(until)}, bearer: t)));

  Future<StaffInvitation> invite(
      {required String unitId, required String role, required String mobileNumber, DateTime? stayUntil}) async {
    final json = await _society.inSociety((t) => _api.post('$_base/invitations', bearer: t, body: {
          'unitId': unitId,
          'role': role,
          'mobileNumber': mobileNumber,
          if (stayUntil != null) 'stayUntil': _day(stayUntil),
        }));
    return StaffInvitation.fromJson(json as Map<String, dynamic>);
  }

  /// Co-owner, tenant or family member leaves the flat.
  Future<void> leave(String membershipId) =>
      _society.inSociety((t) => _api.post('/society/members/$membershipId/leave', bearer: t));

  Future<void> cancelInvitation(String invitationId) =>
      _society.inSociety((t) => _api.post('$_base/invitations/$invitationId/cancel', bearer: t));
}

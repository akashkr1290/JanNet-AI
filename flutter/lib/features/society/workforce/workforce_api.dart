import 'dart:math' as math;

import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../society_api.dart';

/// JanNet Society Section 5: worker duty, the live map, the society boundary
/// and daily help. Everything goes through the society token (inSociety).

List<String> _strings(dynamic v) => (v as List<dynamic>? ?? const []).map((e) => e.toString()).toList();
double? _double(dynamic v) => v is num ? v.toDouble() : null;
int _int(dynamic v) => v is num ? v.toInt() : 0;

/// The society boundary (a circle). Not configured when neither the Society
/// Admin nor the society record has a centre.
class Geofence {
  final bool configured;
  final double? latitude;
  final double? longitude;
  final int radiusM;
  final bool setByAdmin;

  const Geofence({required this.configured, this.latitude, this.longitude, this.radiusM = 300, this.setByAdmin = false});

  factory Geofence.fromJson(Map<String, dynamic>? json) => json == null
      ? const Geofence(configured: false)
      : Geofence(
          configured: json['configured'] == true,
          latitude: _double(json['latitude']),
          longitude: _double(json['longitude']),
          radiusM: json['radiusM'] is num ? (json['radiusM'] as num).toInt() : 300,
          setByAdmin: json['setByAdmin'] == true,
        );

  /// Metres east (x) and north (y) of the centre, for drawing workers inside the boundary.
  math.Point<double>? offsetMeters(double lat, double lng) {
    final cLat = latitude, cLng = longitude;
    if (cLat == null || cLng == null) return null;
    const r = 6371000.0;
    final x = (lng - cLng) * math.pi / 180 * r * math.cos(cLat * math.pi / 180);
    final y = (lat - cLat) * math.pi / 180 * r;
    return math.Point(x, y);
  }
}

class DutyStatus {
  final bool onDuty;
  final DateTime? startedAt;
  final String? startedVia;
  final String? startedByName;
  final int minutesToday;
  final int daysThisMonth;
  final int openJobs;
  final bool locationSharing;
  final Geofence geofence;

  const DutyStatus({
    required this.onDuty,
    this.startedAt,
    this.startedVia,
    this.startedByName,
    this.minutesToday = 0,
    this.daysThisMonth = 0,
    this.openJobs = 0,
    this.locationSharing = false,
    this.geofence = const Geofence(configured: false),
  });

  factory DutyStatus.fromJson(Map<String, dynamic> json) => DutyStatus(
        onDuty: json['onDuty'] == true,
        startedAt: parseApiTimestamp(json['startedAt']),
        startedVia: json['startedVia'] as String?,
        startedByName: json['startedByName'] as String?,
        minutesToday: _int(json['minutesToday']),
        daysThisMonth: _int(json['daysThisMonth']),
        openJobs: _int(json['openJobs']),
        locationSharing: json['locationSharing'] == true,
        geofence: Geofence.fromJson(json['geofence'] as Map<String, dynamic>?),
      );

  /// "6 h 20 min"
  String get todayLabel {
    final h = minutesToday ~/ 60, m = minutesToday % 60;
    return h == 0 ? '$m min' : '$h h $m min';
  }
}

class LocationAck {
  final bool stored;
  final bool inside;
  final String message;
  const LocationAck({required this.stored, required this.inside, this.message = ''});

  factory LocationAck.fromJson(Map<String, dynamic> json) => LocationAck(
      stored: json['stored'] == true, inside: json['inside'] == true, message: json['message'] as String? ?? '');
}

class StaffAtGate {
  final String membershipId;
  final String name;
  final String role;
  final List<String> trades;
  final List<String> tradeNames;
  final bool onDuty;
  final DateTime? since;

  const StaffAtGate({required this.membershipId, required this.name, required this.role, this.trades = const [], this.tradeNames = const [],
      this.onDuty = false, this.since});

  factory StaffAtGate.fromJson(Map<String, dynamic> json) => StaffAtGate(
        membershipId: json['membershipId'] as String,
        name: json['name'] as String? ?? 'Member',
        role: json['role'] as String? ?? 'WORKER',
        trades: _strings(json['trades']),
        tradeNames: _strings(json['tradeNames']),
        onDuty: json['onDuty'] == true,
        since: parseApiTimestamp(json['since']),
      );
}

class WorkerLive {
  final String membershipId;
  final String name;
  final String role;
  final List<String> trades;
  final List<String> tradeNames;
  final int openJobs;
  final bool onDuty;
  final DateTime? dutySince;
  final double? latitude;
  final double? longitude;
  final DateTime? lastSeenAt;
  final bool live;

  const WorkerLive({required this.membershipId, required this.name, required this.role, this.trades = const [], this.tradeNames = const [],
      this.openJobs = 0, this.onDuty = false, this.dutySince, this.latitude, this.longitude, this.lastSeenAt,
      this.live = false});

  factory WorkerLive.fromJson(Map<String, dynamic> json) => WorkerLive(
        membershipId: json['membershipId'] as String,
        name: json['name'] as String? ?? 'Member',
        role: json['role'] as String? ?? 'WORKER',
        trades: _strings(json['trades']),
        tradeNames: _strings(json['tradeNames']),
        openJobs: _int(json['openJobs']),
        onDuty: json['onDuty'] == true,
        dutySince: parseApiTimestamp(json['dutySince']),
        latitude: _double(json['latitude']),
        longitude: _double(json['longitude']),
        lastSeenAt: parseApiTimestamp(json['lastSeenAt']),
        live: json['live'] == true,
      );

  /// "RK" for "Ramesh Kumar".
  String get initials {
    final parts = name.trim().split(RegExp(r'\s+')).where((p) => p.isNotEmpty).toList();
    if (parts.isEmpty) return '?';
    return (parts.first[0] + (parts.length > 1 ? parts.last[0] : '')).toUpperCase();
  }
}

class WorkersLive {
  final Geofence geofence;
  final int onDuty;
  final List<WorkerLive> workers;
  const WorkersLive({required this.geofence, required this.onDuty, required this.workers});

  factory WorkersLive.fromJson(Map<String, dynamic> json) => WorkersLive(
        geofence: Geofence.fromJson(json['geofence'] as Map<String, dynamic>?),
        onDuty: _int(json['onDuty']),
        workers: (json['workers'] as List<dynamic>? ?? const [])
            .map((e) => WorkerLive.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

// ----- daily help -----

class HelperKind {
  static const all = ['MAID', 'COOK', 'DRIVER', 'NANNY', 'CLEANER', 'OTHER'];

  /// English label; the Text widget translates it.
  static String label(String kind) => switch (kind) {
        'MAID' => 'Maid',
        'COOK' => 'Cook',
        'DRIVER' => 'Driver',
        'NANNY' => 'Nanny',
        'CLEANER' => 'Cleaner',
        _ => 'Other',
      };
}

class HelperFlat {
  final String unitId;
  final String unitLabel;
  final bool notify;

  /// Rupees my flat pays for one day; null when not set.
  final int? dayRate;
  const HelperFlat({required this.unitId, required this.unitLabel, this.notify = true, this.dayRate});

  factory HelperFlat.fromJson(Map<String, dynamic> json) => HelperFlat(
      unitId: json['unitId'] as String, unitLabel: json['unitLabel'] as String? ?? '', notify: json['notify'] != false,
      dayRate: json['dayRate'] is num ? (json['dayRate'] as num).toInt() : null);
}

/// Things a daily help may take out of the society on one day.
class GatePass {
  final String passId;
  final String unitLabel;
  final String items;
  final DateTime? validOn;
  const GatePass({required this.passId, required this.unitLabel, required this.items, this.validOn});

  static List<GatePass> list(dynamic json) => (json as List<dynamic>? ?? const []).map((e) {
        final m = e as Map<String, dynamic>;
        return GatePass(
          passId: m['passId'] as String? ?? '',
          unitLabel: m['unitLabel'] as String? ?? '',
          items: m['items'] as String? ?? '',
          validOn: DateTime.tryParse(m['validOn'] as String? ?? ''),
        );
      }).toList();
}

/// For residents: their own flats only.
class DailyHelper {
  final String helperId;
  final String name;
  final String? phone;
  final String kind;
  final String? gateCode;
  final List<HelperFlat> flats;
  final bool inside;
  final DateTime? insideSince;
  final DateTime? lastOutAt;
  final int daysThisMonth;

  /// Average of all residents who rated (null without one), how many, and mine.
  final double? rating;
  final int ratingCount;
  final int? myStars;
  final List<GatePass> passes;

  const DailyHelper({required this.helperId, required this.name, required this.kind, this.phone, this.gateCode,
      this.flats = const [], this.inside = false, this.insideSince, this.lastOutAt, this.daysThisMonth = 0,
      this.rating, this.ratingCount = 0, this.myStars, this.passes = const []});

  factory DailyHelper.fromJson(Map<String, dynamic> json) => DailyHelper(
        helperId: json['helperId'] as String,
        name: json['name'] as String? ?? '',
        phone: json['phone'] as String?,
        kind: json['kind'] as String? ?? 'OTHER',
        gateCode: json['gateCode'] as String?,
        flats: (json['flats'] as List<dynamic>? ?? const [])
            .map((e) => HelperFlat.fromJson(e as Map<String, dynamic>))
            .toList(),
        inside: json['inside'] == true,
        insideSince: parseApiTimestamp(json['insideSince']),
        lastOutAt: parseApiTimestamp(json['lastOutAt']),
        daysThisMonth: _int(json['daysThisMonth']),
        rating: (json['rating'] as num?)?.toDouble(),
        ratingCount: _int(json['ratingCount']),
        myStars: (json['myStars'] as num?)?.toInt(),
        passes: GatePass.list(json['passes']),
      );

  /// "5 2 7 3 1 8"
  String get spacedCode => (gateCode ?? '').split('').join(' ');
}

/// For guards: every flat, inside or not, and why the number is blocked.
class GateHelper {
  final String helperId;
  final String name;
  final String kind;
  final List<String> flats;
  final bool inside;
  final DateTime? insideSince;
  final String? blockedReason;
  final List<GatePass> passes;

  const GateHelper({required this.helperId, required this.name, required this.kind, this.flats = const [],
      this.inside = false, this.insideSince, this.blockedReason, this.passes = const []});

  factory GateHelper.fromJson(Map<String, dynamic> json) => GateHelper(
        helperId: json['helperId'] as String,
        name: json['name'] as String? ?? '',
        kind: json['kind'] as String? ?? 'OTHER',
        flats: _strings(json['flats']),
        inside: json['inside'] == true,
        insideSince: parseApiTimestamp(json['insideSince']),
        blockedReason: json['blockedReason'] as String?,
        passes: GatePass.list(json['passes']),
      );
}

class HelperVisit {
  final DateTime? inAt;
  final String? inByName;
  final DateTime? outAt;
  final String? outByName;
  const HelperVisit({this.inAt, this.inByName, this.outAt, this.outByName});

  factory HelperVisit.fromJson(Map<String, dynamic> json) => HelperVisit(
        inAt: parseApiTimestamp(json['inAt']),
        inByName: json['inByName'] as String?,
        outAt: parseApiTimestamp(json['outAt']),
        outByName: json['outByName'] as String?,
      );
}

class HelperAttendance {
  final String helperId;
  final String name;
  final String kind;
  final String month;
  final int daysPresent;

  /// Indian calendar dates (plain dates, not timestamps).
  final List<DateTime> presentDates;
  final List<HelperVisit> visits;

  const HelperAttendance({required this.helperId, required this.name, required this.kind, required this.month,
      this.daysPresent = 0, this.presentDates = const [], this.visits = const []});

  factory HelperAttendance.fromJson(Map<String, dynamic> json) => HelperAttendance(
        helperId: json['helperId'] as String,
        name: json['name'] as String? ?? '',
        kind: json['kind'] as String? ?? 'OTHER',
        month: json['month'] as String? ?? '',
        daysPresent: _int(json['daysPresent']),
        presentDates: (json['presentDates'] as List<dynamic>? ?? const [])
            .map((e) => DateTime.tryParse(e.toString()))
            .whereType<DateTime>()
            .toList(),
        visits: (json['visits'] as List<dynamic>? ?? const [])
            .map((e) => HelperVisit.fromJson(e as Map<String, dynamic>))
            .toList(),
      );

  bool presentOn(int day) => presentDates.any((d) => d.day == day);
}

class WorkforceApi {
  WorkforceApi._();
  static final WorkforceApi instance = WorkforceApi._();

  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  Map<String, dynamic>? _point(double? lat, double? lng, double? accuracy) => lat == null || lng == null
      ? null
      : {'latitude': lat, 'longitude': lng, if (accuracy != null) 'accuracyM': accuracy};

  Future<Map<String, dynamic>> _getMap(String path, {Map<String, dynamic>? query}) async =>
      await _society.inSociety((t) => _api.get(path, query: query, bearer: t)) as Map<String, dynamic>;

  Future<List<dynamic>> _getList(String path, {Map<String, dynamic>? query}) async =>
      await _society.inSociety((t) => _api.get(path, query: query, bearer: t)) as List<dynamic>;

  // ---- duty ----

  Future<DutyStatus> myDuty() async => DutyStatus.fromJson(await _getMap('/society/duty/me'));

  Future<DutyStatus> startDuty({double? latitude, double? longitude, double? accuracy}) async =>
      DutyStatus.fromJson(await _society.inSociety((t) =>
          _api.post('/society/duty/start', bearer: t, body: _point(latitude, longitude, accuracy) ?? <String, dynamic>{}))
          as Map<String, dynamic>);

  Future<DutyStatus> endDuty() async =>
      DutyStatus.fromJson(await _society.inSociety((t) => _api.post('/society/duty/end', bearer: t)) as Map<String, dynamic>);

  Future<LocationAck> sendLocation(double latitude, double longitude, double? accuracy) async =>
      LocationAck.fromJson(await _society.inSociety((t) =>
          _api.post('/society/duty/location', bearer: t, body: _point(latitude, longitude, accuracy))) as Map<String, dynamic>);

  // ---- guard: staff ----

  Future<List<StaffAtGate>> staff() async =>
      (await _getList('/society/staff')).map((e) => StaffAtGate.fromJson(e as Map<String, dynamic>)).toList();

  Future<StaffAtGate> staffIn(String membershipId) async => StaffAtGate.fromJson(await _society
      .inSociety((t) => _api.post('/society/staff/$membershipId/in', bearer: t)) as Map<String, dynamic>);

  Future<StaffAtGate> staffOut(String membershipId) async => StaffAtGate.fromJson(await _society
      .inSociety((t) => _api.post('/society/staff/$membershipId/out', bearer: t)) as Map<String, dynamic>);

  // ---- live map and boundary ----

  Future<WorkersLive> workersLive() async => WorkersLive.fromJson(await _getMap('/society/workers/live'));

  Future<Geofence> geofence() async => Geofence.fromJson(await _getMap('/society/geofence'));

  Future<Geofence> setGeofence(double latitude, double longitude, int radiusM) async => Geofence.fromJson(await _society
      .inSociety((t) => _api.put('/society/geofence', bearer: t,
          body: {'latitude': latitude, 'longitude': longitude, 'radiusM': radiusM})) as Map<String, dynamic>);

  // ---- daily help (residents) ----

  Future<List<DailyHelper>> myDailyHelp() async =>
      (await _getList('/society/daily-help')).map((e) => DailyHelper.fromJson(e as Map<String, dynamic>)).toList();

  Future<DailyHelper> addDailyHelp({required String unitId, required String name, required String phone,
          required String kind}) async =>
      DailyHelper.fromJson(await _society.inSociety((t) => _api.post('/society/daily-help', bearer: t,
          body: {'unitId': unitId, 'name': name.trim(), 'phone': phone.trim(), 'kind': kind})) as Map<String, dynamic>);

  Future<void> removeDailyHelp(String helperId, String unitId) async =>
      _society.inSociety((t) => _api.delete('/society/daily-help/$helperId/flats/$unitId', bearer: t));

  Future<DailyHelper> setDayRate(String helperId, String unitId, int? rupees) async =>
      DailyHelper.fromJson(await _society.inSociety((t) => _api.put(
          '/society/daily-help/$helperId/flats/$unitId/day-rate', bearer: t, body: {'dayRate': rupees})) as Map<String, dynamic>);

  Future<DailyHelper> setNotify(String helperId, String unitId, bool notify) async => DailyHelper.fromJson(await _society
      .inSociety((t) => _api.put('/society/daily-help/$helperId/flats/$unitId/notify', bearer: t,
          body: {'notify': notify})) as Map<String, dynamic>);

  /// 1 to 5 stars; a new rating replaces mine.
  Future<DailyHelper> rate(String helperId, int stars) async => DailyHelper.fromJson(await _society.inSociety(
      (t) => _api.put('/society/daily-help/$helperId/rating', bearer: t, body: {'stars': stars})) as Map<String, dynamic>);

  Future<DailyHelper> addGatePass(String helperId, String unitId, String items, DateTime day) async =>
      DailyHelper.fromJson(await _society.inSociety((t) => _api.post(
          '/society/daily-help/$helperId/flats/$unitId/passes',
          bearer: t,
          body: {'items': items.trim(), 'validOn': day.toIso8601String().substring(0, 10)})) as Map<String, dynamic>);

  Future<void> cancelGatePass(String passId) async =>
      _society.inSociety((t) => _api.post('/society/daily-help/passes/$passId/cancel', bearer: t));

  Future<HelperAttendance> attendance(String helperId, {String? month}) async => HelperAttendance.fromJson(
      await _getMap('/society/daily-help/$helperId/attendance', query: {if (month != null) 'month': month}));

  // ---- daily help (guards) ----

  Future<List<GateHelper>> findDailyHelp(String query) async => (await _getList('/society/daily-help/gate',
          query: {'q': query.trim()}))
      .map((e) => GateHelper.fromJson(e as Map<String, dynamic>))
      .toList();

  Future<List<GateHelper>> dailyHelpInside() async =>
      (await _getList('/society/daily-help/inside')).map((e) => GateHelper.fromJson(e as Map<String, dynamic>)).toList();

  Future<GateHelper> dailyHelpIn(String helperId) async => GateHelper.fromJson(await _society
      .inSociety((t) => _api.post('/society/daily-help/$helperId/in', bearer: t)) as Map<String, dynamic>);

  Future<GateHelper> dailyHelpOut(String helperId) async => GateHelper.fromJson(await _society
      .inSociety((t) => _api.post('/society/daily-help/$helperId/out', bearer: t)) as Map<String, dynamic>);
}

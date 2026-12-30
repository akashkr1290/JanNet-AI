import '../../../core/api/api_client.dart';
import '../../../core/api/api_config.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../gate/gate_api.dart';
import '../society_api.dart';

int _int(dynamic v) => v is num ? v.toInt() : 0;
List<T> _list<T>(dynamic json, T Function(Map<String, dynamic>) of) =>
    ((json as List<dynamic>?) ?? const []).map((e) => of(e as Map<String, dynamic>)).toList();

/// Who came with a mobile number before.
class KnownVisitor {
  final bool found;
  final String? visitorName;
  final String? company;
  final String? kind;
  final String? unitLabel;
  final int visits;
  final String? blockedReason;

  const KnownVisitor(
      {required this.found, this.visitorName, this.company, this.kind, this.unitLabel, this.visits = 0, this.blockedReason});

  factory KnownVisitor.fromJson(Map<String, dynamic> json) => KnownVisitor(
        found: json['found'] == true,
        visitorName: json['visitorName'] as String?,
        company: json['company'] as String?,
        kind: json['kind'] as String?,
        unitLabel: json['unitLabel'] as String?,
        visits: _int(json['visits']),
        blockedReason: json['blockedReason'] as String?,
      );
}

/// What the search found: register rows and residents' vehicles.
class GateSearch {
  final List<GateEntry> entries;
  final List<ResidentVehicle> vehicles;
  const GateSearch({this.entries = const [], this.vehicles = const []});

  factory GateSearch.fromJson(Map<String, dynamic> json) => GateSearch(
      entries: _list(json['entries'], GateEntry.fromJson), vehicles: _list(json['vehicles'], ResidentVehicle.fromJson));
}

/// The note of a guard at the end of the shift.
class Handover {
  final String handoverId;
  final String? note;
  final int waiting;
  final int inside;
  final int parcels;
  final String createdByName;
  final DateTime? createdAt;
  final String? seenByName;

  const Handover({
    required this.handoverId,
    required this.createdByName,
    this.note,
    this.waiting = 0,
    this.inside = 0,
    this.parcels = 0,
    this.createdAt,
    this.seenByName,
  });

  factory Handover.fromJson(Map<String, dynamic> json) => Handover(
        handoverId: json['handoverId'] as String? ?? '',
        note: json['note'] as String?,
        waiting: _int(json['waiting']),
        inside: _int(json['inside']),
        parcels: _int(json['parcels']),
        createdByName: json['createdByName'] as String? ?? '',
        createdAt: parseApiTimestamp(json['createdAt']),
        seenByName: json['seenByName'] as String?,
      );
}

/// Numbers of today, and the note of the guard before while nobody read it.
class ShiftInfo {
  final int inToday;
  final int outToday;
  final int insideNow;
  final Handover? handover;
  const ShiftInfo({this.inToday = 0, this.outToday = 0, this.insideNow = 0, this.handover});

  factory ShiftInfo.fromJson(Map<String, dynamic> json) => ShiftInfo(
        inToday: _int(json['inToday']),
        outToday: _int(json['outToday']),
        insideNow: _int(json['insideNow']),
        handover: json['handover'] == null ? null : Handover.fromJson(json['handover'] as Map<String, dynamic>),
      );
}

/// Something a guard reported to the Society Admin.
class GuardReport {
  final String reportId;
  final String? place;
  final String words;
  final String? photoUrl;
  final bool done;
  final String createdByName;
  final DateTime? createdAt;
  final String? closedByName;
  final String? closedNote;
  final bool canClose;

  const GuardReport({
    required this.reportId,
    required this.words,
    required this.createdByName,
    this.place,
    this.photoUrl,
    this.done = false,
    this.createdAt,
    this.closedByName,
    this.closedNote,
    this.canClose = false,
  });

  factory GuardReport.fromJson(Map<String, dynamic> json) {
    final photo = json['photoUrl'] as String?;
    return GuardReport(
      reportId: json['reportId'] as String? ?? '',
      place: json['place'] as String?,
      words: json['words'] as String? ?? '',
      photoUrl: photo == null || photo.isEmpty ? null : ApiConfig.resolve(photo),
      done: json['status'] == 'DONE',
      createdByName: json['createdByName'] as String? ?? '',
      createdAt: parseApiTimestamp(json['createdAt']),
      closedByName: json['closedByName'] as String?,
      closedNote: json['closedNote'] as String?,
      canClose: json['canClose'] == true,
    );
  }
}

/// A place a guard passes on a round.
class RoundPlace {
  final String pointId;
  final String name;
  const RoundPlace({required this.pointId, required this.name});

  factory RoundPlace.fromJson(Map<String, dynamic> json) =>
      RoundPlace(pointId: json['pointId'] as String? ?? '', name: json['name'] as String? ?? '');
}

/// A round with its places; [scannedAt] of a place is null until it is passed.
class GuardRound {
  final String? roundId;
  final String? guardName;
  final DateTime? startedAt;
  final DateTime? endedAt;
  final int done;
  final int total;
  final List<({String name, DateTime? scannedAt})> places;

  const GuardRound(
      {this.roundId, this.guardName, this.startedAt, this.endedAt, this.done = 0, this.total = 0, this.places = const []});

  bool get complete => total > 0 && done >= total;

  factory GuardRound.fromJson(Map<String, dynamic> json) => GuardRound(
        roundId: json['roundId'] as String?,
        guardName: json['guardName'] as String?,
        startedAt: parseApiTimestamp(json['startedAt']),
        endedAt: parseApiTimestamp(json['endedAt']),
        done: _int(json['done']),
        total: _int(json['total']),
        places: _list(json['points'],
            (p) => (name: p['name'] as String? ?? '', scannedAt: parseApiTimestamp(p['scannedAt']))),
      );
}

/// Calls for guards and the Society Admin inside the current society.
class GuardApi {
  GuardApi._();
  static final GuardApi instance = GuardApi._();

  static const _base = '/society/guard';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  Future<dynamic> _get(String path, [Map<String, dynamic>? query]) =>
      _society.inSociety((t) => _api.get('$_base$path', query: query, bearer: t));
  Future<dynamic> _post(String path, [Object? body]) =>
      _society.inSociety((t) => _api.post('$_base$path', body: body, bearer: t));

  Future<KnownVisitor> known(String phone) async =>
      KnownVisitor.fromJson(await _get('/known', {'phone': phone}) as Map<String, dynamic>);

  Future<GateSearch> search(String text) async =>
      GateSearch.fromJson(await _get('/search', {'text': text}) as Map<String, dynamic>);

  Future<ShiftInfo> shift() async => ShiftInfo.fromJson(await _get('/shift') as Map<String, dynamic>);

  Future<void> handOver(String note) => _post('/handovers', {'note': note});

  Future<List<Handover>> handovers() async => _list(await _get('/handovers'), Handover.fromJson);

  Future<ShiftInfo> handoverSeen(String id) async =>
      ShiftInfo.fromJson(await _post('/handovers/$id/seen') as Map<String, dynamic>);

  Future<void> report({String? place, required String words, UploadFile? photo}) =>
      _society.inSociety((t) => _api.postMultipartFiles('$_base/reports',
          fields: {'words': words, if (place != null && place.trim().isNotEmpty) 'place': place.trim()},
          filePart: 'photo',
          files: [if (photo != null) photo],
          bearer: t));

  Future<List<GuardReport>> reports() async => _list(await _get('/reports'), GuardReport.fromJson);

  Future<void> closeReport(String id, String note) => _post('/reports/$id/close', {'note': note});

  Future<List<RoundPlace>> places() async => _list(await _get('/round-points'), RoundPlace.fromJson);

  Future<void> addPlace(String name) => _post('/round-points', {'name': name});

  Future<void> removePlace(String id) => _society.inSociety((t) => _api.delete('$_base/round-points/$id', bearer: t));

  /// A page with the QR codes to print (works for 15 minutes).
  Future<String> sheetUrl() async =>
      ApiConfig.resolve((await _post('/round-points/sheet-link') as Map<String, dynamic>)['path'] as String);

  Future<GuardRound> round() async => GuardRound.fromJson(await _get('/rounds/current') as Map<String, dynamic>);

  Future<GuardRound> scan(String code) async =>
      GuardRound.fromJson(await _post('/rounds/scan', {'code': code}) as Map<String, dynamic>);

  Future<GuardRound> endRound() async => GuardRound.fromJson(await _post('/rounds/end') as Map<String, dynamic>);

  Future<List<GuardRound>> rounds() async => _list(await _get('/rounds'), GuardRound.fromJson);
}

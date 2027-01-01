import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../../../core/api/api_config.dart';
import '../community/community_api.dart' show utcWallClock;
import '../society_api.dart';

int _int(Object? v) => (v as num?)?.toInt() ?? 0;
int? _intOrNull(Object? v) => (v as num?)?.toInt();
DateTime? _day(Object? v) => v is String ? DateTime.tryParse(v) : null;
String _iso(DateTime d) =>
    '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

// ----- machines and services -----

class MachineKind {
  static const all = [
    'LIFT', 'GENERATOR', 'PUMP', 'TANK', 'FIRE', 'CCTV', 'GATE', 'GAS', 'SOLAR', 'PEST', 'INSURANCE', 'LICENCE', 'OTHER', //
  ];

  /// Papers that end on a day; nothing to stop or repair.
  static bool isPaper(String kind) => kind == 'INSURANCE' || kind == 'LICENCE';

  static String label(String kind) => switch (kind) {
        'LIFT' => 'Lift',
        'GENERATOR' => 'Generator',
        'PUMP' => 'Water pump',
        'TANK' => 'Water tank',
        'FIRE' => 'Fire safety',
        'CCTV' => 'CCTV cameras',
        'GATE' => 'Gate or barrier',
        'GAS' => 'Gas line',
        'SOLAR' => 'Solar panels',
        'PEST' => 'Pest control',
        'INSURANCE' => 'Insurance',
        'LICENCE' => 'Licence or permit',
        _ => 'Other',
      };
}

class ServiceDone {
  final DateTime? doneOn;
  final String? note;
  final int? cost;
  const ServiceDone({this.doneOn, this.note, this.cost});
}

class Machine {
  static const stopped = 'STOPPED';
  static const late = 'LATE';
  static const soon = 'SOON';
  static const fine = 'FINE';

  final String machineId;
  final String name;
  final String kind;
  final String? blockId;
  final String? blockName;
  final DateTime? nextOn;
  final int? everyMonths;
  final String? company;
  final String? phone;
  final DateTime? contractEndsOn;
  final int? contractCost;
  final String? note;

  /// STOPPED, LATE, SOON, FINE or NONE (no day entered).
  final String state;
  final String? stoppedWhy;
  final List<ServiceDone> services;

  const Machine({
    this.machineId = '',
    required this.name,
    required this.kind,
    this.blockId,
    this.blockName,
    this.nextOn,
    this.everyMonths,
    this.company,
    this.phone,
    this.contractEndsOn,
    this.contractCost,
    this.note,
    this.state = 'NONE',
    this.stoppedWhy,
    this.services = const [],
  });

  bool get isStopped => state == stopped;

  factory Machine.fromJson(Map<String, dynamic> json) => Machine(
        machineId: json['machineId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        kind: json['kind'] as String? ?? 'OTHER',
        blockId: json['blockId'] as String?,
        blockName: json['blockName'] as String?,
        nextOn: _day(json['nextOn']),
        everyMonths: _intOrNull(json['everyMonths']),
        company: json['company'] as String?,
        phone: json['phone'] as String?,
        contractEndsOn: _day(json['contractEndsOn']),
        contractCost: _intOrNull(json['contractCost']),
        note: json['note'] as String?,
        state: json['state'] as String? ?? 'NONE',
        stoppedWhy: json['stoppedWhy'] as String?,
        services: [
          for (final s in json['services'] as List? ?? const [])
            ServiceDone(
                doneOn: _day((s as Map)['doneOn']), note: s['note'] as String?, cost: _intOrNull(s['cost'])),
        ],
      );

  Map<String, dynamic> toJson() => {
        'name': name,
        'kind': kind,
        'blockId': blockId,
        'nextOn': nextOn == null ? null : _iso(nextOn!),
        'everyMonths': everyMonths,
        'company': company,
        'phone': phone,
        'contractEndsOn': contractEndsOn == null ? null : _iso(contractEndsOn!),
        'contractCost': contractCost,
        'note': note,
      };
}

class Machines {
  final bool canChange;
  final List<Machine> all;
  const Machines({this.canChange = false, this.all = const []});

  factory Machines.fromJson(Map<String, dynamic> json) => Machines(
        canChange: json['canChange'] == true,
        all: [for (final m in json['machines'] as List? ?? const []) Machine.fromJson(m as Map<String, dynamic>)],
      );
}

// ----- documents -----

class SocietyDocument {
  final String documentId;
  final String title;
  final bool forCommittee;
  final bool pdf;
  final DateTime? addedAt;
  final int readBy;
  const SocietyDocument({
    required this.documentId,
    required this.title,
    this.forCommittee = false,
    this.pdf = true,
    this.addedAt,
    this.readBy = 0,
  });

  factory SocietyDocument.fromJson(Map<String, dynamic> json) => SocietyDocument(
        documentId: json['documentId'] as String? ?? '',
        title: json['title'] as String? ?? '',
        forCommittee: json['forCommittee'] == true,
        pdf: json['pdf'] == true,
        addedAt: parseApiTimestamp(json['addedAt']),
        readBy: _int(json['readBy']),
      );
}

// ----- meetings -----

class VoteChoice {
  static const yes = 'YES';
  static const no = 'NO';
  static const abstain = 'ABSTAIN';
  static const all = [yes, no, abstain];

  static String label(String choice) => switch (choice) {
        yes => 'Yes',
        no => 'No',
        _ => 'No opinion',
      };
}

class MeetingItem {
  final int itemId;
  final String text;

  /// How many flats voted.
  final int votes;

  /// Known only after the voting.
  final int? yes;
  final int? no;
  final int? abstain;

  /// Flat id to YES, NO or ABSTAIN, for my flats.
  final Map<String, String> mine;
  const MeetingItem(
      {required this.itemId, required this.text, this.votes = 0, this.yes, this.no, this.abstain, this.mine = const {}});

  factory MeetingItem.fromJson(Map<String, dynamic> json) => MeetingItem(
        itemId: _int(json['itemId']),
        text: json['text'] as String? ?? '',
        votes: _int(json['votes']),
        yes: _intOrNull(json['yes']),
        no: _intOrNull(json['no']),
        abstain: _intOrNull(json['abstain']),
        mine: {for (final e in (json['mine'] as Map? ?? const {}).entries) '${e.key}': '${e.value}'},
      );
}

class MeetingFlat {
  final String unitId;
  final String unitLabel;
  final bool mayVote;
  final bool coming;
  const MeetingFlat({required this.unitId, required this.unitLabel, this.mayVote = false, this.coming = false});
}

class Meeting {
  final String meetingId;
  final String title;
  final DateTime? meetsAt;
  final String place;
  final String? details;
  final List<MeetingItem> items;

  /// NONE, OPEN or OVER.
  final String voting;
  final DateTime? votingUntil;
  final String? minutes;
  final bool cancelled;
  final int flatsComing;
  final int flats;
  final List<MeetingFlat> mine;
  final bool canChange;
  const Meeting({
    required this.meetingId,
    required this.title,
    this.meetsAt,
    this.place = '',
    this.details,
    this.items = const [],
    this.voting = 'NONE',
    this.votingUntil,
    this.minutes,
    this.cancelled = false,
    this.flatsComing = 0,
    this.flats = 0,
    this.mine = const [],
    this.canChange = false,
  });

  bool get votingOpen => voting == 'OPEN';
  bool get votingOver => voting == 'OVER';
  bool get started => meetsAt != null && !DateTime.now().isBefore(meetsAt!);

  factory Meeting.fromJson(Map<String, dynamic> json) => Meeting(
        meetingId: json['meetingId'] as String? ?? '',
        title: json['title'] as String? ?? '',
        meetsAt: parseApiTimestamp(json['meetsAt'])?.toLocal(),
        place: json['place'] as String? ?? '',
        details: json['details'] as String?,
        items: [for (final i in json['items'] as List? ?? const []) MeetingItem.fromJson(i as Map<String, dynamic>)],
        voting: json['voting'] as String? ?? 'NONE',
        votingUntil: parseApiTimestamp(json['votingUntil'])?.toLocal(),
        minutes: json['minutes'] as String?,
        cancelled: json['cancelled'] == true,
        flatsComing: _int(json['flatsComing']),
        flats: _int(json['flats']),
        mine: [
          for (final f in json['mine'] as List? ?? const [])
            MeetingFlat(
                unitId: (f as Map)['unitId'] as String? ?? '',
                unitLabel: f['unitLabel'] as String? ?? '',
                mayVote: f['mayVote'] == true,
                coming: f['coming'] == true),
        ],
        canChange: json['canChange'] == true,
      );
}

// ----- month report -----

class MonthReport {
  final String period;
  final int moneyIn;
  final int moneyOut;
  final int left;
  final int leftBefore;
  final int billsPaid;
  final int billsSent;
  final int repairsFixed;
  final int repairsOpen;
  final int? averageHours;
  final List<(String, int)> repairKinds;
  final int visitors;
  final int deliveries;
  final int rounds;
  final int roundsComplete;

  /// May download tables with flats, or also the attendance.
  final bool money;
  final bool admin;
  const MonthReport({
    required this.period,
    this.moneyIn = 0,
    this.moneyOut = 0,
    this.left = 0,
    this.leftBefore = 0,
    this.billsPaid = 0,
    this.billsSent = 0,
    this.repairsFixed = 0,
    this.repairsOpen = 0,
    this.averageHours,
    this.repairKinds = const [],
    this.visitors = 0,
    this.deliveries = 0,
    this.rounds = 0,
    this.roundsComplete = 0,
    this.money = false,
    this.admin = false,
  });

  factory MonthReport.fromJson(Map<String, dynamic> json) => MonthReport(
        period: json['period'] as String,
        moneyIn: _int(json['moneyIn']),
        moneyOut: _int(json['moneyOut']),
        left: _int(json['left']),
        leftBefore: _int(json['leftBefore']),
        billsPaid: _int(json['billsPaid']),
        billsSent: _int(json['billsSent']),
        repairsFixed: _int(json['repairsFixed']),
        repairsOpen: _int(json['repairsOpen']),
        averageHours: _intOrNull(json['averageHours']),
        repairKinds: [
          for (final k in json['repairKinds'] as List? ?? const [])
            ((k as Map)['name'] as String? ?? '', _int(k['count'])),
        ],
        visitors: _int(json['visitors']),
        deliveries: _int(json['deliveries']),
        rounds: _int(json['rounds']),
        roundsComplete: _int(json['roundsComplete']),
        money: json['money'] == true,
        admin: json['admin'] == true,
      );
}

/// Machines, documents, meetings and reports (`/society/...`).
class OfficeApi {
  OfficeApi._();
  static final OfficeApi instance = OfficeApi._();

  static const _base = '/society';
  final ApiClient _api = ApiClient.instance;

  Future<dynamic> _get(String path, [Map<String, String>? query]) =>
      SocietyApi.instance.inSociety((t) => _api.get('$_base$path', query: query, bearer: t));
  Future<dynamic> _post(String path, [Map<String, dynamic>? body]) =>
      SocietyApi.instance.inSociety((t) => _api.post('$_base$path', body: body ?? const {}, bearer: t));
  Future<dynamic> _put(String path, Map<String, dynamic> body) =>
      SocietyApi.instance.inSociety((t) => _api.put('$_base$path', body: body, bearer: t));
  Future<dynamic> _delete(String path) =>
      SocietyApi.instance.inSociety((t) => _api.delete('$_base$path', bearer: t));
  Uri _link(dynamic json) => Uri.parse(ApiConfig.resolve((json as Map<String, dynamic>)['url'] as String));

  Future<Machines> machines() async => Machines.fromJson(await _get('/machines') as Map<String, dynamic>);

  Future<void> saveMachine(Machine m) =>
      m.machineId.isEmpty ? _post('/machines', m.toJson()) : _put('/machines/${m.machineId}', m.toJson());

  Future<void> removeMachine(String id) => _delete('/machines/$id');

  Future<void> serviceDone(String id, DateTime doneOn,
          {String? note, int? cost, DateTime? nextOn, bool addExpense = false}) =>
      _post('/machines/$id/service', {
        'doneOn': _iso(doneOn),
        'note': note,
        'cost': cost,
        'nextOn': nextOn == null ? null : _iso(nextOn),
        'addExpense': addExpense,
      });

  Future<void> stopMachine(String id, bool stopped, [String? reason]) =>
      _post('/machines/$id/stop', {'stopped': stopped, 'reason': reason});

  Future<List<SocietyDocument>> documents() async => [
        for (final d in await _get('/documents') as List) SocietyDocument.fromJson(d as Map<String, dynamic>),
      ];

  Future<void> addDocument(String title, UploadFile file, {required bool forCommittee, required bool tell}) =>
      SocietyApi.instance.inSociety((t) => _api.postMultipartFiles('$_base/documents',
          fields: {'title': title, 'forCommittee': '$forCommittee', 'tell': '$tell'},
          filePart: 'file',
          files: [file],
          bearer: t));

  Future<Uri> openDocument(String id) async => _link(await _post('/documents/$id/open'));

  Future<void> removeDocument(String id) => _delete('/documents/$id');

  Future<List<Meeting>> meetings() async => [
        for (final m in await _get('/meetings') as List) Meeting.fromJson(m as Map<String, dynamic>),
      ];

  /// [id] null: a new one.
  Future<void> saveMeeting(
      String? id, String title, DateTime meetsAt, String place, String details, List<String> items) {
    final body = {
      'title': title,
      'meetsAt': utcWallClock(meetsAt),
      'place': place,
      'details': details,
      'items': items,
    };
    return id == null ? _post('/meetings', body) : _put('/meetings/$id', body);
  }

  Future<void> cancelMeeting(String id) => _post('/meetings/$id/cancel');

  Future<void> openVoting(String id, DateTime until) => _post('/meetings/$id/voting', {'until': utcWallClock(until)});

  Future<void> vote(String id, int itemId, String unitId, String choice) =>
      _post('/meetings/$id/items/$itemId/vote', {'unitId': unitId, 'choice': choice});

  Future<void> comingTo(String id, String unitId, bool coming) =>
      _post('/meetings/$id/coming', {'unitId': unitId, 'coming': coming});

  Future<void> saveMinutes(String id, String minutes) => _put('/meetings/$id/minutes', {'minutes': minutes});

  Future<MonthReport> report(String period) async =>
      MonthReport.fromJson(await _get('/reports', {'period': period}) as Map<String, dynamic>);

  /// [kind]: REPORT, BILLS, PAYMENTS, EXPENSES or ATTENDANCE.
  Future<Uri> download(String kind, String period) async =>
      _link(await _post('/reports/download?kind=$kind&period=$period'));
}

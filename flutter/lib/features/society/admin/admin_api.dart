import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../society_api.dart';

int _int(dynamic v) => v is num ? v.toInt() : 0;
DateTime? _date(dynamic v) => DateTime.tryParse(v as String? ?? '');

/// The newest month whose bills were sent.
class BillsNow {
  final String period;
  final int sent;
  final int paid;
  final int received;
  final int stillDue;
  final int stillDueCount;
  const BillsNow(
      {required this.period, this.sent = 0, this.paid = 0, this.received = 0, this.stillDue = 0, this.stillDueCount = 0});

  factory BillsNow.fromJson(Map<String, dynamic> json) => BillsNow(
        period: json['period'] as String? ?? '',
        sent: _int(json['sent']),
        paid: _int(json['paid']),
        received: _int(json['received']),
        stillDue: _int(json['stillDue']),
        stillDueCount: _int(json['stillDueCount']),
      );
}

/// What waits for the Society Admin and who is in the society.
class AdminToday {
  final int flats;
  final int openSos;
  final int joinRequests;
  final int joinRequestsWithProof;
  final int paymentsToCheck;
  final int lateRepairs;
  final int repairsWithoutCategory;
  final int bookingsToApprove;
  final int movesToDecide;
  final int gateReports;
  final int postsToReview;
  final int adminRemovals;
  final BillsNow? bills;
  final int visitorsInside;
  final int dailyHelpInside;
  final int guardsOnDuty;
  final int workersOnDuty;
  final int expensesToApprove;
  final int machinesLate;
  const AdminToday({
    this.flats = 0,
    this.openSos = 0,
    this.joinRequests = 0,
    this.joinRequestsWithProof = 0,
    this.paymentsToCheck = 0,
    this.lateRepairs = 0,
    this.repairsWithoutCategory = 0,
    this.bookingsToApprove = 0,
    this.movesToDecide = 0,
    this.gateReports = 0,
    this.postsToReview = 0,
    this.adminRemovals = 0,
    this.bills,
    this.visitorsInside = 0,
    this.dailyHelpInside = 0,
    this.guardsOnDuty = 0,
    this.workersOnDuty = 0,
    this.expensesToApprove = 0,
    this.machinesLate = 0,
  });

  factory AdminToday.fromJson(Map<String, dynamic> json) => AdminToday(
        flats: _int(json['flats']),
        openSos: _int(json['openSos']),
        joinRequests: _int(json['joinRequests']),
        joinRequestsWithProof: _int(json['joinRequestsWithProof']),
        paymentsToCheck: _int(json['paymentsToCheck']),
        lateRepairs: _int(json['lateRepairs']),
        repairsWithoutCategory: _int(json['repairsWithoutCategory']),
        bookingsToApprove: _int(json['bookingsToApprove']),
        movesToDecide: _int(json['movesToDecide']),
        gateReports: _int(json['gateReports']),
        postsToReview: _int(json['postsToReview']),
        adminRemovals: _int(json['adminRemovals']),
        bills: json['bills'] == null ? null : BillsNow.fromJson(json['bills'] as Map<String, dynamic>),
        visitorsInside: _int(json['visitorsInside']),
        dailyHelpInside: _int(json['dailyHelpInside']),
        guardsOnDuty: _int(json['guardsOnDuty']),
        workersOnDuty: _int(json['workersOnDuty']),
        expensesToApprove: _int(json['expensesToApprove']),
        machinesLate: _int(json['machinesLate']),
      );
}

class FlatPerson {
  final String name;
  final String role;
  final DateTime? stayUntil;

  /// Only on the page of one flat.
  final String? phone;
  const FlatPerson({required this.name, required this.role, this.stayUntil, this.phone});

  factory FlatPerson.fromJson(Map<String, dynamic> json) => FlatPerson(
        name: json['name'] as String? ?? '',
        role: json['role'] as String? ?? '',
        stayUntil: _date(json['stayUntil']),
        phone: json['phone'] as String?,
      );
}

/// One flat with its people, vehicles and unpaid bills.
class FlatInfo {
  final String unitId;
  final String label;
  final String? blockName;
  final bool rentedOut;
  final DateTime? rentedUntil;
  final List<FlatPerson> people;
  final List<String> vehicles;
  final int due;
  final int lateBills;
  const FlatInfo({
    required this.unitId,
    required this.label,
    this.blockName,
    this.rentedOut = false,
    this.rentedUntil,
    this.people = const [],
    this.vehicles = const [],
    this.due = 0,
    this.lateBills = 0,
  });

  bool get empty => people.isEmpty;

  /// Flat number, block, a name or a vehicle number (with or without spaces).
  bool matches(String words) {
    final w = words.trim().toLowerCase();
    if (w.isEmpty) return true;
    final plate = w.replaceAll(RegExp('[^a-z0-9]'), '');
    return label.toLowerCase().contains(w) ||
        (blockName ?? '').toLowerCase().contains(w) ||
        people.any((p) => p.name.toLowerCase().contains(w)) ||
        (plate.length >= 3 && vehicles.any((v) => v.toLowerCase().contains(plate)));
  }

  factory FlatInfo.fromJson(Map<String, dynamic> json) => FlatInfo(
        unitId: json['unitId'] as String? ?? '',
        label: json['label'] as String? ?? '',
        blockName: json['blockName'] as String?,
        rentedOut: json['rentedOut'] == true,
        rentedUntil: _date(json['rentedUntil']),
        people: [for (final p in json['people'] as List? ?? const []) FlatPerson.fromJson(p as Map<String, dynamic>)],
        vehicles: (json['vehicles'] as List?)?.cast<String>() ?? const [],
        due: _int(json['due']),
        lateBills: _int(json['lateBills']),
      );
}

class FlatRepair {
  final String complaintId;
  final String text;
  final DateTime? createdAt;
  const FlatRepair({required this.complaintId, required this.text, this.createdAt});

  factory FlatRepair.fromJson(Map<String, dynamic> json) => FlatRepair(
        complaintId: json['complaintId'] as String? ?? '',
        text: json['text'] as String? ?? '',
        createdAt: parseApiTimestamp(json['createdAt']),
      );
}

class FlatPage {
  final FlatInfo flat;
  final List<FlatRepair> repairs;
  final int waitingRequests;
  const FlatPage({required this.flat, this.repairs = const [], this.waitingRequests = 0});

  factory FlatPage.fromJson(Map<String, dynamic> json) => FlatPage(
        flat: FlatInfo.fromJson(json['flat'] as Map<String, dynamic>),
        repairs: [for (final r in json['repairs'] as List? ?? const []) FlatRepair.fromJson(r as Map<String, dynamic>)],
        waitingRequests: _int(json['waitingRequests']),
      );
}

/// The Society Admin's home and the list of people and flats.
class AdminApi {
  AdminApi._();
  static final AdminApi instance = AdminApi._();

  Future<dynamic> _get(String path) =>
      SocietyApi.instance.inSociety((t) => ApiClient.instance.get('/society/admin$path', bearer: t));

  Future<AdminToday> today() async => AdminToday.fromJson(await _get('/today') as Map<String, dynamic>);

  Future<List<FlatInfo>> flats() async =>
      [for (final f in await _get('/flats') as List) FlatInfo.fromJson(f as Map<String, dynamic>)];

  Future<FlatPage> flat(String unitId) async =>
      FlatPage.fromJson(await _get('/flats/$unitId') as Map<String, dynamic>);
}

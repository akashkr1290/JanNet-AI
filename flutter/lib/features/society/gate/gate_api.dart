import '../../../core/api/api_client.dart';
import '../../../core/api/api_config.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../society_api.dart';

/// JanNet Society gate: register statuses as sent by the backend (GateStatus).
class GateStatus {
  static const waiting = 'WAITING';
  static const inside = 'INSIDE';
  static const left = 'LEFT';
  static const denied = 'DENIED';
  static const noAnswer = 'NO_ANSWER';
  static const parcelAtGate = 'PARCEL_AT_GATE';
  static const parcelCollected = 'PARCEL_COLLECTED';

  /// English label; the Text widget translates it.
  static String label(String status) => switch (status) {
        waiting => 'Waiting',
        inside => 'Inside',
        left => 'Left',
        denied => 'Not let in',
        noAnswer => 'No answer',
        parcelAtGate => 'Parcel at gate',
        parcelCollected => 'Parcel collected',
        _ => status,
      };
}

/// Visitor types (GUEST, DELIVERY, CAB, SERVICE) and RESIDENT for residents' own vehicles.
class GateKind {
  static const guest = 'GUEST';
  static const delivery = 'DELIVERY';
  static const cab = 'CAB';
  static const service = 'SERVICE';
  static const resident = 'RESIDENT';

  static const visitorKinds = [guest, delivery, cab, service];

  static String label(String kind) => switch (kind) {
        guest => 'Guest',
        delivery => 'Delivery',
        cab => 'Cab',
        service => 'Service',
        resident => 'Resident vehicle',
        _ => kind,
      };
}

/// "UP32AB1234" -> "UP 32 AB 1234" (same rule as the backend's GateRules.displayPlate).
String displayPlate(String? plate) {
  if (plate == null || plate.isEmpty) return '';
  final standard = RegExp(r'^([A-Z]{2})([0-9]{1,2})([A-Z]{0,3})([0-9]{1,4})$').firstMatch(plate);
  if (standard != null) {
    return [for (var i = 1; i <= 4; i++) standard.group(i)!].where((p) => p.isNotEmpty).join(' ');
  }
  final bharat = RegExp(r'^([0-9]{2})(BH)([0-9]{4})([A-Z]{1,2})$').firstMatch(plate);
  if (bharat != null) return [for (var i = 1; i <= 4; i++) bharat.group(i)!].join(' ');
  return plate;
}

/// Capitals and digits only: "up 32-ab 1234" -> "UP32AB1234".
String cleanPlate(String text) => text.toUpperCase().replaceAll(RegExp(r'[^A-Z0-9]'), '');

/// Buttons the viewer may use for one register row (the server checks again).
class GateActions {
  final bool canApprove;
  final bool canDeny;
  final bool canLeaveAtGate;
  final bool canLetIn;
  final bool canTurnAway;
  final bool canKeepParcel;
  final bool canCallFlat;
  final bool canMarkExit;
  final bool canMarkCollected;

  const GateActions({
    this.canApprove = false,
    this.canDeny = false,
    this.canLeaveAtGate = false,
    this.canLetIn = false,
    this.canTurnAway = false,
    this.canKeepParcel = false,
    this.canCallFlat = false,
    this.canMarkExit = false,
    this.canMarkCollected = false,
  });

  factory GateActions.fromJson(Map<String, dynamic>? json) => json == null
      ? const GateActions()
      : GateActions(
          canApprove: json['canApprove'] == true,
          canDeny: json['canDeny'] == true,
          canLeaveAtGate: json['canLeaveAtGate'] == true,
          canLetIn: json['canLetIn'] == true,
          canTurnAway: json['canTurnAway'] == true,
          canKeepParcel: json['canKeepParcel'] == true,
          canCallFlat: json['canCallFlat'] == true,
          canMarkExit: json['canMarkExit'] == true,
          canMarkCollected: json['canMarkCollected'] == true,
        );
}

/// One row of the gate register.
class GateEntry {
  final String entryId;
  final String number;
  final String kind;
  final String visitorName;
  final String? visitorPhone;
  final int guestCount;
  final String? vehiclePlate;
  final String? vehicleType;
  final String? company;
  final String? unitId;
  final String? unitLabel;
  final String status;
  final String? approvedVia;
  final String? decidedByName;
  final String? guardName;
  final String? guardNote;
  final String? photoUrl;
  final DateTime? createdAt;
  final DateTime? enteredAt;
  final DateTime? exitedAt;
  final int waitingSeconds;
  final bool noResidentInApp;
  final GateActions actions;

  const GateEntry({
    required this.entryId,
    required this.number,
    required this.kind,
    required this.visitorName,
    required this.status,
    this.visitorPhone,
    this.guestCount = 1,
    this.vehiclePlate,
    this.vehicleType,
    this.company,
    this.unitId,
    this.unitLabel,
    this.approvedVia,
    this.decidedByName,
    this.guardName,
    this.guardNote,
    this.photoUrl,
    this.createdAt,
    this.enteredAt,
    this.exitedAt,
    this.waitingSeconds = 0,
    this.noResidentInApp = false,
    this.actions = const GateActions(),
  });

  bool get isWaiting => status == GateStatus.waiting;

  /// Longer inside than usual: a delivery or cab over an hour, a service person
  /// over 4 hours, a guest over 12. Residents' own vehicles never.
  bool tooLong(DateTime now) {
    final hours = switch (kind) { GateKind.delivery || GateKind.cab => 1, GateKind.service => 4, GateKind.guest => 12, _ => 0 };
    final since = enteredAt;
    return status == GateStatus.inside && hours > 0 && since != null && now.difference(since).inMinutes > hours * 60;
  }

  /// "Ravi + 1" for a group, "Ravi" alone.
  String get displayName => guestCount > 1 ? '$visitorName + ${guestCount - 1}' : visitorName;

  factory GateEntry.fromJson(Map<String, dynamic> json) => GateEntry(
        entryId: json['entryId'] as String? ?? '',
        number: json['number'] as String? ?? '',
        kind: json['kind'] as String? ?? GateKind.guest,
        visitorName: json['visitorName'] as String? ?? '',
        visitorPhone: json['visitorPhone'] as String?,
        guestCount: (json['guestCount'] as num?)?.toInt() ?? 1,
        vehiclePlate: json['vehiclePlate'] as String?,
        vehicleType: json['vehicleType'] as String?,
        company: json['company'] as String?,
        unitId: json['unitId'] as String?,
        unitLabel: json['unitLabel'] as String?,
        status: json['status'] as String? ?? '',
        approvedVia: json['approvedVia'] as String?,
        decidedByName: json['decidedByName'] as String?,
        guardName: json['guardName'] as String?,
        guardNote: json['guardNote'] as String?,
        photoUrl: _url(json['photoUrl'] as String?),
        createdAt: parseApiTimestamp(json['createdAt']),
        enteredAt: parseApiTimestamp(json['enteredAt']),
        exitedAt: parseApiTimestamp(json['exitedAt']),
        waitingSeconds: (json['waitingSeconds'] as num?)?.toInt() ?? 0,
        noResidentInApp: json['noResidentInApp'] == true,
        actions: GateActions.fromJson(json['actions'] as Map<String, dynamic>?),
      );
}

/// A relative link from the backend (local storage) made absolute; S3 links stay as they are.
String? _url(String? url) => url == null || url.isEmpty ? null : ApiConfig.resolve(url);

/// The guard's screen.
class GateDesk {
  final List<GateEntry> waiting;
  final List<GateEntry> inside;
  final List<GateEntry> parcels;
  final List<GateEntry> today;

  const GateDesk({this.waiting = const [], this.inside = const [], this.parcels = const [], this.today = const []});

  static List<GateEntry> _list(dynamic json) =>
      ((json as List<dynamic>?) ?? const []).map((e) => GateEntry.fromJson(e as Map<String, dynamic>)).toList();

  factory GateDesk.fromJson(Map<String, dynamic> json) => GateDesk(
        waiting: _list(json['waiting']),
        inside: _list(json['inside']),
        parcels: _list(json['parcels']),
        today: _list(json['today']),
      );
}

/// A resident of the flat the guard may phone.
class FlatContact {
  final String name;
  final String role;
  final String? mobileNumber;

  const FlatContact({required this.name, required this.role, this.mobileNumber});

  factory FlatContact.fromJson(Map<String, dynamic> json) => FlatContact(
        name: json['name'] as String? ?? '',
        role: json['role'] as String? ?? '',
        mobileNumber: json['mobileNumber'] as String?,
      );
}

/// A one-time visitor code.
class VisitorPass {
  final String passId;
  final String code;
  final String? unitId;
  final String? unitLabel;
  final String guestName;
  final String kind;
  final int guestCount;
  final String? vehiclePlate;
  final DateTime? validFrom;
  final DateTime? validUntil;
  final String status;
  final DateTime? usedAt;
  final String? createdByName;
  final String? shareText;

  /// Works every time until [validUntil], not once.
  final bool regular;

  /// A page with the code as a QR code, for the guest.
  final String? link;

  const VisitorPass({
    required this.passId,
    required this.code,
    required this.guestName,
    required this.status,
    this.kind = GateKind.guest,
    this.guestCount = 1,
    this.unitId,
    this.unitLabel,
    this.vehiclePlate,
    this.validFrom,
    this.validUntil,
    this.usedAt,
    this.createdByName,
    this.shareText,
    this.regular = false,
    this.link,
  });

  bool get isActive => status == 'ACTIVE';

  /// The message for the guest: the code, and the page with the QR code.
  String get message => [shareText ?? code, if (link != null) link!].join('\n');

  /// "482913" -> "482 913".
  String get spacedCode => code.length == 6 ? '${code.substring(0, 3)} ${code.substring(3)}' : code;

  static String statusLabel(String status) => switch (status) {
        'ACTIVE' => 'Waiting',
        'USED' => 'Used',
        'CANCELLED' => 'Cancelled',
        'EXPIRED' => 'Expired',
        _ => status,
      };

  factory VisitorPass.fromJson(Map<String, dynamic> json) => VisitorPass(
        passId: json['passId'] as String? ?? '',
        code: json['code'] as String? ?? '',
        unitId: json['unitId'] as String?,
        unitLabel: json['unitLabel'] as String?,
        guestName: json['guestName'] as String? ?? '',
        kind: json['kind'] as String? ?? GateKind.guest,
        guestCount: (json['guestCount'] as num?)?.toInt() ?? 1,
        vehiclePlate: json['vehiclePlate'] as String?,
        validFrom: parseApiTimestamp(json['validFrom']),
        validUntil: parseApiTimestamp(json['validUntil']),
        status: json['status'] as String? ?? '',
        usedAt: parseApiTimestamp(json['usedAt']),
        createdByName: json['createdByName'] as String?,
        shareText: json['shareText'] as String?,
        regular: json['regular'] == true,
        link: _url(json['linkPath'] as String?),
      );
}

/// A resident's own vehicle.
class ResidentVehicle {
  final String vehicleId;
  final String? unitId;
  final String? unitLabel;
  final String plate;
  final String display;
  final String vehicleType;
  final String? note;

  const ResidentVehicle({
    required this.vehicleId,
    required this.plate,
    required this.display,
    required this.vehicleType,
    this.unitId,
    this.unitLabel,
    this.note,
  });

  static String typeLabel(String type) => switch (type) {
        'CAR' => 'Car',
        'BIKE' => 'Bike',
        'OTHER' => 'Other',
        _ => type,
      };

  factory ResidentVehicle.fromJson(Map<String, dynamic> json) {
    final plate = json['plate'] as String? ?? '';
    return ResidentVehicle(
      vehicleId: json['vehicleId'] as String? ?? '',
      unitId: json['unitId'] as String?,
      unitLabel: json['unitLabel'] as String?,
      plate: plate,
      display: json['display'] as String? ?? displayPlate(plate),
      vehicleType: json['vehicleType'] as String? ?? 'CAR',
      note: json['note'] as String?,
    );
  }
}

/// What the guard learns about a vehicle number.
class VehicleCheck {
  final String plate;
  final String display;
  final ResidentVehicle? residentVehicle;
  final String? blockedReason;
  final GateEntry? insideEntry;

  const VehicleCheck({required this.plate, required this.display, this.residentVehicle, this.blockedReason, this.insideEntry});

  bool get blocked => blockedReason != null;

  factory VehicleCheck.fromJson(Map<String, dynamic> json) {
    final plate = json['plate'] as String? ?? '';
    final resident = json['residentVehicle'] as Map<String, dynamic>?;
    final inside = json['insideEntry'] as Map<String, dynamic>?;
    return VehicleCheck(
      plate: plate,
      display: json['display'] as String? ?? displayPlate(plate),
      residentVehicle: resident == null ? null : ResidentVehicle.fromJson(resident),
      blockedReason: json['blockedReason'] as String?,
      insideEntry: inside == null ? null : GateEntry.fromJson(inside),
    );
  }
}

/// The number read from a plate photo: FOUND, NO_PLATE or UNAVAILABLE.
class PlateRead {
  final String readStatus;
  final double confidence;
  final VehicleCheck? check;

  const PlateRead({required this.readStatus, this.confidence = 0, this.check});

  factory PlateRead.fromJson(Map<String, dynamic> json) {
    final check = json['check'] as Map<String, dynamic>?;
    return PlateRead(
      readStatus: json['readStatus'] as String? ?? 'UNAVAILABLE',
      confidence: (json['confidence'] as num?)?.toDouble() ?? 0,
      check: check == null ? null : VehicleCheck.fromJson(check),
    );
  }
}

/// A person or vehicle the Society Admin blocked.
class GateBlock {
  final String blockId;
  final String? personName;
  final String? phone;
  final String? vehiclePlate;
  final String? vehicleDisplay;
  final String reason;

  const GateBlock({
    required this.blockId,
    required this.reason,
    this.personName,
    this.phone,
    this.vehiclePlate,
    this.vehicleDisplay,
  });

  factory GateBlock.fromJson(Map<String, dynamic> json) => GateBlock(
        blockId: json['blockId'] as String? ?? '',
        personName: json['personName'] as String?,
        phone: json['phone'] as String?,
        vehiclePlate: json['vehiclePlate'] as String?,
        vehicleDisplay: json['vehicleDisplay'] as String?,
        reason: json['reason'] as String? ?? '',
      );
}

/// A panic button alert: OPEN, ACKNOWLEDGED or RESOLVED.
class SosAlert {
  final String alertId;
  final String raisedByName;
  final String raisedByRole;
  final String? unitLabel;
  final String? message;
  final String status;
  final String? acknowledgedByName;
  final String? resolvedByName;
  final String? resolutionNote;
  final DateTime? createdAt;
  final bool mine;
  final bool canAcknowledge;
  final bool canResolve;

  /// For the guard, while the alert is open.
  final String? raisedByPhone;

  const SosAlert({
    required this.alertId,
    required this.raisedByName,
    required this.raisedByRole,
    required this.status,
    this.unitLabel,
    this.message,
    this.acknowledgedByName,
    this.resolvedByName,
    this.resolutionNote,
    this.createdAt,
    this.mine = false,
    this.canAcknowledge = false,
    this.canResolve = false,
    this.raisedByPhone,
  });

  bool get isOpen => status == 'OPEN' || status == 'ACKNOWLEDGED';

  factory SosAlert.fromJson(Map<String, dynamic> json) => SosAlert(
        alertId: json['alertId'] as String? ?? '',
        raisedByName: json['raisedByName'] as String? ?? '',
        raisedByRole: json['raisedByRole'] as String? ?? '',
        unitLabel: json['unitLabel'] as String?,
        message: json['message'] as String?,
        status: json['status'] as String? ?? '',
        acknowledgedByName: json['acknowledgedByName'] as String?,
        resolvedByName: json['resolvedByName'] as String?,
        resolutionNote: json['resolutionNote'] as String?,
        createdAt: parseApiTimestamp(json['createdAt']),
        mine: json['mine'] == true,
        canAcknowledge: json['canAcknowledge'] == true,
        canResolve: json['canResolve'] == true,
        raisedByPhone: json['raisedByPhone'] as String?,
      );
}

/// Calls for the gate inside the current society (society token).
class GateApi {
  GateApi._();
  static final GateApi instance = GateApi._();

  static const _base = '/society/gate';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  GateEntry _entry(dynamic json) => GateEntry.fromJson(json as Map<String, dynamic>);
  List<GateEntry> _entries(dynamic json) =>
      (json as List<dynamic>).map((e) => GateEntry.fromJson(e as Map<String, dynamic>)).toList();

  static String _date(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  // ---- guard desk ----

  Future<GateDesk> desk() async =>
      GateDesk.fromJson(await _society.inSociety((t) => _api.get('$_base/desk', bearer: t)) as Map<String, dynamic>);

  /// One row for every flat (a delivery or service person may go to up to 5).
  Future<List<GateEntry>> logVisitor({
    required String kind,
    required String visitorName,
    required List<String> unitIds,
    String? visitorPhone,
    int guestCount = 1,
    String? vehiclePlate,
    String? vehicleType,
    String? company,
    UploadFile? photo,
  }) async {
    return _entries(await _society.inSociety((t) => _api.postMultipartFiles('$_base/visits',
        fields: {
          'kind': kind,
          'visitorName': visitorName,
          'unitId': unitIds.join(','),
          'guestCount': '$guestCount',
          if (visitorPhone != null && visitorPhone.trim().isNotEmpty) 'visitorPhone': visitorPhone.trim(),
          if (vehiclePlate != null && vehiclePlate.trim().isNotEmpty) 'vehiclePlate': vehiclePlate.trim(),
          if (vehicleType != null) 'vehicleType': vehicleType,
          if (company != null && company.trim().isNotEmpty) 'company': company.trim(),
        },
        filePart: 'photo',
        files: [if (photo != null) photo],
        bearer: t)));
  }

  Future<GateEntry> entry(String id) async => _entry(await _society.inSociety((t) => _api.get('$_base/entries/$id', bearer: t)));

  /// Guard: LET_IN (note required), TURN_AWAY or KEEP_PARCEL.
  Future<GateEntry> guardDecision(String id, String decision, {String? note}) async => _entry(await _society.inSociety(
      (t) => _api.post('$_base/entries/$id/guard-decision', bearer: t, body: {'decision': decision, 'note': note})));

  Future<List<FlatContact>> contacts(String id) async {
    final json = await _society.inSociety((t) => _api.get('$_base/entries/$id/contacts', bearer: t)) as List<dynamic>;
    return json.map((e) => FlatContact.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<GateEntry> markExit(String id) async =>
      _entry(await _society.inSociety((t) => _api.post('$_base/entries/$id/exit', bearer: t)));

  Future<GateEntry> markCollected(String id) async =>
      _entry(await _society.inSociety((t) => _api.post('$_base/entries/$id/collected', bearer: t)));

  Future<List<GateEntry>> register(DateTime day) async =>
      _entries(await _society.inSociety((t) => _api.get('$_base/register', query: {'date': _date(day)}, bearer: t)));

  /// A one-time link (5 minutes) to the register PDF of a day, as an absolute URL.
  Future<String> registerPdfUrl(DateTime day) async {
    final json = await _society.inSociety(
            (t) => _api.post('$_base/register/pdf-link?date=${_date(day)}', bearer: t)) as Map<String, dynamic>;
    return ApiConfig.resolve(json['path'] as String);
  }

  // ---- residents ----

  Future<List<GateEntry>> waitingForMe() async =>
      _entries(await _society.inSociety((t) => _api.get('$_base/waiting', bearer: t)));

  Future<List<GateEntry>> myVisitors({int days = 7}) async =>
      _entries(await _society.inSociety((t) => _api.get('$_base/my-visitors', query: {'days': '$days'}, bearer: t)));

  /// Resident: APPROVE, DENY or LEAVE_AT_GATE.
  Future<GateEntry> decide(String id, String decision) async => _entry(await _society
      .inSociety((t) => _api.post('$_base/entries/$id/decision', bearer: t, body: {'decision': decision})));

  // ---- visitor codes ----

  Future<VisitorPass> createPass({
    required String unitId,
    required String guestName,
    String kind = GateKind.guest,
    int guestCount = 1,
    String? vehiclePlate,
    DateTime? validFrom,
    int validHours = 12,
    int? validDays,
  }) async {
    final json = await _society.inSociety((t) => _api.post('$_base/passes', bearer: t, body: {
          'unitId': unitId,
          'guestName': guestName,
          'kind': kind,
          'guestCount': guestCount,
          if (vehiclePlate != null && vehiclePlate.trim().isNotEmpty) 'vehiclePlate': vehiclePlate.trim(),
          // Wall-clock time as the resident picked it; the backend reads it as Indian time.
          if (validFrom != null) 'validFrom': _localIso(validFrom),
          if (validDays == null) 'validHours': validHours else 'validDays': validDays,
        }));
    return VisitorPass.fromJson(json as Map<String, dynamic>);
  }

  static String _localIso(DateTime d) => '${_date(d)}T${d.hour.toString().padLeft(2, '0')}:'
      '${d.minute.toString().padLeft(2, '0')}:00';

  Future<List<VisitorPass>> myPasses() async {
    final json = await _society.inSociety((t) => _api.get('$_base/passes', bearer: t)) as List<dynamic>;
    return json.map((e) => VisitorPass.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<VisitorPass> cancelPass(String id) async => VisitorPass.fromJson(
      await _society.inSociety((t) => _api.post('$_base/passes/$id/cancel', bearer: t)) as Map<String, dynamic>);

  Future<VisitorPass> checkCode(String code) async => VisitorPass.fromJson(await _society
      .inSociety((t) => _api.get('$_base/passes/check', query: {'code': code}, bearer: t)) as Map<String, dynamic>);

  Future<GateEntry> useCode(String code, {String? vehiclePlate}) async => _entry(await _society.inSociety((t) =>
      _api.post('$_base/passes/use', bearer: t, body: {'code': code, 'vehiclePlate': vehiclePlate})));

  // ---- vehicles ----

  Future<List<ResidentVehicle>> vehicles() async {
    final json = await _society.inSociety((t) => _api.get('$_base/vehicles', bearer: t)) as List<dynamic>;
    return json.map((e) => ResidentVehicle.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<ResidentVehicle> addVehicle({required String unitId, required String plate, required String vehicleType, String? note}) async =>
      ResidentVehicle.fromJson(await _society.inSociety((t) => _api.post('$_base/vehicles', bearer: t, body: {
            'unitId': unitId,
            'plate': plate,
            'vehicleType': vehicleType,
            if (note != null && note.trim().isNotEmpty) 'note': note.trim(),
          })) as Map<String, dynamic>);

  Future<void> removeVehicle(String id) async {
    await _society.inSociety((t) => _api.delete('$_base/vehicles/$id', bearer: t));
  }

  Future<VehicleCheck> checkVehicle(String plate) async => VehicleCheck.fromJson(await _society
      .inSociety((t) => _api.get('$_base/vehicles/check', query: {'plate': plate}, bearer: t)) as Map<String, dynamic>);

  Future<PlateRead> readPlate(UploadFile photo) async => PlateRead.fromJson(await _society.inSociety((t) =>
      _api.postMultipartFiles('$_base/vehicles/read-plate', fields: const {}, filePart: 'photo', files: [photo], bearer: t))
      as Map<String, dynamic>);

  Future<GateEntry> vehicleIn(String plate) async =>
      _entry(await _society.inSociety((t) => _api.post('$_base/vehicles/enter', bearer: t, body: {'plate': plate})));

  // ---- block list ----

  Future<List<GateBlock>> blocks() async {
    final json = await _society.inSociety((t) => _api.get('$_base/blocklist', bearer: t)) as List<dynamic>;
    return json.map((e) => GateBlock.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<GateBlock> addBlock({String? personName, String? phone, String? vehiclePlate, required String reason}) async =>
      GateBlock.fromJson(await _society.inSociety((t) => _api.post('$_base/blocklist', bearer: t, body: {
            if (personName != null && personName.trim().isNotEmpty) 'personName': personName.trim(),
            if (phone != null && phone.trim().isNotEmpty) 'phone': phone.trim(),
            if (vehiclePlate != null && vehiclePlate.trim().isNotEmpty) 'vehiclePlate': vehiclePlate.trim(),
            'reason': reason,
          })) as Map<String, dynamic>);

  Future<void> removeBlock(String id) async {
    await _society.inSociety((t) => _api.delete('$_base/blocklist/$id', bearer: t));
  }

  // ---- SOS ----

  Future<SosAlert> raiseSos({String? message}) async => SosAlert.fromJson(await _society.inSociety((t) => _api.post(
      '/society/sos', bearer: t, body: {if (message != null && message.trim().isNotEmpty) 'message': message.trim()}))
      as Map<String, dynamic>);

  Future<List<SosAlert>> sosAlerts() async {
    final json = await _society.inSociety((t) => _api.get('/society/sos', bearer: t)) as List<dynamic>;
    return json.map((e) => SosAlert.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<SosAlert> acknowledgeSos(String id) async => SosAlert.fromJson(
      await _society.inSociety((t) => _api.post('/society/sos/$id/acknowledge', bearer: t)) as Map<String, dynamic>);

  Future<SosAlert> resolveSos(String id, {String? note}) async => SosAlert.fromJson(await _society
      .inSociety((t) => _api.post('/society/sos/$id/resolve', bearer: t, body: {'note': note})) as Map<String, dynamic>);
}

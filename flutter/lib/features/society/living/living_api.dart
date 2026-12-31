import '../../../core/api/api_client.dart';
import '../../../core/api/api_config.dart';
import '../../../core/api/upload_file.dart';
import '../society_api.dart';

DateTime _day(dynamic v) => DateTime.tryParse(v as String? ?? '') ?? DateTime(2000);
String _iso(DateTime day) => day.toIso8601String().substring(0, 10);
int _int(dynamic v) => v is num ? v.toInt() : 0;

/// A number everybody in the society may call.
class SocietyContact {
  final String contactId;
  final String name;
  final String phone;
  final String? note;
  const SocietyContact({required this.contactId, required this.name, required this.phone, this.note});

  factory SocietyContact.fromJson(Map<String, dynamic> json) => SocietyContact(
        contactId: json['contactId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        phone: json['phone'] as String? ?? '',
        note: json['note'] as String?,
      );
}

/// A delivery the flat answered before it comes.
class ExpectedDelivery {
  static const letIn = 'LET_IN';
  static const leaveAtGate = 'LEAVE_AT_GATE';

  final String deliveryId;
  final String unitLabel;
  final String company;
  final DateTime expectedOn;
  final String decision;
  const ExpectedDelivery(
      {required this.deliveryId, this.unitLabel = '', required this.company, required this.expectedOn, required this.decision});

  factory ExpectedDelivery.fromJson(Map<String, dynamic> json) => ExpectedDelivery(
        deliveryId: json['deliveryId'] as String? ?? '',
        unitLabel: json['unitLabel'] as String? ?? '',
        company: json['company'] as String? ?? '',
        expectedOn: _day(json['expectedOn']),
        decision: json['decision'] as String? ?? '',
      );
}

/// Moving in or out on a day.
class MoveRequest {
  static const parts = ['MORNING', 'AFTERNOON', 'EVENING'];

  static String partLabel(String part) => switch (part) {
        'MORNING' => 'Morning',
        'AFTERNOON' => 'Afternoon',
        _ => 'Evening',
      };

  final String moveId;
  final String unitLabel;
  final bool out;
  final DateTime moveOn;
  final String dayPart;
  final String? vehiclePlate;
  final String? note;
  final String status;
  final String? decisionNote;
  final String createdByName;
  final bool canCancel;
  final bool canDecide;

  const MoveRequest({
    required this.moveId,
    required this.unitLabel,
    required this.out,
    required this.moveOn,
    required this.dayPart,
    this.vehiclePlate,
    this.note,
    required this.status,
    this.decisionNote,
    this.createdByName = '',
    this.canCancel = false,
    this.canDecide = false,
  });

  String get title => out ? 'Moving out' : 'Moving in';

  String get statusLabel => switch (status) {
        'WAITING' => 'Waiting for approval',
        'APPROVED' => 'Approved',
        'REFUSED' => 'Not approved',
        _ => 'Cancelled',
      };

  factory MoveRequest.fromJson(Map<String, dynamic> json) => MoveRequest(
        moveId: json['moveId'] as String? ?? '',
        unitLabel: json['unitLabel'] as String? ?? '',
        out: json['direction'] == 'OUT',
        moveOn: _day(json['moveOn']),
        dayPart: json['dayPart'] as String? ?? '',
        vehiclePlate: json['vehiclePlate'] as String?,
        note: json['note'] as String?,
        status: json['status'] as String? ?? '',
        decisionNote: json['decisionNote'] as String?,
        createdByName: json['createdByName'] as String? ?? '',
        canCancel: json['canCancel'] == true,
        canDecide: json['canDecide'] == true,
      );
}

/// Days a facility is closed.
class FacilityClosure {
  final String closureId;
  final DateTime fromDay;
  final DateTime toDay;
  final String reason;
  const FacilityClosure({required this.closureId, required this.fromDay, required this.toDay, required this.reason});

  factory FacilityClosure.fromJson(Map<String, dynamic> json) => FacilityClosure(
        closureId: json['closureId'] as String? ?? '',
        fromDay: _day(json['fromDay']),
        toDay: _day(json['toDay']),
        reason: json['reason'] as String? ?? '',
      );
}

/// A facility of the society: something residents use, mostly with a booking.
class Amenity {
  final String amenityId;
  final String name;

  /// HALL, GYM, POOL... see FacilityKind.
  final String kind;
  final String? details;

  /// False: open to everybody, no booking.
  final bool bookable;
  final int openHour;
  final int closeHour;
  final int slotHours;

  /// How many flats can have the same time (guest parking).
  final int places;
  final int? maxPeople;
  final int price;
  final int deposit;
  final int daysAhead;
  final bool needsApproval;

  /// Bookings of one flat in a month, null = no limit.
  final int? monthLimit;

  /// Flats with a late bill cannot book.
  final bool noDues;
  final String? photoUrl;
  final bool closedToday;
  final List<FacilityClosure> closures;
  const Amenity({
    required this.amenityId,
    required this.name,
    this.kind = 'OTHER',
    this.details,
    this.bookable = true,
    this.openHour = 6,
    this.closeHour = 22,
    this.slotHours = 1,
    this.places = 1,
    this.maxPeople,
    this.price = 0,
    this.deposit = 0,
    this.daysAhead = 30,
    this.needsApproval = false,
    this.monthLimit,
    this.noDues = false,
    this.photoUrl,
    this.closedToday = false,
    this.closures = const [],
  });

  factory Amenity.fromJson(Map<String, dynamic> json) {
    final photo = json['photoUrl'] as String?;
    return Amenity(
      amenityId: json['amenityId'] as String? ?? '',
      name: json['name'] as String? ?? '',
      kind: json['kind'] as String? ?? 'OTHER',
      details: json['details'] as String?,
      bookable: json['bookable'] != false,
      openHour: _int(json['openHour']),
      closeHour: _int(json['closeHour']),
      slotHours: _int(json['slotHours']),
      places: json['places'] == null ? 1 : _int(json['places']),
      maxPeople: (json['maxPeople'] as num?)?.toInt(),
      price: _int(json['price']),
      deposit: _int(json['deposit']),
      daysAhead: _int(json['daysAhead']),
      needsApproval: json['needsApproval'] == true,
      monthLimit: (json['monthLimit'] as num?)?.toInt(),
      noDues: json['noDues'] == true,
      photoUrl: photo == null ? null : ApiConfig.resolve(photo),
      closedToday: json['closedToday'] == true,
      closures: LivingApi._list(json['closures'] ?? const [], FacilityClosure.fromJson),
    );
  }

  Map<String, dynamic> toJson() => {
        'name': name,
        'kind': kind,
        if (details != null) 'details': details,
        'bookable': bookable,
        'openHour': openHour,
        'closeHour': closeHour,
        'slotHours': slotHours,
        'places': places,
        if (maxPeople != null) 'maxPeople': maxPeople,
        'price': price,
        'deposit': deposit,
        'daysAhead': daysAhead,
        'needsApproval': needsApproval,
        if (monthLimit != null) 'monthLimit': monthLimit,
        'noDues': noDues,
      };
}

/// One time of a day. [state] is FREE, TAKEN, MINE, CLOSED or OVER.
class AmenitySlot {
  final int startHour;
  final int endHour;
  final String state;

  /// Places left when there is more than one.
  final int free;

  /// Only for the Society Admin.
  final String? bookedBy;
  const AmenitySlot({required this.startHour, required this.endHour, required this.state, this.free = 0, this.bookedBy});

  bool get isFree => state == 'FREE';

  factory AmenitySlot.fromJson(Map<String, dynamic> json) => AmenitySlot(
        startHour: _int(json['startHour']),
        endHour: _int(json['endHour']),
        state: json['state'] as String? ?? 'OVER',
        free: _int(json['free']),
        bookedBy: json['bookedBy'] as String?,
      );
}

class AmenityBooking {
  final String bookingId;
  final String amenityName;
  final DateTime day;
  final int startHour;
  final int endHour;
  final int price;
  final int deposit;
  final int? guests;
  final String? note;

  /// Waits for the Society Admin.
  final bool waiting;
  final String unitLabel;
  final String createdByName;

  /// The flat has a late bill; only the Society Admin gets it.
  final bool lateBills;
  final bool canCancel;
  final bool canDecide;
  final bool paid;
  const AmenityBooking({
    required this.bookingId,
    required this.amenityName,
    required this.day,
    required this.startHour,
    required this.endHour,
    this.price = 0,
    this.deposit = 0,
    this.guests,
    this.note,
    this.waiting = false,
    this.unitLabel = '',
    this.createdByName = '',
    this.lateBills = false,
    this.canCancel = false,
    this.canDecide = false,
    this.paid = false,
  });

  factory AmenityBooking.fromJson(Map<String, dynamic> json) => AmenityBooking(
        bookingId: json['bookingId'] as String? ?? '',
        amenityName: json['amenityName'] as String? ?? '',
        day: _day(json['day']),
        startHour: _int(json['startHour']),
        endHour: _int(json['endHour']),
        price: _int(json['price']),
        deposit: _int(json['deposit']),
        guests: (json['guests'] as num?)?.toInt(),
        note: json['note'] as String?,
        waiting: json['status'] == 'WAITING',
        unitLabel: json['unitLabel'] as String? ?? '',
        createdByName: json['createdByName'] as String? ?? '',
        lateBills: json['lateBills'] == true,
        canCancel: json['canCancel'] == true,
        canDecide: json['canDecide'] == true,
        paid: json['paid'] == true,
      );
}

/// Price and deposit of one booking for the Society Admin.
class BookingMoney {
  static const unpaid = 'UNPAID';
  static const giveBack = 'GIVE_BACK';

  final String bookingId;
  final String amenityName;
  final DateTime day;
  final int startHour;
  final int endHour;
  final String unitLabel;
  final int price;
  final int deposit;

  /// UNPAID, PAID (the day is not over) or GIVE_BACK.
  final String state;
  final bool cancelled;

  /// Rupees to give back at the most.
  final int toGiveBack;
  const BookingMoney({
    required this.bookingId,
    required this.amenityName,
    required this.day,
    required this.startHour,
    required this.endHour,
    this.unitLabel = '',
    this.price = 0,
    this.deposit = 0,
    this.state = unpaid,
    this.cancelled = false,
    this.toGiveBack = 0,
  });

  factory BookingMoney.fromJson(Map<String, dynamic> json) => BookingMoney(
        bookingId: json['bookingId'] as String? ?? '',
        amenityName: json['amenityName'] as String? ?? '',
        day: _day(json['day']),
        startHour: _int(json['startHour']),
        endHour: _int(json['endHour']),
        unitLabel: json['unitLabel'] as String? ?? '',
        price: _int(json['price']),
        deposit: _int(json['deposit']),
        state: json['state'] as String? ?? '',
        cancelled: json['cancelled'] == true,
        toGiveBack: _int(json['giveBack']),
      );
}

/// "10 AM", "12 PM"; 24 is midnight at the end of the day.
String hourLabel(int hour) => '${hour % 12 == 0 ? 12 : hour % 12} ${hour % 24 < 12 ? 'AM' : 'PM'}';

String hoursLabel(int start, int end) => '${hourLabel(start)} - ${hourLabel(end)}';

/// Contacts, expected deliveries, moving and amenities inside the current society.
class LivingApi {
  LivingApi._();
  static final LivingApi instance = LivingApi._();

  static const _base = '/society';
  final ApiClient _api = ApiClient.instance;
  final SocietyApi _society = SocietyApi.instance;

  Future<dynamic> _get(String path) => _society.inSociety((t) => _api.get('$_base$path', bearer: t));
  Future<dynamic> _post(String path, [Object? body]) =>
      _society.inSociety((t) => _api.post('$_base$path', body: body, bearer: t));
  Future<dynamic> _delete(String path) => _society.inSociety((t) => _api.delete('$_base$path', bearer: t));

  static List<T> _list<T>(dynamic json, T Function(Map<String, dynamic>) one) =>
      (json as List<dynamic>).map((e) => one(e as Map<String, dynamic>)).toList();

  // ---- contacts ----

  Future<List<SocietyContact>> contacts() async => _list(await _get('/contacts'), SocietyContact.fromJson);

  Future<List<SocietyContact>> addContact(String name, String phone, String note) async => _list(
      await _post('/contacts', {'name': name, 'phone': phone, if (note.trim().isNotEmpty) 'note': note.trim()}),
      SocietyContact.fromJson);

  Future<List<SocietyContact>> removeContact(String id) async =>
      _list(await _delete('/contacts/$id'), SocietyContact.fromJson);

  // ---- expected deliveries ----

  Future<List<ExpectedDelivery>> expected() async => _list(await _get('/gate/expected'), ExpectedDelivery.fromJson);

  Future<List<ExpectedDelivery>> expect(String unitId, String company, DateTime day, String decision) async => _list(
      await _post('/gate/expected', {'unitId': unitId, 'company': company, 'expectedOn': _iso(day), 'decision': decision}),
      ExpectedDelivery.fromJson);

  Future<List<ExpectedDelivery>> cancelExpected(String id) async =>
      _list(await _post('/gate/expected/$id/cancel'), ExpectedDelivery.fromJson);

  // ---- moving ----

  Future<List<MoveRequest>> moves() async => _list(await _get('/moves'), MoveRequest.fromJson);

  /// Guard desk: approved for today.
  Future<List<MoveRequest>> movesToday() async => _list(await _get('/moves/today'), MoveRequest.fromJson);

  Future<void> askMove({
    required String unitId,
    required bool out,
    required DateTime day,
    required String dayPart,
    String vehiclePlate = '',
    String note = '',
  }) =>
      _post('/moves', {
        'unitId': unitId,
        'direction': out ? 'OUT' : 'IN',
        'moveOn': _iso(day),
        'dayPart': dayPart,
        if (vehiclePlate.trim().isNotEmpty) 'vehiclePlate': vehiclePlate.trim(),
        if (note.trim().isNotEmpty) 'note': note.trim(),
      });

  Future<void> cancelMove(String id) => _post('/moves/$id/cancel');

  Future<void> decideMove(String id, bool approve, [String? note]) =>
      _post('/moves/$id/decide', {'approve': approve, if (note != null) 'note': note});

  // ---- amenities ----

  Future<List<Amenity>> amenities() async => _list(await _get('/amenities'), Amenity.fromJson);

  /// Adds a facility, or changes the one with an id. Returns all of them.
  Future<List<Amenity>> saveAmenity(Amenity a) async => _list(
      a.amenityId.isEmpty
          ? await _post('/amenities', a.toJson())
          : await _society.inSociety((t) => _api.put('$_base/amenities/${a.amenityId}', body: a.toJson(), bearer: t)),
      Amenity.fromJson);

  Future<List<Amenity>> amenityPhoto(String id, UploadFile photo) async => _list(
      await _society.inSociety((t) => _api.postMultipartFiles('$_base/amenities/$id/photo',
          fields: const {}, filePart: 'photo', files: [photo], bearer: t)),
      Amenity.fromJson);

  Future<List<Amenity>> closeAmenity(String id, DateTime from, DateTime to, String reason) async => _list(
      await _post('/amenities/$id/closures', {'fromDay': _iso(from), 'toDay': _iso(to), 'reason': reason}),
      Amenity.fromJson);

  Future<List<Amenity>> openAmenity(String id, String closureId) async =>
      _list(await _delete('/amenities/$id/closures/$closureId'), Amenity.fromJson);

  Future<void> removeAmenity(String id) => _delete('/amenities/$id');

  Future<List<AmenitySlot>> slots(String id, DateTime day) async {
    final json = await _get('/amenities/$id/day?day=${_iso(day)}') as Map<String, dynamic>;
    return _list(json['slots'], AmenitySlot.fromJson);
  }

  Future<void> book(String id, String unitId, DateTime day, int startHour, {int? guests, String note = ''}) =>
      _post('/amenities/$id/bookings', {
        'unitId': unitId,
        'day': _iso(day),
        'startHour': startHour,
        if (guests != null) 'guests': guests,
        if (note.trim().isNotEmpty) 'note': note.trim(),
      });

  Future<void> decideBooking(String id, bool approve, [String? note]) =>
      _post('/amenities/bookings/$id/decide', {'approve': approve, if (note != null) 'note': note});

  Future<List<AmenityBooking>> bookings() async =>
      _list(await _get('/amenities/bookings'), AmenityBooking.fromJson);

  Future<void> cancelBooking(String id) => _post('/amenities/bookings/$id/cancel');

  Future<List<BookingMoney>> bookingMoney() async =>
      _list(await _get('/amenities/bookings/money'), BookingMoney.fromJson);

  Future<void> bookingPaid(String id, String method, DateTime paidOn) =>
      _post('/amenities/bookings/$id/paid', {'method': method, 'paidOn': _iso(paidOn)});

  Future<void> bookingNotPaid(String id) => _post('/amenities/bookings/$id/not-paid');

  /// [kept]: rupees the society keeps, with a reason.
  Future<void> settleBooking(String id, {int kept = 0, String? reason}) =>
      _post('/amenities/bookings/$id/settle', {'kept': kept, if (reason != null) 'reason': reason});
}

import '../../../core/api/api_client.dart';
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

/// Something residents can book.
class Amenity {
  final String amenityId;
  final String name;
  final String? details;
  final int openHour;
  final int closeHour;
  final int slotHours;
  final int price;
  final int daysAhead;
  const Amenity({
    required this.amenityId,
    required this.name,
    this.details,
    this.openHour = 6,
    this.closeHour = 22,
    this.slotHours = 1,
    this.price = 0,
    this.daysAhead = 30,
  });

  factory Amenity.fromJson(Map<String, dynamic> json) => Amenity(
        amenityId: json['amenityId'] as String? ?? '',
        name: json['name'] as String? ?? '',
        details: json['details'] as String?,
        openHour: _int(json['openHour']),
        closeHour: _int(json['closeHour']),
        slotHours: _int(json['slotHours']),
        price: _int(json['price']),
        daysAhead: _int(json['daysAhead']),
      );
}

/// One time of a day. [state] is FREE, TAKEN, MINE or OVER.
class AmenitySlot {
  final int startHour;
  final int endHour;
  final String state;

  /// Only for the Society Admin.
  final String? bookedBy;
  const AmenitySlot({required this.startHour, required this.endHour, required this.state, this.bookedBy});

  bool get isFree => state == 'FREE';

  factory AmenitySlot.fromJson(Map<String, dynamic> json) => AmenitySlot(
        startHour: _int(json['startHour']),
        endHour: _int(json['endHour']),
        state: json['state'] as String? ?? 'OVER',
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
  final String unitLabel;
  final bool canCancel;
  const AmenityBooking({
    required this.bookingId,
    required this.amenityName,
    required this.day,
    required this.startHour,
    required this.endHour,
    this.price = 0,
    this.unitLabel = '',
    this.canCancel = false,
  });

  factory AmenityBooking.fromJson(Map<String, dynamic> json) => AmenityBooking(
        bookingId: json['bookingId'] as String? ?? '',
        amenityName: json['amenityName'] as String? ?? '',
        day: _day(json['day']),
        startHour: _int(json['startHour']),
        endHour: _int(json['endHour']),
        price: _int(json['price']),
        unitLabel: json['unitLabel'] as String? ?? '',
        canCancel: json['canCancel'] == true,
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

  Future<void> addAmenity(Amenity a) => _post('/amenities', {
        'name': a.name,
        if (a.details != null) 'details': a.details,
        'openHour': a.openHour,
        'closeHour': a.closeHour,
        'slotHours': a.slotHours,
        'price': a.price,
        'daysAhead': a.daysAhead,
      });

  Future<void> removeAmenity(String id) => _delete('/amenities/$id');

  Future<List<AmenitySlot>> slots(String id, DateTime day) async {
    final json = await _get('/amenities/$id/day?day=${_iso(day)}') as Map<String, dynamic>;
    return _list(json['slots'], AmenitySlot.fromJson);
  }

  Future<void> book(String id, String unitId, DateTime day, int startHour) =>
      _post('/amenities/$id/bookings', {'unitId': unitId, 'day': _iso(day), 'startHour': startHour});

  Future<List<AmenityBooking>> bookings() async =>
      _list(await _get('/amenities/bookings'), AmenityBooking.fromJson);

  Future<void> cancelBooking(String id) => _post('/amenities/bookings/$id/cancel');
}

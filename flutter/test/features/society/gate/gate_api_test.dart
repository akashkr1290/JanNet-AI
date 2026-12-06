import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/gate/gate_api.dart';

void main() {
  test('plates are cleaned and shown with spaces like the backend', () {
    expect(cleanPlate(' up 32-ab 1234 '), 'UP32AB1234');
    expect(displayPlate('UP32AB1234'), 'UP 32 AB 1234');
    expect(displayPlate('MH12A1234'), 'MH 12 A 1234');
    expect(displayPlate('22BH1234AB'), '22 BH 1234 AB');
    expect(displayPlate('TEMP12'), 'TEMP12');
    expect(displayPlate(null), '');
  });

  test('GateEntry parses a waiting visitor with actions and reads times as UTC', () {
    final e = GateEntry.fromJson({
      'entryId': 'e-1',
      'number': 'GE-0042',
      'kind': 'DELIVERY',
      'visitorName': 'Ravi',
      'visitorPhone': '9123456780',
      'guestCount': 2,
      'vehiclePlate': 'UP32AB1234',
      'company': 'Swiggy',
      'unitId': 'u-1',
      'unitLabel': 'A-101',
      'status': 'WAITING',
      'createdAt': '2026-12-06T04:00:00',
      'waitingSeconds': 160,
      'noResidentInApp': false,
      'actions': {'canCallFlat': true, 'canKeepParcel': true},
    });
    expect(e.isWaiting, isTrue);
    expect(e.displayName, 'Ravi + 1');
    expect(e.actions.canCallFlat, isTrue);
    expect(e.actions.canApprove, isFalse);
    expect(e.createdAt!.toUtc(), DateTime.utc(2026, 12, 6, 4));
    expect(e.waitingSeconds, 160);
  });

  test('GateDesk parses its four lists and tolerates missing ones', () {
    final d = GateDesk.fromJson({
      'waiting': [
        {'entryId': 'e-1', 'number': 'GE-0001', 'kind': 'GUEST', 'visitorName': 'Meera', 'status': 'WAITING'},
      ],
      'inside': [],
    });
    expect(d.waiting.single.visitorName, 'Meera');
    expect(d.inside, isEmpty);
    expect(d.parcels, isEmpty);
    expect(d.today, isEmpty);
  });

  test('VisitorPass shows the code in two halves', () {
    final p = VisitorPass.fromJson({
      'passId': 'p-1',
      'code': '048213',
      'guestName': 'Meera',
      'status': 'ACTIVE',
      'guestCount': 2,
      'validFrom': '2026-12-06T12:30:00',
      'shareText': 'Your entry code ...',
    });
    expect(p.spacedCode, '048 213');
    expect(p.isActive, isTrue);
    expect(VisitorPass.statusLabel('USED'), 'Used');
    expect(p.validFrom!.toUtc(), DateTime.utc(2026, 12, 6, 12, 30));
  });

  test('VehicleCheck and PlateRead parse a resident vehicle and a block', () {
    final r = PlateRead.fromJson({
      'readStatus': 'FOUND',
      'confidence': 0.9,
      'check': {
        'plate': 'UP32AB1234',
        'display': 'UP 32 AB 1234',
        'residentVehicle': {'vehicleId': 'v-1', 'plate': 'UP32AB1234', 'vehicleType': 'CAR', 'unitLabel': 'A-101'},
        'blockedReason': null,
        'insideEntry': null,
      },
    });
    expect(r.check!.residentVehicle!.unitLabel, 'A-101');
    expect(r.check!.residentVehicle!.display, 'UP 32 AB 1234');
    expect(r.check!.blocked, isFalse);
    final blocked = VehicleCheck.fromJson({'plate': 'DL3CAB9999', 'blockedReason': 'Stole a cycle'});
    expect(blocked.blocked, isTrue);
    expect(blocked.display, 'DL 3 CAB 9999');
    expect(PlateRead.fromJson({}).readStatus, 'UNAVAILABLE');
  });

  test('SosAlert knows when it is still open', () {
    final a = SosAlert.fromJson({
      'alertId': 's-1',
      'raisedByName': 'Asha',
      'raisedByRole': 'OWNER',
      'status': 'ACKNOWLEDGED',
      'canResolve': true,
      'mine': false,
    });
    expect(a.isOpen, isTrue);
    expect(a.canResolve, isTrue);
    expect(SosAlert.fromJson({'status': 'RESOLVED'}).isOpen, isFalse);
  });

  test('labels are English for the translator', () {
    expect(GateStatus.label('PARCEL_AT_GATE'), 'Parcel at gate');
    expect(GateKind.label('CAB'), 'Cab');
    expect(ResidentVehicle.typeLabel('BIKE'), 'Bike');
  });
}

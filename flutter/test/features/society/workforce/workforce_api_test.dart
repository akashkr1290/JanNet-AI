import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/workforce/workers_live_screen.dart';
import 'package:jannet_ai/features/society/workforce/workforce_api.dart';

void main() {
  test('duty status parses times as UTC and labels the minutes', () {
    final d = DutyStatus.fromJson({
      'onDuty': true,
      'startedAt': '2026-12-06T03:35:00',
      'startedVia': 'GUARD',
      'startedByName': 'Gopal',
      'minutesToday': 380,
      'daysThisMonth': 5,
      'openJobs': 2,
      'locationSharing': true,
      'geofence': {'configured': true, 'latitude': 26.8467, 'longitude': 80.9462, 'radiusM': 300, 'setByAdmin': false},
    });
    expect(d.onDuty, isTrue);
    expect(d.startedAt!.toUtc(), DateTime.utc(2026, 12, 6, 3, 35));
    expect(d.todayLabel, '6 h 20 min');
    expect(d.geofence.configured, isTrue);
    expect(d.geofence.radiusM, 300);
    expect(const DutyStatus(onDuty: false, minutesToday: 45).todayLabel, '45 min');
  });

  test('a missing boundary is not configured', () {
    expect(Geofence.fromJson(null).configured, isFalse);
    expect(DutyStatus.fromJson({'onDuty': false}).geofence.configured, isFalse);
  });

  test('workers on the live map have initials and positions inside the drawing', () {
    final live = WorkersLive.fromJson({
      'geofence': {'configured': true, 'latitude': 26.8467, 'longitude': 80.9462, 'radiusM': 300},
      'onDuty': 1,
      'workers': [
        {
          'membershipId': 'm-1',
          'name': 'Ramesh Kumar',
          'role': 'WORKER',
          'trades': ['PLUMBING'],
          'openJobs': 2,
          'onDuty': true,
          'latitude': 26.8467,
          'longitude': 80.9462,
          'live': true,
        },
        {'membershipId': 'm-2', 'name': 'suresh', 'role': 'WORKER', 'onDuty': false},
      ],
    });
    expect(live.workers.first.initials, 'RK');
    expect(live.workers.last.initials, 'S');
    expect(live.workers.last.trades, isEmpty);

    final centre = BoundaryView.place(live.geofence, 26.8467, 80.9462, 300)!;
    expect(centre.dx, closeTo(150, 0.01));
    expect(centre.dy, closeTo(150, 0.01));
    // 300 m north is the top of the circle: 150 - 300 m / (750 m / 300 px) = 30 px.
    final north = BoundaryView.place(live.geofence, 26.8467 + 300 / 111195, 80.9462, 300)!;
    expect(north.dy, closeTo(30, 1));
    // Far away points stay inside the drawing.
    final far = BoundaryView.place(live.geofence, 27.5, 80.9462, 300)!;
    expect(far.dy, 10);
  });

  test('daily help shows only my flats, the spaced code and attendance days', () {
    final h = DailyHelper.fromJson({
      'helperId': 'h-1',
      'name': 'Sunita Devi',
      'phone': '9876543210',
      'kind': 'MAID',
      'gateCode': '527318',
      'flats': [
        {'unitId': 'u-1', 'unitLabel': 'A-101', 'notify': false},
      ],
      'inside': true,
      'insideSince': '2026-12-06T02:40:00Z',
      'daysThisMonth': 5,
    });
    expect(h.spacedCode, '5 2 7 3 1 8');
    expect(h.flats.single.notify, isFalse);
    expect(HelperKind.label(h.kind), 'Maid');
    expect(HelperKind.label('GARDENER'), 'Other');

    final a = HelperAttendance.fromJson({
      'helperId': 'h-1',
      'name': 'Sunita Devi',
      'kind': 'MAID',
      'month': '2026-12',
      'daysPresent': 2,
      'presentDates': ['2026-12-04', '2026-12-05'],
      'visits': [
        {'inAt': '2026-12-05T02:35:00', 'inByName': 'Gopal', 'outAt': '2026-12-05T05:35:00', 'outByName': 'Gopal'},
      ],
    });
    expect(a.presentOn(5), isTrue);
    expect(a.presentOn(6), isFalse);
    expect(a.visits.single.outAt!.toUtc(), DateTime.utc(2026, 12, 5, 5, 35));
  });

  test('guard view of daily help carries the block reason', () {
    final g = GateHelper.fromJson({
      'helperId': 'h-1',
      'name': 'Sunita',
      'kind': 'MAID',
      'flats': ['A-101', 'B-204'],
      'inside': false,
      'blockedReason': 'Theft complaint',
    });
    expect(g.flats, ['A-101', 'B-204']);
    expect(g.blockedReason, 'Theft complaint');
  });
}

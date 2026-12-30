import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/society/gate/gate_api.dart';
import 'package:jannet_ai/features/society/gate/log_visitor_screen.dart';
import 'package:jannet_ai/features/society/guard/gate_search_screen.dart';
import 'package:jannet_ai/features/society/guard/guard_api.dart';
import 'package:jannet_ai/features/society/guard/reports_screen.dart';
import 'package:jannet_ai/features/society/guard/rounds_screen.dart';
import 'package:jannet_ai/features/society/guard/shift_screen.dart';
import 'package:jannet_ai/features/society/guard/sos_alarm.dart';

const _alert = SosAlert(
    alertId: 's1',
    raisedByName: 'Asha Verma',
    raisedByRole: 'OWNER',
    status: 'OPEN',
    unitLabel: 'A-103',
    message: 'My father fell down',
    canAcknowledge: true,
    raisedByPhone: '9876543210');

Future<void> _show(WidgetTester tester, Widget screen) async {
  tester.view.physicalSize = const Size(900, 3000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(MaterialApp(home: Scaffold(body: screen)));
  await tester.pump();
  await tester.pump();
}

void main() {
  testWidgets('the SOS page says who and where, and closes when the guard goes', (tester) async {
    final answered = <String>[];
    final key = GlobalKey<NavigatorState>();
    await tester.pumpWidget(MaterialApp(navigatorKey: key, home: const SizedBox()));
    key.currentState!.push(MaterialPageRoute(
        builder: (_) => SosAlarmScreen(alert: _alert, load: () async => [_alert], acknowledge: (id) async => answered.add(id))));
    await tester.pumpAndSettle();
    expect(find.text('A-103'), findsOneWidget);
    expect(find.text('Asha Verma'), findsOneWidget);
    expect(find.text('"My father fell down"'), findsOneWidget);
    expect(find.text('Call Asha'), findsOneWidget);
    await tester.pump(SosWatch.every); // still open: keeps ringing
    expect(find.text('I am going'), findsOneWidget);
    await tester.tap(find.text('I am going'));
    await tester.pumpAndSettle();
    expect(answered, ['s1']);
    expect(find.byType(SosAlarmScreen), findsNothing);
  });

  testWidgets('the watch opens one page for a new SOS and none for my own', (tester) async {
    var alerts = <SosAlert>[
      const SosAlert(
          alertId: 'mine', raisedByName: 'Me', raisedByRole: 'GUARD', status: 'OPEN', mine: true, canAcknowledge: true)
    ];
    final key = GlobalKey<NavigatorState>();
    await tester.pumpWidget(MaterialApp(navigatorKey: key, home: const SizedBox()));
    final watch = SosWatch(navigator: () => key.currentState!, load: () async => alerts)..start();
    await tester.pumpAndSettle();
    expect(find.byType(SosAlarmScreen), findsNothing);
    alerts = [_alert];
    await tester.pump(SosWatch.every);
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(SosAlarmScreen), findsOneWidget);
    alerts = const []; // another guard answered
    await tester.pump(SosWatch.every);
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(SosAlarmScreen), findsNothing);
    alerts = [_alert]; // shown before: not again
    await tester.pump(SosWatch.every);
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(SosAlarmScreen), findsNothing);
    watch.stop();
  });

  testWidgets('scanning goes through the places and a wrong code is explained', (tester) async {
    final time = DateTime(2027, 1, 4, 23, 5);
    var next = 'MYNIVJAN-P:A';
    await _show(
        tester,
        ShiftScreen(
          loadRound: () async =>
              const GuardRound(total: 2, places: [(name: 'Back gate', scannedAt: null), (name: 'Pump room', scannedAt: null)]),
          scan: () async => next,
          onScanned: (code) async {
            if (code == 'x') throw ApiException(status: 400, error: 'BAD', message: 'This is not a round point of MyNivjan');
            return GuardRound(
                roundId: 'r', startedAt: time, done: 1, total: 2, places: [(name: 'Back gate', scannedAt: time), (name: 'Pump room', scannedAt: null)]);
          },
        ));
    expect(find.text('0 of 2'), findsOneWidget);
    await tester.tap(find.text('Scan the first place'));
    await tester.pumpAndSettle();
    expect(find.text('1 of 2'), findsOneWidget);
    expect(find.text('11:05 PM'), findsOneWidget);
    next = 'x';
    await tester.tap(find.text('Scan the next place'));
    await tester.pumpAndSettle();
    expect(find.text('This is not a round point of MyNivjan'), findsOneWidget);
  });

  testWidgets('a mobile number that came before fills in the name', (tester) async {
    final asked = <String>[];
    await _show(tester, LogVisitorScreen(known: (phone) async {
      asked.add(phone);
      return const KnownVisitor(found: true, visitorName: 'Rohan', company: 'Swiggy', kind: 'DELIVERY', unitLabel: 'A-101', visits: 3);
    }));
    final phone = find.widgetWithText(TextField, 'Mobile (optional)');
    await tester.enterText(phone, '98765');
    await tester.pump();
    expect(asked, isEmpty);
    await tester.enterText(phone, '9876543210');
    await tester.pumpAndSettle();
    expect(asked, ['9876543210']);
    expect(find.text('Rohan'), findsOneWidget);
    expect(find.text('Swiggy'), findsOneWidget);
    expect(find.textContaining('Came before: Rohan'), findsOneWidget);
  });

  testWidgets('search shows vehicles and visitors, and says when there is nothing', (tester) async {
    await _show(
        tester,
        GateSearchScreen(
            search: (text) async => text == 'zz'
                ? const GateSearch()
                : const GateSearch(entries: [
                    GateEntry(entryId: 'e', number: 'GE-0001', kind: 'GUEST', visitorName: 'Ravi', status: 'LEFT', unitLabel: 'B-204')
                  ], vehicles: [
                    ResidentVehicle(vehicleId: 'v', plate: 'DL3CAF0001', display: 'DL 3 CAF 0001', vehicleType: 'CAR', unitLabel: 'B-204')
                  ])));
    await tester.enterText(find.byType(TextField), 'b-204');
    await tester.pump(const Duration(milliseconds: 500));
    await tester.pumpAndSettle();
    expect(find.text('DL 3 CAF 0001'), findsOneWidget);
    expect(find.textContaining('Ravi'), findsOneWidget);
    await tester.enterText(find.byType(TextField), 'zz');
    await tester.pump(const Duration(milliseconds: 500));
    await tester.pumpAndSettle();
    expect(find.text('Nothing found.'), findsOneWidget);
  });

  testWidgets('reports and rounds show who and when', (tester) async {
    await _show(
        tester,
        GuardReportsScreen(
            loadAll: () async => const [
                  GuardReport(reportId: 'r', words: 'The lock is broken', createdByName: 'Suresh', place: 'Back gate', canClose: true)
                ]));
    expect(find.text('The lock is broken'), findsOneWidget);
    expect(find.text('Mark as done'), findsOneWidget);

    await _show(
        tester,
        RoundsScreen(
            loadAll: () async => (
                  const <RoundPlace>[],
                  [GuardRound(roundId: 'r', guardName: 'Suresh', startedAt: DateTime(2027, 1, 4, 23), done: 1, total: 2)]
                )));
    expect(find.text('Suresh'), findsOneWidget);
    expect(find.text('1 of 2'), findsOneWidget);
  });

  test('a delivery is too long inside after an hour, a resident vehicle never', () {
    final now = DateTime(2027, 1, 4, 12);
    GateEntry inside(String kind, int minutes) => GateEntry(
        entryId: 'e', number: '', kind: kind, visitorName: '', status: 'INSIDE', enteredAt: now.subtract(Duration(minutes: minutes)));
    expect(inside('DELIVERY', 59).tooLong(now), isFalse);
    expect(inside('DELIVERY', 61).tooLong(now), isTrue);
    expect(inside('SERVICE', 200).tooLong(now), isFalse);
    expect(inside('RESIDENT', 6000).tooLong(now), isFalse);
  });
}

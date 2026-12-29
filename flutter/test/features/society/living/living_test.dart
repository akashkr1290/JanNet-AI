import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/push/push_messages.dart';
import 'package:jannet_ai/features/society/gate/gate_api.dart';
import 'package:jannet_ai/features/society/gate/resident_visitors_screen.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_api.dart';
import 'package:jannet_ai/features/society/household/flat_activity_screen.dart';
import 'package:jannet_ai/features/society/household/household_api.dart';
import 'package:jannet_ai/features/society/living/amenities_screen.dart';
import 'package:jannet_ai/features/society/living/contacts_screen.dart';
import 'package:jannet_ai/features/society/living/expected_delivery_screen.dart';
import 'package:jannet_ai/features/society/living/living_api.dart';
import 'package:jannet_ai/features/society/living/moves_screen.dart';
import 'package:jannet_ai/features/society/society_api.dart';
import 'package:jannet_ai/features/society/workforce/daily_help_detail_screen.dart';
import 'package:jannet_ai/features/society/workforce/workforce_api.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget screen) async {
    tester.view.physicalSize = const Size(900, 3000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pump();
    await tester.pump();
  }

  Home home({bool codes = true, bool pay = true}) => Home(
        unitId: 'u1',
        unitLabel: 'A-103',
        role: SocietyRole.owner,
        rights: HomeRights(admit: true, makeCodes: codes, manageHelp: true, pay: pay),
      );

  test('hours are shown the Indian way', () {
    expect(hoursLabel(10, 12), '10 AM - 12 PM');
    expect(hoursLabel(0, 24), '12 AM - 12 AM');
  });

  test('phone messages need all four values of the Firebase project', () {
    expect(PushMessages.values('{"appId":"a","apiKey":"b","projectId":"c","senderId":"1"}'), hasLength(4));
    expect(PushMessages.values('{"appId":"a","apiKey":"b","projectId":"c"}'), isNull);
    expect(PushMessages.values('[]'), isNull);
  });

  test('a move and a regular code are read from the server answer', () {
    final m = MoveRequest.fromJson({
      'moveId': 'm1', 'unitLabel': 'A-103', 'direction': 'OUT', 'moveOn': '2027-01-31', 'dayPart': 'MORNING',
      'status': 'APPROVED', 'canCancel': true,
    });
    expect((m.title, m.statusLabel, m.moveOn, m.canCancel), ('Moving out', 'Approved', DateTime(2027, 1, 31), true));
    expect(VisitorPass.fromJson({'passId': 'p', 'regular': true}).regular, isTrue);
    expect(VisitorPass.fromJson({'passId': 'p'}).regular, isFalse);
  });

  testWidgets('contacts of the society come first, then the emergency numbers', (tester) async {
    await show(
        tester,
        ContactsScreen(
            load: () async => const [SocietyContact(contactId: 'c1', name: 'Main gate', phone: '01204123456')]));
    expect(find.text('Main gate'), findsOneWidget);
    expect(find.text('112'), findsOneWidget);
    expect(find.text('Add a contact'), findsNothing, reason: 'only the Society Admin adds');
  });

  testWidgets('a delivery needs a company; without the right there is no form', (tester) async {
    await show(tester, ExpectedDeliveryScreen(loadAll: () async => ([home()], <ExpectedDelivery>[])));
    await tester.tap(find.text('Tell the guard'));
    await tester.pump();
    expect(find.text('Write the company, for example Swiggy'), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await show(tester, ExpectedDeliveryScreen(loadAll: () async => ([home(codes: false)], <ExpectedDelivery>[])));
    expect(find.text('Tell the guard'), findsNothing);
  });

  testWidgets('only a free time can be booked, and a price needs the right to pay', (tester) async {
    const hall = Amenity(amenityId: 'a1', name: 'Community hall', price: 500, slotHours: 2);
    const slots = [
      AmenitySlot(startHour: 10, endHour: 12, state: 'TAKEN'),
      AmenitySlot(startHour: 12, endHour: 14, state: 'FREE'),
    ];
    await show(tester, AmenityDayScreen(amenity: hall, loadDay: (_) async => ([home()], slots)));
    await tester.tap(find.text('10 AM - 12 PM'));
    await tester.pump();
    expect(find.text('Choose a free time'), findsOneWidget);
    await tester.tap(find.text('12 PM - 2 PM'));
    await tester.pump();
    expect(find.text('Book 12 PM - 2 PM'), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await show(tester, AmenityDayScreen(amenity: hall, loadDay: (_) async => ([home(pay: false)], slots)));
    expect(find.text('Choose a free time'), findsNothing);
  });

  testWidgets('a waiting move can be cancelled by the person and decided by the admin', (tester) async {
    MoveRequest move({bool cancel = false, bool decide = false}) => MoveRequest(
        moveId: 'm1',
        unitLabel: 'A-103',
        out: true,
        moveOn: DateTime(2027, 1, 31),
        dayPart: 'MORNING',
        status: 'WAITING',
        canCancel: cancel,
        canDecide: decide);
    await show(tester, MovesScreen(loadAll: () async => ([home()], [move(cancel: true)])));
    expect(find.text('Cancel request'), findsOneWidget);
    expect(find.text('Approve'), findsNothing);
    expect(find.text('New request'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    await show(tester, MovesScreen(loadAll: () async => (<Home>[], [move(decide: true)])));
    expect(find.text('Approve'), findsOneWidget);
    expect(find.text('New request'), findsNothing);
  });

  testWidgets('without the right the visitor card has no buttons', (tester) async {
    const entry = GateEntry(entryId: 'e', number: 'GE-1', kind: 'GUEST', visitorName: 'Meera', status: 'WAITING');
    await show(tester, Scaffold(body: VisitorAtGateCard(entry: entry, onAnswered: () {})));
    expect(find.text('Let in'), findsNothing);
    expect(find.text('Deny'), findsNothing);
    expect(find.textContaining('not allowed to answer the gate'), findsOneWidget);
  });

  testWidgets('the pay of the month is the days times the pay for one day', (tester) async {
    const helper = DailyHelper(
        helperId: 'h1',
        name: 'Sunita',
        kind: 'MAID',
        flats: [HelperFlat(unitId: 'u1', unitLabel: 'A-103', dayRate: 150)]);
    Future<HelperAttendance> month(String key) async =>
        HelperAttendance(helperId: 'h1', name: 'Sunita', kind: 'MAID', month: key, daysPresent: 20);
    await show(tester, DailyHelpDetailScreen(helper: helper, manages: const {'u1'}, load: month));
    expect(find.textContaining('3,000'), findsOneWidget);
    expect(find.text('Remove from A-103'), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await show(tester, DailyHelpDetailScreen(helper: helper, load: month));
    expect(find.textContaining('3,000'), findsNothing);
    expect(find.text('Remove from A-103'), findsNothing);
  });

  testWidgets('the owner sees the repairs of a rented flat', (tester) async {
    await show(
        tester, Scaffold(body: FlatRepairs(unitId: 'u1', load: (_) async => const <ComplaintSummary>[])));
    expect(find.text('No repairs in the last 12 months.'), findsOneWidget);
  });
}

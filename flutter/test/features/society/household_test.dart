import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/billing/billing_api.dart';
import 'package:jannet_ai/features/society/household/add_person_screen.dart';
import 'package:jannet_ai/features/society/household/flat_activity_screen.dart';
import 'package:jannet_ai/features/society/household/household_api.dart';
import 'package:jannet_ai/features/society/household/household_widgets.dart';
import 'package:jannet_ai/features/society/household/resident_home.dart';
import 'package:jannet_ai/features/society/invitation_api.dart';
import 'package:jannet_ai/features/society/society_api.dart';
import 'package:jannet_ai/features/society/workforce/workforce_api.dart';

void main() {
  const all = HomeRights(admit: true, makeCodes: true, manageHelp: true, pay: true);

  Future<void> show(WidgetTester tester, Widget screen) async {
    tester.view.physicalSize = const Size(400, 2400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: screen)));
    await tester.pump();
    await tester.pump();
  }

  // askedAtGate stays false here: the gate banner would call the server.
  Home home(String role, {HomeRights rights = all, bool rentedOut = false, String? familyOf}) => Home(
        unitId: 'u1',
        unitLabel: 'A-103',
        role: role,
        familyOf: familyOf,
        rights: rights,
        rentedOut: rentedOut,
        hasTenant: rentedOut,
        askedAtGate: false,
        people: const [HomePerson(membershipId: 'm1', fullName: 'Asha Rao', role: SocietyRole.owner)],
      );

  const bill = Bill(billId: 'b1', period: '2026-12', unitLabel: 'A-103', amount: 2500, status: BillStatus.due);

  test('a flat is read from the server answer', () {
    final h = Home.fromJson({
      'unitId': 'u1',
      'unitLabel': 'A-103',
      'role': 'FAMILY',
      'familyOf': 'TENANT',
      'rentedOut': true,
      'rights': {'admit': true, 'pay': false},
      'mayInvite': <String>[],
      'people': [
        {'membershipId': 'm4', 'fullName': 'Dev', 'role': 'TENANT', 'stayUntil': '2027-06-30', 'rights': null},
      ],
    });
    expect(h.atHome, isTrue, reason: 'the family of the tenant lives there');
    expect(h.rights.admit, isTrue);
    expect(h.rights.pay, isFalse);
    expect(h.people.single.stayUntil, DateTime(2027, 6, 30));
    expect(h.people.single.rights, isNull);
    final rented = home(SocietyRole.owner, rentedOut: true);
    expect((rented.atHome, rented.mayWatch), (false, true));
    expect(home(SocietyRole.owner).atHome, isTrue);
    expect(home(SocietyRole.tenant).atHome, isFalse, reason: 'the owner lives there and decides');
    expect(home(SocietyRole.family, familyOf: 'OWNER', rentedOut: true).mayWatch, isFalse);
    expect(initials('Ravi Kumar Tiwari'), 'RT');
    expect(initials(' '), '?');
  });

  testWidgets('an owner can pay; a family member without the right sees the bill only', (tester) async {
    await show(
      tester,
      ResidentHome(
        onOpenTab: (_) {},
        load: () async => ResidentHomeData(
          homes: [home(SocietyRole.owner)],
          bills: const [MyBill(bill: bill)],
          helpers: const [DailyHelper(helperId: 'h1', name: 'Sunita', kind: 'MAID', inside: true)],
          entries: const [],
        ),
      ),
    );
    expect(find.text('Pay now'), findsOneWidget);
    expect(find.text('Pay bill'), findsOneWidget);
    expect(find.text('Sunita'), findsOneWidget);
    expect(find.text('Inside'), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await show(
      tester,
      ResidentHome(
        onOpenTab: (_) {},
        load: () async => ResidentHomeData(
          homes: [home(SocietyRole.family, familyOf: 'OWNER', rights: const HomeRights(admit: true))],
          bills: const [MyBill(bill: bill, mayPay: false)],
        ),
      ),
    );
    expect(find.text('Pay now'), findsNothing);
    expect(find.text('See bills'), findsOneWidget);
    expect(find.text('Let in a guest'), findsNothing);
    expect(find.text('Gate pass'), findsNothing);
    expect(find.text('Not allowed'), findsNWidgets(3));
  });

  testWidgets('the owner of a rented flat can look at the activity but manage nothing', (tester) async {
    final opened = <String>[];
    await show(
      tester,
      ResidentHome(
        onOpenTab: opened.add,
        load: () async => ResidentHomeData(
            homes: [home(SocietyRole.owner, rentedOut: true)], helpers: const [], entries: const [], requests: 2),
      ),
    );
    expect(find.text('See the activity'), findsOneWidget);
    expect(find.text('Daily help'), findsNothing);
    expect(find.text('Vehicles'), findsNothing);
    expect(find.text('Let in a guest'), findsNothing);
    expect(find.text('AT THE GATE TODAY'), findsNothing);
    await tester.tap(find.text('2 people want to join'));
    expect(opened, ['My flat']);
  });

  testWidgets('the activity shows visitors, daily help and vehicles without any button to change them', (tester) async {
    final asked = <int>[];
    final activity = FlatActivity.fromJson({
      'visitors': [
        {
          'entryId': 'e1', 'kind': 'GUEST', 'visitorName': 'Ravi', 'guestCount': 2, 'vehicle': 'UP 32 AB 1234',
          'status': 'LEFT', 'decidedByName': 'Dev', 'createdAt': '2026-12-27T08:00:00',
          'enteredAt': '2026-12-27T08:01:00', 'exitedAt': '2026-12-27T09:00:00',
        },
      ],
      'helpers': [
        {'name': 'Sunita', 'kind': 'MAID', 'inside': true, 'lastInAt': '2026-12-27T08:00:00'},
      ],
      'vehicles': [
        {'display': 'UP 32 CD 9999', 'vehicleType': 'CAR'},
      ],
    });
    await show(
      tester,
      FlatActivityScreen(
        home: home(SocietyRole.owner, rentedOut: true),
        embedded: true,
        load: (unitId, days) async {
          asked.add(days);
          return activity;
        },
      ),
    );
    expect(find.text('Ravi + 1'), findsOneWidget);
    expect(find.textContaining('UP 32 AB 1234'), findsOneWidget);
    expect(find.text('Decided by Dev'), findsOneWidget);
    expect(find.text('Sunita'), findsOneWidget);
    expect(find.text('UP 32 CD 9999'), findsOneWidget);
    expect(find.byType(FilledButton), findsNothing);
    expect(find.byType(IconButton), findsNothing);
    await tester.tap(find.text('30 days'));
    await tester.pump();
    await tester.pump();
    expect(asked, [7, 30]);
  });

  testWidgets('a tenant is invited with the last day of the agreement', (tester) async {
    (String, DateTime?)? sent;
    const flat = Home(
        unitId: 'u1',
        unitLabel: 'A-103',
        role: SocietyRole.owner,
        mayInvite: [SocietyRole.coOwner, SocietyRole.tenant, SocietyRole.family]);
    await show(
      tester,
      AddPersonScreen(
        home: flat,
        onInvite: ({required unitId, required role, required mobileNumber, stayUntil}) async {
          sent = (role, stayUntil);
          return const StaffInvitation(
              invitationId: 'i', role: SocietyRole.tenant, mobileLast4: '3210', link: 'https://web.example/#/join/X');
        },
      ),
    );
    expect(find.text('Co-owner'), findsOneWidget);
    await tester.tap(find.text('Tenant'));
    await tester.pump();
    await tester.enterText(find.byType(TextField).first, '9876543210');
    await tester.tap(find.text('Create invitation link'));
    await tester.pump();
    await tester.pump();
    expect(sent?.$1, SocietyRole.tenant);
    expect(sent?.$2, isNotNull);
    expect(find.text('Link ready for ******3210'), findsOneWidget);
  });
}

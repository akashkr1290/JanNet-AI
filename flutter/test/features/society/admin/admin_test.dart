import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/admin/admin_api.dart';
import 'package:jannet_ai/features/society/admin/admin_home.dart';
import 'package:jannet_ai/features/society/admin/people_flats_screen.dart';
import 'package:jannet_ai/features/society/admin_societies_screen.dart';
import 'package:jannet_ai/features/society/audit/society_audit_screen.dart';
import 'package:jannet_ai/features/society/living/amenities_screen.dart';
import 'package:jannet_ai/features/society/living/facility_form_screen.dart';
import 'package:jannet_ai/features/society/living/facility_kinds.dart';
import 'package:jannet_ai/features/society/living/living_api.dart';
import 'package:jannet_ai/features/society/society_api.dart';
import 'package:jannet_ai/features/society/society_members_screen.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget screen) async {
    tester.view.physicalSize = const Size(900, 3000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: screen)));
    await tester.pump();
    await tester.pump();
  }

  const flats = [
    FlatInfo(
        unitId: 'u1',
        label: 'A-101',
        people: [FlatPerson(name: 'Meera Rao', role: SocietyRole.owner)],
        vehicles: ['UP32AB1234'],
        due: 2500,
        lateBills: 1),
    FlatInfo(unitId: 'u2', label: 'A-102', rentedOut: true, people: [FlatPerson(name: 'Ravi', role: SocietyRole.tenant)]),
    FlatInfo(unitId: 'u3', label: 'B-201'),
  ];

  testWidgets('the admin home shows only what waits and opens the right tab', (tester) async {
    final opened = <String>[];
    await show(
        tester,
        AdminHome(
          onOpenTab: opened.add,
          load: () async => const AdminToday(
              joinRequests: 3,
              joinRequestsWithProof: 2,
              paymentsToCheck: 4,
              bills: BillsNow(period: '2026-12', sent: 120, paid: 102, received: 255000, stillDue: 45000, stillDueCount: 18)),
        ));
    expect(find.text('People want to join'), findsOneWidget);
    expect(find.text('2 with proof'), findsOneWidget);
    expect(find.text('Bookings to approve'), findsNothing);
    expect(find.text('102 of 120 paid'), findsOneWidget);
    await tester.tap(find.text('Payments to check'));
    expect(opened, ['Money']);

    await tester.pumpWidget(const SizedBox());
    await show(tester, AdminHome(onOpenTab: opened.add, load: () async => const AdminToday()));
    expect(find.text('Nothing waits for you.'), findsOneWidget);
    expect(find.text('Set up bills'), findsOneWidget);
  });

  testWidgets('flats are found by name, number and vehicle', (tester) async {
    await show(tester, PeopleFlatsScreen(load: () async => flats));
    expect(find.text('B-201'), findsOneWidget);
    await tester.enterText(find.byType(TextField), 'meera');
    await tester.pump();
    expect(find.text('A-101'), findsOneWidget);
    expect(find.text('A-102'), findsNothing);
    await tester.enterText(find.byType(TextField), 'up32 ab 1234');
    await tester.pump();
    expect(find.text('A-101'), findsOneWidget);
    await tester.enterText(find.byType(TextField), '');
    await tester.tap(find.text('Rented out').first);
    await tester.pump();
    expect(find.text('A-102'), findsOneWidget);
    expect(find.text('B-201'), findsNothing);
  });

  testWidgets('the page of a flat has people, vehicles and repairs', (tester) async {
    await show(
        tester,
        FlatDetailScreen(
          unitId: 'u1',
          label: 'A-101',
          loadPage: () async => const FlatPage(
              flat: FlatInfo(
                  unitId: 'u1',
                  label: 'A-101',
                  people: [FlatPerson(name: 'Meera Rao', role: SocietyRole.owner, phone: '9876543210')],
                  vehicles: ['UP32AB1234']),
              repairs: [FlatRepair(complaintId: 'c', text: 'Kitchen tap')]),
        ));
    expect(find.text('Call'), findsOneWidget);
    expect(find.text('UP32AB1234'), findsOneWidget);
    expect(find.text('Kitchen tap'), findsOneWidget);
  });

  testWidgets('members can be searched', (tester) async {
    await show(
        tester,
        SocietyMembersScreen(
          requests: false,
          embedded: true,
          load: (_) async => const [
            MemberInfo(membershipId: 'm1', fullName: 'Meera Rao', role: SocietyRole.owner, status: 'APPROVED', unitLabel: 'A-101'),
            MemberInfo(membershipId: 'm2', fullName: 'Ravi', role: SocietyRole.guard, status: 'APPROVED'),
          ],
        ));
    expect(find.text('Ravi'), findsOneWidget);
    await tester.enterText(find.byType(TextField), 'a-101');
    await tester.pump();
    expect(find.text('Ravi'), findsNothing);
    expect(find.text('Meera Rao'), findsOneWidget);
  });

  testWidgets('a waiting booking has two buttons for the admin and none for the flat', (tester) async {
    AmenityBooking booking(bool decide) => AmenityBooking(
        bookingId: 'b1',
        amenityName: 'Community hall',
        day: DateTime(2027, 1, 4),
        startHour: 18,
        endHour: 22,
        unitLabel: 'A-103',
        waiting: true,
        lateBills: decide,
        guests: 60,
        canCancel: true,
        canDecide: decide);
    await show(tester, AmenitiesScreen(admin: true, loadAll: () async => (<Amenity>[], [booking(true)])));
    expect(find.text('Approve'), findsOneWidget);
    expect(find.text('This flat has a late bill.'), findsOneWidget);
    expect(find.text('Add a facility'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    await show(tester, AmenitiesScreen(admin: false, loadAll: () async => (<Amenity>[], [booking(false)])));
    expect(find.text('Approve'), findsNothing);
    expect(find.textContaining('Waits for the Society Admin'), findsOneWidget);
    expect(find.text('Add a facility'), findsNothing);
  });

  testWidgets('a facility is checked before it is saved', (tester) async {
    final saved = <Amenity>[];
    final hall = FacilityKind.of('HALL').start;
    await show(
        tester,
        FacilityFormScreen(
            facility: Amenity(amenityId: '', name: '', kind: 'HALL', slotHours: hall.slotHours, monthLimit: 2),
            save: (a) async => saved.add(a)));
    await tester.ensureVisible(find.text('Save'));
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('Enter the name'), findsOneWidget);
    await tester.enterText(find.widgetWithText(TextField, 'Name'), 'Community hall');
    await tester.enterText(find.widgetWithText(TextField, 'Price'), '1500');
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(saved.single.toJson(),
        containsPair('price', 1500));
    expect(saved.single.toJson(), containsPair('monthLimit', 2));
    expect(saved.single.toJson().containsKey('maxPeople'), isFalse);
  });

  testWidgets('a gym shows its hours and no times to book', (tester) async {
    await show(
        tester,
        AmenityDayScreen(
            admin: false,
            amenity: Amenity(
                amenityId: 'g',
                name: 'Gym',
                kind: 'GYM',
                bookable: false,
                closures: [
                  FacilityClosure(closureId: 'c', fromDay: DateTime(2027, 1, 2), toDay: DateTime(2027, 1, 2), reason: 'Cleaning'),
                ])));
    expect(find.textContaining('No booking needed.'), findsOneWidget);
    expect(find.text('Closed 2/1/2027: Cleaning'), findsOneWidget);
    expect(find.byType(FilledButton), findsNothing);
  });

  testWidgets('removing a society admin on the platform needs two taps', (tester) async {
    await show(
        tester,
        SocietyAdminsDialog(
            society: const SocietyInfo(societyId: 's', name: 'Green Park', slug: 'gp', status: 'ACTIVE'),
            load: () async => [('m1', 'Asha')]));
    await tester.tap(find.text('Remove'));
    await tester.pump();
    expect(find.text('Yes, remove'), findsOneWidget);
  });

  test('every change has words, also one the app does not know', () {
    expect(AuditEntry.actionLabel('MOVE_APPROVED'), 'Moving approved');
    expect(AuditEntry.actionLabel('SOMETHING_NEW'), 'Something new');
    expect(FacilityKind.of('NEW_KIND').code, 'OTHER');
  });
}

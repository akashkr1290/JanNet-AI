import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/admin/admin_api.dart';
import 'package:jannet_ai/features/society/billing/bill_actions.dart';
import 'package:jannet_ai/features/society/billing/billing_api.dart';
import 'package:jannet_ai/features/society/billing/budget_screen.dart';
import 'package:jannet_ai/features/society/billing/dues_screen.dart';
import 'package:jannet_ai/features/society/billing/extra_charge_screen.dart';
import 'package:jannet_ai/features/society/billing/ledger_view.dart';
import 'package:jannet_ai/features/society/living/booking_money_screen.dart';
import 'package:jannet_ai/features/society/living/living_api.dart';
import 'package:jannet_ai/features/society/staff/staff_pay_api.dart';
import 'package:jannet_ai/features/society/staff/staff_pay_screen.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget screen) async {
    tester.view.physicalSize = const Size(430, 2600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pumpAndSettle();
  }

  const partPaid =
      Bill(billId: 'b1', period: '2026-12', unitLabel: 'A-101', amount: 2500, status: BillStatus.due, paidPart: 1000);

  test('a part payment leaves the rest due, and an extra charge has its own name', () {
    expect(partPaid.total, 1500);
    expect(partPaid.name, 'December 2026');
    final charge = Bill.fromJson({
      'billId': 'b2', 'period': '2026-12', 'unitLabel': 'A-101', 'amount': 300, 'total': 300, 'status': 'DUE', //
      'title': 'Lost gate card', 'paidPart': 0,
    });
    expect(charge.name, 'Lost gate card');
  });

  testWidgets('a bill that is paid in parts shows what came and cannot be cancelled', (tester) async {
    await show(tester, const Scaffold(body: BillActionsSheet(bill: partPaid)));
    expect(find.text('Already paid'), findsOneWidget);
    expect(find.text('- ₹1,000'), findsOneWidget);
    expect(find.text('₹1,500'), findsOneWidget);
    expect(find.text('Payments of this bill'), findsOneWidget);
    expect(find.text('Cancel this bill'), findsNothing);
  });

  testWidgets('only the newest payment can be taken back', (tester) async {
    await show(
      tester,
      BillPaymentsScreen(
        bill: partPaid,
        loadAll: () async => const [
          BillPayment(paymentId: 'p3', amount: 500, method: 'UPI', status: 'REFUSED'),
          BillPayment(paymentId: 'p2', amount: 600, method: 'CASH', part: true),
          BillPayment(paymentId: 'p1', amount: 400, method: 'CASH', part: true),
        ],
      ),
    );
    expect(find.text('Take back'), findsOneWidget);
    expect(find.text('Part payment'), findsNWidgets(2));
  });

  testWidgets('unpaid bills of all months open by flat and can be narrowed to the late ones', (tester) async {
    await show(
      tester,
      DuesScreen(
        loadAll: () async => const Dues(total: 4000, notLate: 1000, upTo90: 3000, flats: [
          FlatDues(unitId: 'u1', unitLabel: 'A-101', total: 3000, daysLate: 40, bills: [
            Bill(billId: 'b1', period: '2026-11', unitLabel: 'A-101', amount: 2700, status: BillStatus.due, late: true),
            Bill(billId: 'b2', period: '2026-12', unitLabel: 'A-101', amount: 300, status: BillStatus.due, title: 'Card'),
          ]),
          FlatDues(unitId: 'u2', unitLabel: 'A-102', total: 1000),
        ]),
      ),
    );
    expect(find.text('A-101, ₹3,000'), findsOneWidget);
    expect(find.text('31 to 90 days late'), findsOneWidget);
    expect(find.text('November 2026'), findsNothing);
    await tester.tap(find.byTooltip('Show the bills').first);
    await tester.pump();
    expect(find.text('November 2026'), findsOneWidget);
    expect(find.text('Card'), findsOneWidget);
    await tester.tap(find.text('Late over 30 days'));
    await tester.pump();
    expect(find.text('A-102, ₹1,000'), findsNothing);
  });

  testWidgets('an extra charge goes to the chosen flats after a last question', (tester) async {
    final sent = <(String, int, List<String>?)>[];
    // Opened from another page, because it closes itself when the bills are sent.
    final screen = ExtraChargeScreen(
      loadAll: () async => const [
        FlatInfo(unitId: 'u1', label: 'A-101', blockName: 'Tower A'),
        FlatInfo(unitId: 'u2', label: 'A-102', blockName: 'Tower A'),
        FlatInfo(unitId: 'u3', label: 'B-101', blockName: 'Tower B'),
      ],
      send: (title, amount, dueOn, units) async {
        sent.add((title, amount, units));
        return units!.length;
      },
    );
    await show(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen)),
          child: const Text('Open'),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Send bills'));
    await tester.pump();
    expect(find.text('Write what the charge is for'), findsOneWidget);
    await tester.enterText(find.byType(TextField).at(0), 'Painting');
    await tester.enterText(find.byType(TextField).at(1), '300');
    await tester.tap(find.text('Choose flats'));
    await tester.pump();
    await tester.tap(find.text('Send bills'));
    await tester.pump();
    expect(find.text('Choose at least one flat'), findsOneWidget);
    await tester.tap(find.text('Add all of Tower A'));
    await tester.pump();
    expect(find.text('2 chosen'), findsOneWidget);
    await tester.tap(find.text('Send bills'));
    await tester.pumpAndSettle();
    expect(find.textContaining('2 flats get a bill of ₹300 each'), findsOneWidget);
    expect(sent, isEmpty);
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('Send bills')));
    await tester.pumpAndSettle();
    expect(find.text('Open'), findsOneWidget);
    expect(sent.single.$1, 'Painting');
    expect(sent.single.$2, 300);
    expect(sent.single.$3, unorderedEquals(['u1', 'u2']));
  });

  testWidgets('the budget says how much is over the plan', (tester) async {
    await show(
      tester,
      BudgetScreen(
        loadYear: (_) async => const Budget(
            year: 2026, planned: 5000, spent: 6100, lines: [('LIFT', 5000, 6000), ('WATER', 0, 100)]),
      ),
    );
    expect(find.text('April 2026 - March 2027'), findsOneWidget);
    expect(find.text('₹1,000 more than planned (₹5,000)'), findsOneWidget);
    expect(find.text('Nothing planned. Tap to plan.'), findsOneWidget);
  });

  testWidgets('booking money has the right buttons for each state', (tester) async {
    BookingMoney booking(String id, String state) => BookingMoney(
        bookingId: id, amenityName: 'Hall', day: DateTime(2027, 1, 4), startHour: 18, endHour: 22, unitLabel: id,
        price: 1500, deposit: 2000, state: state, toGiveBack: 2000);
    await show(
      tester,
      BookingMoneyScreen(
        loadAll: () async =>
            [booking('A-101', 'UNPAID'), booking('A-102', 'PAID'), booking('A-103', 'GIVE_BACK')],
      ),
    );
    expect(find.text('Mark as paid'), findsOneWidget);
    expect(find.text('Paid by mistake'), findsOneWidget);
    expect(find.text('₹2,000 given back'), findsOneWidget);
    expect(find.text('Keep a part'), findsOneWidget);
    await tester.tap(find.text('Keep a part'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).first, '2001');
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('This is more than was paid'), findsOneWidget);
  });

  testWidgets('the salary is counted from the days and can be changed before it is paid', (tester) async {
    const raju = StaffPay(
        staffId: 20, name: 'Raju', role: 'GUARD', workedDays: [3, 5], monthlyPay: 13000, baseDays: 26, days: 2, amount: 1000);
    const imran = StaffPay(staffId: 21, name: 'Imran', role: 'WORKER');
    final paid = <Map<int, int>>[];
    await show(
      tester,
      StaffPayScreen(
        loadMonth: (p) async => StaffMonth(period: p, staff: const [raju, imran]),
        pay: (period, days) async => paid.add(days),
      ),
    );
    expect(find.text('On duty on: 3, 5'), findsOneWidget);
    await tester.tap(find.text('Salary'));
    await tester.pump();
    expect(find.text('The pay is not entered yet.'), findsOneWidget);
    expect(find.text('Mark 1 as paid, ₹1,000'), findsOneWidget);
    await tester.tap(find.text('Change the days'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), '4');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mark 1 as paid, ₹2,000'));
    await tester.pumpAndSettle();
    expect(paid, isEmpty);
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('Mark as paid')));
    await tester.pumpAndSettle();
    expect(paid, [
      {20: 4}
    ]);
  });

  test('salaries are rounded like on the server', () {
    const s = StaffPay(staffId: 1, name: 'x', role: 'WORKER', monthlyPay: 10000, baseDays: 26);
    expect(s.amountFor(22), 8462);
    expect(s.amountFor(26), 10000);
  });

  testWidgets('the ledger keeps bills and other income apart', (tester) async {
    await show(
      tester,
      Scaffold(
        body: LedgerCard(
          ledger: Ledger.fromJson({
            'period': '2026-12', 'moneyIn': 14500, 'fromBills': 2500, 'moneyOut': 900, 'left': 13600, //
            'expenses': [
              {'expenseId': 'e', 'title': 'Service', 'amount': 900, 'spentOn': '2026-12-06', 'category': 'LIFT'},
            ],
            'otherIncome': [
              {'incomeId': 'i', 'title': 'Rent of the tower', 'amount': 12000, 'receivedOn': '2026-12-05'},
            ],
          }),
        ),
      ),
    );
    expect(find.text('+ ₹2,500'), findsOneWidget);
    expect(find.text('+ ₹12,000'), findsOneWidget);
    expect(find.text('Rent of the tower'), findsOneWidget);
    expect(find.text('6/12/2026  |  Lift'), findsOneWidget);
  });
}

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/society/billing/bill_actions.dart';
import 'package:jannet_ai/features/society/billing/bill_settings_screen.dart';
import 'package:jannet_ai/features/society/billing/billing_api.dart';
import 'package:jannet_ai/features/society/billing/billing_widgets.dart';
import 'package:jannet_ai/features/society/billing/ledger_view.dart';
import 'package:jannet_ai/features/society/billing/my_bills_screen.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget child) async {
    tester.view.physicalSize = const Size(390, 1800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SingleChildScrollView(child: child))));
  }

  Bill bill(String status, {int penalty = 0, bool late = false, String? refused}) => Bill(
        billId: 'b1', period: '2026-12', unitLabel: 'A-103', amount: 2500, penalty: penalty, status: status,
        late: late, dueOn: DateTime(2026, 12, 10), paymentId: 'p1', refuseReason: refused,
      );

  test('rupees are grouped the Indian way', () {
    expect([0, 950, 2550, 230000, 12345678, -1200].map(rupees),
        ['₹0', '₹950', '₹2,550', '₹2,30,000', '₹1,23,45,678', '- ₹1,200']);
  });

  test('months go over the end of a year', () {
    expect(shiftPeriod('2026-12', 1), '2027-01');
    expect(shiftPeriod('2026-01', -1), '2025-12');
    expect(monthLabel('2026-12'), 'December 2026');
  });

  test('a month and a bill of the server are read', () {
    final m = BillMonth.fromJson({
      'period': '2026-12', 'drafts': 0, 'billed': 300000, 'billedCount': 120, 'received': 230000,
      'receivedCount': 92, 'stillDue': 70000, 'stillDueCount': 28, 'suggestedDueOn': '2026-12-10',
      'bills': [
        {'billId': 'b', 'period': '2026-12', 'unitLabel': 'A-102', 'amount': 2500, 'penalty': 50, 'total': 2550,
          'status': 'DUE', 'late': true, 'dueOn': '2026-12-10'},
      ],
    });
    expect(m.suggestedDueOn, DateTime(2026, 12, 10));
    expect(m.bills.single.total, 2550);
    expect(BillStatus.label(m.bills.single), 'Late');
    expect(BillStatus.label(bill(BillStatus.due)), 'Not paid yet');
  });

  testWidgets('a resident sees the penalty and sends a 12-digit UTR number', (tester) async {
    final sent = <String>[];
    await show(
      tester,
      OpenBillCard(
        mine: MyBill(bill: bill(BillStatus.due, penalty: 50, late: true), upiId: 'greenpark@sbi', upiLink: 'upi://pay'),
        onPaid: (utr, paidOn) async {
          sent.add(utr);
          throw ApiException(status: 409, error: 'CONFLICT', message: 'Already used');
        },
      ),
    );
    expect(find.text('₹2,550'), findsOneWidget);
    expect(find.text('Late'), findsOneWidget);
    expect(find.text('Pay with a UPI app'), findsOneWidget);
    expect(find.text('UPI ID: greenpark@sbi'), findsOneWidget);

    await tester.enterText(find.byType(TextField), '61234');
    await tester.tap(find.text('Send for confirmation'));
    await tester.pump();
    expect(sent, isEmpty);
    expect(find.textContaining('12 digits'), findsOneWidget);

    await tester.enterText(find.byType(TextField), '612345678901');
    await tester.tap(find.text('Send for confirmation'));
    await tester.pump();
    await tester.pump();
    expect(sent, ['612345678901']);
    expect(find.text('Already used'), findsOneWidget);
  });

  testWidgets('a payment that is checked cannot be sent again', (tester) async {
    await show(tester, OpenBillCard(mine: MyBill(bill: bill(BillStatus.check)), onPaid: (utr, paidOn) async {}));
    expect(find.byType(TextField), findsNothing);
    expect(find.textContaining('The Society Admin checks your payment'), findsOneWidget);
  });

  testWidgets('without a UPI ID the card says so, and a refused payment shows the reason', (tester) async {
    await show(
      tester,
      OpenBillCard(
        mine: MyBill(bill: bill(BillStatus.due, refused: 'No such payment')),
        onPaid: (utr, paidOn) async {},
      ),
    );
    expect(find.text('Pay with a UPI app'), findsNothing);
    expect(find.textContaining('has not entered a UPI ID'), findsOneWidget);
    expect(find.textContaining('No such payment'), findsOneWidget);
  });

  testWidgets('each status has its own actions for the admin', (tester) async {
    const actions = {
      BillStatus.draft: ['Change amount'],
      BillStatus.due: ['Enter a payment', 'Remind', 'Cancel this bill'],
      BillStatus.check: ['The money is there, confirm', 'The money did not arrive'],
      BillStatus.paid: ['Confirmed by mistake'],
    };
    for (final MapEntry(key: status, value: labels) in actions.entries) {
      await show(tester, BillActionsSheet(key: ValueKey(status), bill: bill(status)));
      for (final label in actions.values.expand((l) => l)) {
        expect(find.text(label), labels.contains(label) ? findsOneWidget : findsNothing, reason: '$status: $label');
      }
      expect(find.text('Remove the penalty'), findsNothing);
    }
    await show(tester, BillActionsSheet(key: const ValueKey('late'), bill: bill(BillStatus.due, penalty: 50)));
    expect(find.text('Remove the penalty'), findsOneWidget);
  });

  testWidgets('a correction needs a reason', (tester) async {
    final reasons = <String>[];
    await show(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () => askReason(context,
              title: 'Title', message: 'Message', action: 'Do it', run: (r) async => reasons.add(r)),
          child: const Text('Open'),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Do it'));
    await tester.pump();
    expect(find.text('Write the reason'), findsOneWidget);
    await tester.enterText(find.byType(TextField), ' Wrong unit ');
    await tester.tap(find.text('Do it'));
    await tester.pumpAndSettle();
    expect(reasons, ['Wrong unit']);
    expect(find.byType(FormDialog), findsNothing);
  });

  testWidgets('settings show only the fields of the chosen penalty', (tester) async {
    final saved = <BillingSettings>[];
    await show(
      tester,
      BillSettingsForm(
        settings: const BillingSettings(unitAmount: 2500, upiId: 'greenpark@sbi'),
        onSave: (s) async => saved.add(s),
      ),
    );
    expect(find.byType(TextField), findsNWidgets(2)); // amount and UPI ID
    await tester.tap(find.text('Percent per month'));
    await tester.pump();
    await tester.enterText(find.byType(TextField).at(1), '9');
    await tester.tap(find.text('Save settings'));
    await tester.pump();
    expect(find.textContaining('between 0.01 and 5 percent'), findsOneWidget);
    await tester.enterText(find.byType(TextField).at(1), '1.75');
    await tester.tap(find.text('Save settings'));
    await tester.pump();
    await tester.pump();
    expect(saved.single.toJson(), {
      'autoCreate': false, 'createDay': 1, 'payByDay': 10, 'unitAmount': 2500, 'penaltyKind': 'PERCENT',
      'penaltyAmount': 0, 'penaltyPercent': 1.75, 'graceDays': 5, 'upiId': 'greenpark@sbi',
    });
  });

  testWidgets('the ledger shows totals and expenses', (tester) async {
    await show(
      tester,
      LedgerCard(
        ledger: Ledger.fromJson({
          'period': '2026-12', 'moneyIn': 230000, 'payments': 92, 'billsPaid': 92, 'billsSent': 120,
          'moneyOut': 142000, 'left': 88000,
          'expenses': [
            {'expenseId': 'e', 'title': 'Lift service', 'amount': 28000, 'spentOn': '2026-12-03', 'billAdded': true},
          ],
        }),
      ),
    );
    expect(find.text('₹88,000'), findsOneWidget);
    expect(find.text('- ₹28,000'), findsOneWidget);
    expect(find.text('3/12/2026  |  Bill added'), findsOneWidget);
    expect(find.text('92 of 120 bills of this month are paid'), findsOneWidget);
  });
}

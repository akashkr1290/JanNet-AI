import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../living/living_widgets.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// What the Society Admin can do with one bill. Returns a message when
/// something changed (empty for none to show), null when nothing did.
Future<String?> showBillActions(BuildContext context, Bill bill) => showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => BillActionsSheet(bill: bill),
    );

class BillActionsSheet extends StatefulWidget {
  final Bill bill;
  const BillActionsSheet({super.key, required this.bill});

  @override
  State<BillActionsSheet> createState() => _BillActionsSheetState();
}

class _BillActionsSheetState extends State<BillActionsSheet> {
  bool _busy = false;
  String? _error;

  Bill get _bill => widget.bill;

  Future<void> _do(Future<void> Function() work, String message) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
      if (mounted) Navigator.of(context).pop(message);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _close(bool done, String message) {
    if (done && mounted) Navigator.of(context).pop(message);
  }

  Future<void> _reason(String title, String message, String action, String done,
          Future<void> Function(String reason) run) async =>
      _close(await askReason(context, title: title, message: message, action: action, run: run), done);

  Future<void> _amount() async {
    final amount = TextEditingController(text: '${_bill.amount}');
    var everyMonth = false;
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Change amount',
        action: 'Save',
        fields: (context, refresh) => [
          TextField(
            controller: amount,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Amount'), prefixText: '₹ '),
          ),
          CheckboxListTile(
            contentPadding: EdgeInsets.zero,
            controlAffinity: ListTileControlAffinity.leading,
            title: const Text('Use this amount for this unit every month'),
            value: everyMonth,
            onChanged: (on) => refresh(() => everyMonth = on ?? false),
          ),
        ],
        onDone: () async {
          final value = int.tryParse(amount.text) ?? 0;
          if (value < 1) return 'Enter the amount in whole rupees';
          await BillingApi.instance.changeAmount(_bill.billId, value, everyMonth);
          return null;
        },
      ),
    );
    _close(done == true, 'Amount changed');
  }

  Future<void> _payments() async {
    final changed = await Navigator.of(context)
        .push<bool>(MaterialPageRoute(builder: (_) => BillPaymentsScreen(bill: _bill)));
    _close(changed == true, '');
  }

  Future<void> _enterPayment() async {
    final done = await showDialog<bool>(context: context, builder: (_) => EnterPaymentDialog(bill: _bill));
    _close(done == true, 'Payment entered');
  }

  Widget _button(IconData icon, String label, VoidCallback onTap, {bool danger = false}) => ListTile(
        enabled: !_busy,
        leading: Icon(icon, color: danger ? JanColors.error : JanColors.primary),
        title: Text(label, style: TextStyle(fontWeight: FontWeight.w600, color: danger ? JanColors.error : null)),
        onTap: onTap,
      );

  List<Widget> _actions() => switch (_bill.status) {
        BillStatus.draft => [_button(Icons.edit_outlined, 'Change amount', _amount)],
        BillStatus.due => [
            _button(Icons.payments_outlined, 'Enter a payment', _enterPayment),
            _button(Icons.notifications_active_outlined, 'Remind',
                () => _do(() => BillingApi.instance.remind(_bill.billId), 'Reminder sent')),
            if (_bill.paidPart > 0) _button(Icons.receipt_long_outlined, 'Payments of this bill', _payments),
            if (_bill.penalty > 0)
              _button(
                Icons.money_off_rounded,
                'Remove the penalty',
                () => _reason(
                  'Remove the penalty?',
                  'This bill gets no late penalty any more. The unit is told the reason.',
                  'Remove the penalty',
                  'Penalty removed',
                  (r) => BillingApi.instance.removePenalty(_bill.billId, r),
                ),
              ),
            if (_bill.paidPart == 0)
              _button(
              Icons.cancel_outlined,
              'Cancel this bill',
              () => _reason(
                'Cancel this bill?',
                'The unit no longer owes it and is told the reason. You can make a new bill for this month.',
                'Cancel this bill',
                'Bill cancelled',
                (r) => BillingApi.instance.cancel(_bill.billId, r),
              ),
              danger: true,
            ),
          ],
        BillStatus.check => [
            _button(Icons.check_circle_outline_rounded, 'The money is there, confirm',
                () => _do(() => BillingApi.instance.confirm(_bill.paymentId!), 'Payment confirmed')),
            _button(
              Icons.cancel_outlined,
              'The money did not arrive',
              () => _reason(
                'Money did not arrive?',
                'The bill is open again and the unit is told the reason.',
                'Do not confirm',
                'Payment not confirmed',
                (r) => BillingApi.instance.refuse(_bill.paymentId!, r),
              ),
              danger: true,
            ),
          ],
        BillStatus.paid => [
            _button(Icons.download_rounded, 'Receipt',
                () => openFile(context, () => BillingApi.instance.receipt(_bill.billId))),
            if (_bill.paidPart > 0) _button(Icons.receipt_long_outlined, 'Payments of this bill', _payments),
            _button(
              Icons.undo_rounded,
              'Confirmed by mistake',
              () => _reason(
                'Take the payment back?',
                'The bill is open again and the unit is told the reason.',
                'Take the payment back',
                'Payment taken back',
                (r) => BillingApi.instance.refuse(_bill.paymentId!, r),
              ),
              danger: true,
            ),
          ],
        _ => const [],
      };

  @override
  Widget build(BuildContext context) {
    final b = _bill;
    return SafeArea(
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text('${b.unitLabel}, ${b.name}',
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                ),
                BillChip(b),
              ],
            ),
            AmountLine(b.title ?? 'Maintenance', rupees(b.amount)),
            if (b.paidPart > 0 && b.status != BillStatus.paid) AmountLine('Already paid', rupees(-b.paidPart)),
            if (b.penalty > 0) AmountLine('Late penalty', rupees(b.penalty)),
            AmountLine('Total', rupees(b.total), strong: true),
            if (b.dueOn != null) AmountLine('Pay by', dayLabel(b.dueOn)),
            if (b.method != null)
              AmountLine('Paid with', [trs(PayMethod.label(b.method!)), if (b.reference != null) b.reference!].join(' ')),
            if (b.paidOn != null) AmountLine('Paid on', dayLabel(b.paidOn)),
            if (b.receiptNo != null) AmountLine('Receipt', b.receiptNo!),
            if (b.penaltyRemovedWhy != null)
              Text(trs('Penalty removed: {0}').replaceAll('{0}', b.penaltyRemovedWhy!),
                  style: TextStyle(color: JanColors.muted)),
            const Divider(),
            if (_error != null) ErrorText(_error!),
            Material(type: MaterialType.transparency, child: Column(children: _actions())),
          ],
        ),
      ),
    );
  }
}

/// Money that reached the society another way, or a UPI payment the resident
/// told the admin about.
class EnterPaymentDialog extends StatefulWidget {
  final Bill bill;
  const EnterPaymentDialog({super.key, required this.bill});

  @override
  State<EnterPaymentDialog> createState() => _EnterPaymentDialogState();
}

class _EnterPaymentDialogState extends State<EnterPaymentDialog> {
  final _reference = TextEditingController();
  late final _amount = TextEditingController(text: '${widget.bill.total}');
  String _method = 'CASH';
  DateTime _paidOn = todayDate();

  @override
  void dispose() {
    _reference.dispose();
    _amount.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final today = todayDate();
    final upi = _method == PayMethod.upi;
    return FormDialog(
      title: 'Enter a payment',
      action: 'Save payment',
      fields: (context, refresh) => [
        TextField(
          controller: _amount,
          keyboardType: TextInputType.number,
          inputFormatters: rupeeInput,
          decoration: InputDecoration(labelText: trs('Amount'), prefixText: '₹ '),
        ),
        const SizedBox(height: JanSpace.xs),
        Text(
            'Leave the amount as it is when everything was paid; the penalty is counted up to the day of the payment. With a smaller amount the rest stays due.',
            style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final m in PayMethod.all)
              ChoiceChip(
                label: Text(PayMethod.label(m)),
                selected: _method == m,
                onSelected: (_) => setState(() => _method = m),
              ),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
        TextField(
          controller: _reference,
          maxLength: upi ? 12 : 40,
          keyboardType: upi ? TextInputType.number : TextInputType.text,
          decoration: InputDecoration(labelText: trs(upi ? 'UTR number' : 'Number or note (optional)')),
        ),
        DayField(
          label: 'Paid on',
          value: _paidOn,
          first: today.subtract(const Duration(days: 90)),
          last: today,
          onChanged: (d) => setState(() => _paidOn = d),
        ),
      ],
      onDone: () async {
        final reference = _reference.text.trim();
        if (upi && !isUtr(reference)) return 'The UTR number has 12 digits. You find it in your UPI app';
        final amount = int.tryParse(_amount.text) ?? 0;
        if (amount < 1) return 'Enter the amount in whole rupees';
        await BillingApi.instance.enterPayment(widget.bill.billId, _method, reference, _paidOn,
            amount: amount == widget.bill.total ? null : amount);
        return null;
      },
    );
  }
}

/// Every payment of one bill, also the parts. Closes with true when one was
/// taken back.
class BillPaymentsScreen extends StatefulWidget {
  final Bill bill;
  final Future<List<BillPayment>> Function()? loadAll;
  const BillPaymentsScreen({super.key, required this.bill, this.loadAll});

  @override
  State<BillPaymentsScreen> createState() => _BillPaymentsScreenState();
}

class _BillPaymentsScreenState extends LivingState<BillPaymentsScreen, List<BillPayment>> {
  @override
  String get title => 'Payments of this bill';

  @override
  Future<List<BillPayment>> load() => widget.loadAll?.call() ?? BillingApi.instance.payments(widget.bill.billId);

  Future<void> _takeBack(BillPayment p) async {
    final navigator = Navigator.of(context);
    final done = await askReason(
      context,
      title: 'Take the payment back?',
      message: 'The bill is open again and the unit is told the reason.',
      action: 'Take the payment back',
      run: (r) => BillingApi.instance.refuse(p.paymentId, r),
    );
    if (done && navigator.mounted) navigator.pop(true);
  }

  @override
  List<Widget> rows(List<BillPayment> data) {
    // Only the newest one can be taken back.
    final newest = data.where((p) => p.confirmed).firstOrNull;
    return [
      Text('${widget.bill.unitLabel}, ${widget.bill.name}',
          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
      const SizedBox(height: JanSpace.sm),
      for (final p in data)
        LivingRow(
          icon: p.confirmed ? Icons.check_circle_outline_rounded : Icons.cancel_outlined,
          title: rupees(p.amount + p.penalty),
          lines: [
            [dayLabel(p.paidOn), trs(PayMethod.label(p.method)), if (p.reference != null) p.reference!].join('  |  '),
            if (p.part) trs('Part payment'),
            if (p.status == 'REFUSED') trs('Not confirmed or taken back'),
          ],
          trailing: identical(p, newest)
              ? TextButton(
                  onPressed: () => _takeBack(p), child: Text('Take back', style: TextStyle(color: JanColors.error)))
              : null,
        ),
    ];
  }
}

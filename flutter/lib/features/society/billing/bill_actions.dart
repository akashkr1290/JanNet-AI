import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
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
                  child: Text('${b.unitLabel}, ${monthLabel(b.period)}',
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                ),
                BillChip(b),
              ],
            ),
            AmountLine('Maintenance', rupees(b.amount)),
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
  String _method = 'CASH';
  DateTime _paidOn = todayDate();

  @override
  void dispose() {
    _reference.dispose();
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
        Text(trs('{0} pays the whole bill. The penalty is counted up to the day it was paid.')
            .replaceAll('{0}', widget.bill.unitLabel)),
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
        await BillingApi.instance.enterPayment(widget.bill.billId, _method, reference, _paidOn);
        return null;
      },
    );
  }
}

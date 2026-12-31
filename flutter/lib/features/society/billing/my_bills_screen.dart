import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';
import 'ledger_view.dart';

/// A resident's own maintenance bills: pay with any UPI app straight to the
/// society, enter the UTR number, and get the receipt after the Society Admin
/// confirmed the payment.
class MyBillsScreen extends StatefulWidget {
  const MyBillsScreen({super.key});

  @override
  State<MyBillsScreen> createState() => _MyBillsScreenState();
}

class _MyBillsScreenState extends State<MyBillsScreen> {
  late Future<List<MyBill>> _future = BillingApi.instance.mine();

  void _reload() => setState(() {
        _future = BillingApi.instance.mine();
      });

  Future<void> _pay(Bill bill, String utr, DateTime paidOn) async {
    await BillingApi.instance.pay(bill.billId, utr, paidOn);
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(const SnackBar(content: Text('Sent. The Society Admin checks the payment and confirms it.')));
    _reload();
  }

  @override
  Widget build(BuildContext context) => JanPage(
        title: 'My bills',
        maxWidth: 760,
        body: FutureBuilder<List<MyBill>>(
          future: _future,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
            if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
            bool done(MyBill b) => b.bill.status == BillStatus.paid || b.bill.status == BillStatus.cancelled;
            final open = snapshot.data!.where((b) => !done(b)).toList();
            final past = snapshot.data!.where(done).toList();
            return ListView(
              padding: const EdgeInsets.all(JanSpace.md),
              children: [
                if (open.isEmpty)
                  JanBanner(
                    tone: JanBannerTone.success,
                    message: past.isEmpty ? 'No bills yet.' : 'You have no open bills.',
                  ),
                for (final b in open)
                  Padding(
                    padding: const EdgeInsets.only(bottom: JanSpace.sm),
                    child: OpenBillCard(
                      key: ValueKey(b.bill.billId),
                      mine: b,
                      onPaid: (utr, paidOn) => _pay(b.bill, utr, paidOn),
                    ),
                  ),
                if (past.isNotEmpty) const JanSectionHeader(title: 'Past bills and receipts'),
                for (final b in past)
                  Padding(
                    padding: const EdgeInsets.only(bottom: JanSpace.xs),
                    child: JanCard(
                      child: Row(
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(b.bill.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                                Text(
                                  b.bill.cancelReason ??
                                      '${b.bill.unitLabel}  |  ${rupees(b.bill.total)}  |  ${dayLabel(b.bill.paidOn)}',
                                  style: TextStyle(color: JanColors.muted),
                                ),
                              ],
                            ),
                          ),
                          if (b.bill.status == BillStatus.paid)
                            TextButton.icon(
                              onPressed: () =>
                                  openFile(context, () => BillingApi.instance.receipt(b.bill.billId)),
                              icon: const Icon(Icons.download_rounded),
                              label: const Text('Receipt'),
                            )
                          else
                            BillChip(b.bill),
                        ],
                      ),
                    ),
                  ),
                const SizedBox(height: JanSpace.sm),
                Align(
                  alignment: Alignment.centerLeft,
                  child: TextButton.icon(
                    onPressed: () =>
                        Navigator.of(context).push(MaterialPageRoute(builder: (_) => const LedgerScreen())),
                    icon: const Icon(Icons.menu_book_outlined),
                    label: const Text('See the society ledger'),
                  ),
                ),
              ],
            );
          },
        ),
      );
}

/// One bill that is not finished: the amount, how to pay, and "I have paid".
class OpenBillCard extends StatefulWidget {
  final MyBill mine;
  final Future<void> Function(String utr, DateTime paidOn) onPaid;
  const OpenBillCard({super.key, required this.mine, required this.onPaid});

  @override
  State<OpenBillCard> createState() => _OpenBillCardState();
}

class _OpenBillCardState extends State<OpenBillCard> {
  final _utr = TextEditingController();
  DateTime _paidOn = todayDate();
  bool _sending = false;
  String? _error;

  @override
  void dispose() {
    _utr.dispose();
    super.dispose();
  }

  Future<void> _openUpi(String link) async {
    final messenger = ScaffoldMessenger.of(context);
    if (!await openExternal(Uri.parse(link))) {
      messenger.showSnackBar(
          const SnackBar(content: Text('No UPI app opened. Copy the UPI ID and pay from your UPI app.')));
    }
  }

  Future<void> _copy(String upiId) async {
    await Clipboard.setData(ClipboardData(text: upiId));
    if (mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('UPI ID copied')));
  }

  Future<void> _send() async {
    if (!isUtr(_utr.text)) {
      setState(() => _error = 'The UTR number has 12 digits. You find it in your UPI app');
      return;
    }
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await widget.onPaid(_utr.text, _paidOn);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final b = widget.mine.bill;
    final upiId = widget.mine.upiId;
    final link = widget.mine.upiLink;
    final today = todayDate();
    return JanCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(b.name, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
              ),
              BillChip(b),
            ],
          ),
          Text(
            [b.unitLabel, trs('Pay by {0}').replaceAll('{0}', dayLabel(b.dueOn))].join('  |  '),
            style: TextStyle(color: JanColors.muted),
          ),
          const SizedBox(height: JanSpace.xs),
          AmountLine(b.title ?? 'Maintenance', rupees(b.amount)),
          if (b.paidPart > 0) AmountLine('Already paid', rupees(-b.paidPart)),
          if (b.penalty > 0) AmountLine('Late penalty', rupees(b.penalty)),
          AmountLine('Total', rupees(b.total), strong: true),
          if (b.refuseReason != null) ...[
            const SizedBox(height: JanSpace.xs),
            JanBanner(
              tone: JanBannerTone.warning,
              message: trs('Your last payment was not confirmed: {0}').replaceAll('{0}', b.refuseReason!),
            ),
          ],
          const SizedBox(height: JanSpace.sm),
          if (b.status == BillStatus.check)
            const JanBanner(message: 'The Society Admin checks your payment. You get the receipt after that.')
          else if (!widget.mine.mayPay)
            const JanBanner(message: 'You can see the bills. The owner or tenant has not allowed you to pay them.')
          else ...[
            if (upiId == null)
              const JanBanner(message: 'Your society has not entered a UPI ID. Ask the Society Admin how to pay.')
            else ...[
              FilledButton.icon(
                onPressed: () => _openUpi(link!),
                icon: const Icon(Icons.account_balance_wallet_outlined),
                label: const Text('Pay with a UPI app'),
              ),
              Row(
                children: [
                  Expanded(child: Text('UPI ID: {0}'.replaceAll('{0}', upiId))),
                  TextButton.icon(
                    onPressed: () => _copy(upiId),
                    icon: const Icon(Icons.copy_rounded),
                    label: const Text('Copy'),
                  ),
                ],
              ),
              Text('The money goes straight to the account of the society. MyNivjan does not receive it.',
                  style: TextStyle(color: JanColors.muted)),
            ],
            const Divider(height: JanSpace.xl),
            const Text('Already paid?', style: TextStyle(fontWeight: FontWeight.w700)),
            const SizedBox(height: JanSpace.xs),
            TextField(
              controller: _utr,
              keyboardType: TextInputType.number,
              inputFormatters: utrInput,
              decoration: InputDecoration(
                labelText: trs('UTR number'),
                helperText: trs('12-digit number from your UPI app'),
              ),
            ),
            const SizedBox(height: JanSpace.sm),
            DayField(
              label: 'Paid on',
              value: _paidOn,
              first: today.subtract(const Duration(days: 90)),
              last: today,
              onChanged: (d) => setState(() => _paidOn = d),
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            const SizedBox(height: JanSpace.sm),
            OutlinedButton(
              onPressed: _sending ? null : _send,
              child: Text(_sending ? 'Sending...' : 'Send for confirmation'),
            ),
          ],
        ],
      ),
    );
  }
}

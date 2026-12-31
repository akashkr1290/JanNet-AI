import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// Society Admin: price and deposit of bookings. What is not paid, what is
/// paid, and what has to be given back.
class BookingMoneyScreen extends StatefulWidget {
  final Future<List<BookingMoney>> Function()? loadAll;
  const BookingMoneyScreen({super.key, this.loadAll});

  @override
  State<BookingMoneyScreen> createState() => _BookingMoneyScreenState();
}

class _BookingMoneyScreenState extends LivingState<BookingMoneyScreen, List<BookingMoney>> {
  @override
  String get title => 'Booking money';

  @override
  Future<List<BookingMoney>> load() => widget.loadAll?.call() ?? LivingApi.instance.bookingMoney();

  Future<void> _paid(BookingMoney b) async {
    var method = PayMethod.upi;
    var day = todayDate();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Money arrived?',
        action: 'Mark as paid',
        fields: (context, refresh) => [
          AmountLine(b.amenityName, rupees(b.price + b.deposit), strong: true),
          const SizedBox(height: JanSpace.xs),
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final m in PayMethod.all)
                ChoiceChip(
                  label: Text(PayMethod.label(m)),
                  selected: method == m,
                  onSelected: (_) => refresh(() => method = m),
                ),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          DayField(
            label: 'Paid on',
            value: day,
            first: todayDate().subtract(const Duration(days: 90)),
            last: todayDate(),
            onChanged: (d) => refresh(() => day = d),
          ),
        ],
        onDone: () async {
          await LivingApi.instance.bookingPaid(b.bookingId, method, day);
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _givenBack(BookingMoney b) async {
    final yes = await confirmAction(
      context,
      title: 'Given back?',
      message: trs('You gave {0} back to {1}. This cannot be changed later.')
          .replaceAll('{0}', rupees(b.toGiveBack))
          .replaceAll('{1}', b.unitLabel),
      action: 'Given back',
    );
    if (yes && mounted) await run(() => LivingApi.instance.settleBooking(b.bookingId), 'Saved. The flat is told.');
  }

  Future<void> _keep(BookingMoney b) async {
    final kept = TextEditingController();
    final reason = TextEditingController();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Keep a part',
        action: 'Save',
        fields: (context, refresh) => [
          Text(trs('{0} was paid. Give back what you do not keep. The flat sees the reason. This cannot be changed later.')
              .replaceAll('{0}', rupees(b.toGiveBack))),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: kept,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('The society keeps'), prefixText: '₹ '),
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(controller: reason, maxLength: 200, decoration: InputDecoration(labelText: trs('Reason'))),
        ],
        onDone: () async {
          final amount = int.tryParse(kept.text) ?? 0;
          if (amount < 1) return 'Enter the amount in whole rupees';
          if (amount > b.toGiveBack) return 'This is more than was paid';
          if (reason.text.trim().isEmpty) return 'Write the reason';
          await LivingApi.instance.settleBooking(b.bookingId, kept: amount, reason: reason.text.trim());
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Widget _card(BookingMoney b) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('${b.amenityName}, ${b.unitLabel}',
                  style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text('${dayLabel(b.day)}  |  ${hoursLabel(b.startHour, b.endHour)}'),
              Text(
                  [
                    if (b.price > 0) rupees(b.price),
                    if (b.deposit > 0) trs('{0} deposit').replaceAll('{0}', rupees(b.deposit)),
                    if (b.cancelled) trs('Cancelled'),
                  ].join('  |  '),
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: switch (b.state) {
                  BookingMoney.unpaid => [
                      FilledButton(onPressed: busy ? null : () => _paid(b), child: const Text('Mark as paid')),
                    ],
                  BookingMoney.giveBack => [
                      FilledButton(
                          onPressed: busy ? null : () => _givenBack(b),
                          child: Text(trs('{0} given back').replaceAll('{0}', rupees(b.toGiveBack)))),
                      OutlinedButton(onPressed: busy ? null : () => _keep(b), child: const Text('Keep a part')),
                    ],
                  _ => [
                      TextButton(
                          onPressed: busy
                              ? null
                              : () => run(() => LivingApi.instance.bookingNotPaid(b.bookingId), 'Marked as not paid'),
                          child: const Text('Paid by mistake')),
                    ],
                },
              ),
            ],
          ),
        ),
      );

  @override
  List<Widget> rows(List<BookingMoney> data) {
    final back = data.where((b) => b.state == BookingMoney.giveBack).toList();
    final unpaid = data.where((b) => b.state == BookingMoney.unpaid).toList();
    final paid = data.where((b) => b.state != BookingMoney.giveBack && b.state != BookingMoney.unpaid).toList();
    return [
      if (data.isEmpty) Text('No booking with money now.', style: TextStyle(color: JanColors.muted)),
      if (back.isNotEmpty) const JanSectionHeader(title: 'To give back'),
      for (final b in back) _card(b),
      if (unpaid.isNotEmpty) const JanSectionHeader(title: 'Not paid yet'),
      for (final b in unpaid) _card(b),
      if (paid.isNotEmpty) const JanSectionHeader(title: 'Paid, day not over'),
      for (final b in paid) _card(b),
      const SizedBox(height: JanSpace.xs),
      Text('The price goes into the ledger when you mark it as paid. A deposit goes there only if you keep a part of it.',
          style: TextStyle(fontSize: 13, color: JanColors.muted)),
    ];
  }
}

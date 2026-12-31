import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import 'bill_actions.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// Society Admin: who has not paid, all months together.
class DuesScreen extends StatefulWidget {
  final Future<Dues> Function()? loadAll;
  const DuesScreen({super.key, this.loadAll});

  @override
  State<DuesScreen> createState() => _DuesScreenState();
}

class _DuesScreenState extends LivingState<DuesScreen, Dues> {
  /// Only flats that are late for at least so many days.
  int _late = 0;
  String? _open;

  @override
  String get title => 'Unpaid bills';

  @override
  Future<Dues> load() => widget.loadAll?.call() ?? BillingApi.instance.dues();

  Future<void> _actions(Bill bill) async {
    final message = await showBillActions(context, bill);
    if (message == null || !mounted) return;
    if (message.isNotEmpty) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(message)));
    reload();
  }

  static String _count(int n) => n == 1 ? trs('1 bill') : trs('{0} bills').replaceAll('{0}', '$n');

  Widget _part(String label, int amount, int total, Color color) => Padding(
        padding: const EdgeInsets.only(top: JanSpace.xs),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AmountLine(label, rupees(amount)),
            ExcludeSemantics(
              child: LinearProgressIndicator(
                value: total == 0 ? 0 : amount / total,
                minHeight: 8,
                borderRadius: BorderRadius.circular(4),
                color: color,
                backgroundColor: JanColors.surfaceAlt,
              ),
            ),
          ],
        ),
      );

  Widget _flat(FlatDues f) {
    final open = _open == f.unitId;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: InkWell(
                    onTap: () => setState(() => _open = open ? null : f.unitId),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('${f.unitLabel}, ${rupees(f.total)}',
                            style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                        Text(
                            [
                              _count(f.bills.length),
                              if (f.daysLate > 0) trs('{0} days late').replaceAll('{0}', '${f.daysLate}'),
                            ].join('  |  '),
                            style: TextStyle(fontSize: 13, color: f.daysLate > 0 ? JanColors.error : JanColors.muted)),
                      ],
                    ),
                  ),
                ),
                IconButton(
                  tooltip: trs(open ? 'Hide the bills' : 'Show the bills'),
                  onPressed: () => setState(() => _open = open ? null : f.unitId),
                  icon: Icon(open ? Icons.expand_less_rounded : Icons.expand_more_rounded),
                ),
                TextButton(
                  onPressed: busy ? null : () => run(() => BillingApi.instance.remindDues(f.unitId), 'Reminder sent'),
                  child: const Text('Remind'),
                ),
              ],
            ),
            if (open)
              for (final b in f.bills)
                InkWell(onTap: () => _actions(b), child: AmountLine(b.name, '${rupees(b.total)}  ${trs(BillStatus.label(b))}')),
          ],
        ),
      ),
    );
  }

  @override
  List<Widget> rows(Dues data) {
    if (data.flats.isEmpty) {
      return [Text('Every bill is paid.', style: TextStyle(color: JanColors.muted))];
    }
    final shown = data.flats.where((f) => f.daysLate >= _late).toList();
    final late = data.flats.where((f) => f.daysLate > 0).length;
    return [
      JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(rupees(data.total), style: TextStyle(fontSize: 26, fontWeight: FontWeight.w800, color: JanColors.error)),
            Text(trs('still due from {0} flats, penalties included').replaceAll('{0}', '${data.flats.length}'),
                style: TextStyle(color: JanColors.muted)),
            if (data.notLate > 0) _part('Not late yet', data.notLate, data.total, JanColors.teal),
            if (data.upTo30 > 0) _part('Up to 30 days late', data.upTo30, data.total, JanColors.primary),
            if (data.upTo90 > 0) _part('31 to 90 days late', data.upTo90, data.total, JanColors.amberDark),
            if (data.over90 > 0) _part('More than 90 days late', data.over90, data.total, JanColors.error),
          ],
        ),
      ),
      const SizedBox(height: JanSpace.sm),
      if (late > 0) ...[
        FilledButton.icon(
          onPressed: busy
              ? null
              : () async {
                  var n = 0;
                  final messenger = ScaffoldMessenger.of(context);
                  final done = await run(() async => n = await BillingApi.instance.remindDues(null), 'Reminders sent');
                  if (done) {
                    messenger.clearSnackBars();
                    messenger.showSnackBar(
                        SnackBar(content: Text(trs('{0} units reminded').replaceAll('{0}', '$n'))));
                  }
                },
          icon: const Icon(Icons.notifications_active_outlined),
          label: const Text('Remind all late units'),
        ),
        const SizedBox(height: JanSpace.sm),
      ],
      Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          for (final (label, days) in const [('All', 0), ('Late', 1), ('Late over 30 days', 31), ('Late over 90 days', 91)])
            HelpdeskFilterChip(label: label, selected: _late == days, onTap: () => setState(() => _late = days)),
        ],
      ),
      const SizedBox(height: JanSpace.sm),
      if (shown.isEmpty) Text('No flat here.', style: TextStyle(color: JanColors.muted)),
      for (final f in shown) _flat(f),
      Text('Only the Society Admin sees this list. A flat gets one reminder a day.',
          style: TextStyle(fontSize: 13, color: JanColors.muted)),
    ];
  }
}

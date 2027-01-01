import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'staff_pay_api.dart';

/// Society Admin: on which days guards and workers were on duty, and the salary
/// that follows from it. The app sends no money.
class StaffPayScreen extends StatefulWidget {
  final Future<StaffMonth> Function(String period)? loadMonth;
  final Future<void> Function(String period, Map<int, int> days)? pay;
  const StaffPayScreen({super.key, this.loadMonth, this.pay});

  @override
  State<StaffPayScreen> createState() => _StaffPayScreenState();
}

class _StaffPayScreenState extends LivingState<StaffPayScreen, StaffMonth> {
  final String _now = periodOf(DateTime.now());
  late String _period = _now;
  bool _salary = false;

  /// Days changed by the admin, and people left out this time.
  final Map<int, int> _days = {};
  final Set<int> _skipped = {};

  @override
  String get title => 'Attendance and salary';

  @override
  Future<StaffMonth> load() => (widget.loadMonth ?? StaffPayApi.instance.month)(_period);

  void _show(String period) {
    _period = period;
    _days.clear();
    _skipped.clear();
    reload();
  }

  int _daysOf(StaffPay s) => _days[s.staffId] ?? s.days;

  Future<void> _setPay(StaffPay s) async {
    final pay = TextEditingController(text: s.monthlyPay == 0 ? '' : '${s.monthlyPay}');
    final base = TextEditingController(text: s.baseDays == 0 ? '26' : '${s.baseDays}');
    final saved = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: s.name,
        action: 'Save',
        fields: (context, refresh) => [
          TextField(
            controller: pay,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Pay of a full month'), prefixText: '₹ '),
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: base,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(
                labelText: trs('Working days in a full month'),
                helperText: trs('26 with one day off a week, 30 without'),
                helperMaxLines: 2),
          ),
        ],
        onDone: () async {
          final amount = int.tryParse(pay.text) ?? 0;
          final days = int.tryParse(base.text) ?? 0;
          if (amount < 1) return 'Enter the amount in whole rupees';
          if (days < 1 || days > 31) return 'Enter 1 to 31 days';
          await StaffPayApi.instance.setPay(s.staffId, amount, days);
          return null;
        },
      ),
    );
    if (saved == true && mounted) reload();
  }

  Future<void> _changeDays(StaffPay s) async {
    final days = TextEditingController(text: '${_daysOf(s)}');
    await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: s.name,
        action: 'Save',
        fields: (context, refresh) => [
          Text(trs('On duty on {0} days. Add days for paid leave or extra work.')
              .replaceAll('{0}', '${s.workedDays.length}')),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: days,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Days to pay')),
          ),
        ],
        onDone: () async {
          final n = int.tryParse(days.text) ?? 0;
          if (n < 1 || n > 31) return 'Enter 1 to 31 days';
          setState(() => _days[s.staffId] = n);
          return null;
        },
      ),
    );
  }

  Future<void> _pay(List<StaffPay> people) async {
    final sum = people.fold(0, (t, s) => t + s.amountFor(_daysOf(s)));
    final yes = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Mark as paid?'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(trs('{0} people, together {1}. The app sends no money: pay them first.')
                .replaceAll('{0}', '${people.length}')
                .replaceAll('{1}', rupees(sum))),
            if (_period == _now) ...[
              const SizedBox(height: JanSpace.sm),
              Text('This month is not over. Each person can be marked as paid only once for a month.',
                  style: TextStyle(color: JanColors.error, fontWeight: FontWeight.w700)),
            ],
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Mark as paid')),
        ],
      ),
    );
    if (yes != true || !mounted) return;
    await run(
        () => (widget.pay ?? StaffPayApi.instance.pay)(_period, {for (final s in people) s.staffId: _daysOf(s)}),
        'Salaries marked as paid');
  }

  List<Widget> _attendance(StaffMonth m) => [
        if (_period == _now)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: Text(trs('{0} on duty now').replaceAll('{0}', '${m.onDutyNow}'),
                style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.teal)),
          ),
        for (final s in m.staff)
          LivingRow(
            icon: Icons.person_outline_rounded,
            title: s.name,
            lines: [
              [trs(SocietyRole.label(s.role)), trs('{0} days').replaceAll('{0}', '${s.workedDays.length}')]
                  .join('  |  '),
              if (s.workedDays.isNotEmpty) trs('On duty on: {0}').replaceAll('{0}', s.workedDays.join(', ')),
            ],
            trailing: s.onDuty
                ? Text('On duty', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.teal))
                : null,
          ),
        Text('A day counts when the person started duty in the app or the gate marked them in.',
            style: TextStyle(fontSize: 13, color: JanColors.muted)),
      ];

  Widget _person(StaffPay s) {
    final days = _daysOf(s);
    final ready = !s.paid && s.monthlyPay > 0 && days > 0;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                if (ready)
                  Checkbox(
                    semanticLabel: s.name,
                    value: !_skipped.contains(s.staffId),
                    onChanged: (on) =>
                        setState(() => on == true ? _skipped.remove(s.staffId) : _skipped.add(s.staffId)),
                  ),
                Expanded(
                  child: AmountLine(
                      s.name, s.monthlyPay == 0 ? '-' : rupees(s.paid ? s.amount : s.amountFor(days)), strong: true),
                ),
              ],
            ),
            Text(
                s.monthlyPay == 0
                    ? trs('The pay is not entered yet.')
                    : trs('{0} for {1} days, {2} to pay')
                        .replaceAll('{0}', rupees(s.monthlyPay))
                        .replaceAll('{1}', '${s.baseDays}')
                        .replaceAll('{2}', '$days'),
                style: TextStyle(color: JanColors.muted)),
            if (s.paid)
              Text(trs('Paid on {0}').replaceAll('{0}', dayLabel(s.paidOn)),
                  style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.teal))
            else
              Wrap(
                children: [
                  // The Treasurer pays, the Society Admin sets the pay.
                  if (SocietySession.instance.isAdmin)
                    TextButton(
                      onPressed: () => _setPay(s), child: Text(s.monthlyPay == 0 ? 'Enter the pay' : 'Change the pay')),
                  if (s.monthlyPay > 0)
                    TextButton(onPressed: () => _changeDays(s), child: const Text('Change the days')),
                ],
              ),
          ],
        ),
      ),
    );
  }

  List<Widget> _salaries(StaffMonth m) {
    final ready = [
      for (final s in m.staff)
        if (!s.paid && s.monthlyPay > 0 && _daysOf(s) > 0 && !_skipped.contains(s.staffId)) s
    ];
    final sum = ready.fold(0, (t, s) => t + s.amountFor(_daysOf(s)));
    return [
      Row(
        children: [
          Expanded(child: MoneyCard(label: 'To pay', amount: sum)),
          const SizedBox(width: JanSpace.xs),
          Expanded(child: MoneyCard(label: 'Paid', amount: m.paid)),
        ],
      ),
      const SizedBox(height: JanSpace.sm),
      for (final s in m.staff) _person(s),
      if (ready.isNotEmpty)
        FilledButton(
          onPressed: busy ? null : () => _pay(ready),
          child: Text(trs('Mark {0} as paid, {1}')
              .replaceAll('{0}', '${ready.length}')
              .replaceAll('{1}', rupees(sum))),
        ),
      const SizedBox(height: JanSpace.xs),
      Text('Paid salaries go into the expenses as one sum, without names. The app sends no money.',
          style: TextStyle(fontSize: 13, color: JanColors.muted)),
    ];
  }

  @override
  List<Widget> rows(StaffMonth data) => [
        MonthBar(period: _period, last: _now, onChanged: _show),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            HelpdeskFilterChip(label: 'Attendance', selected: !_salary, onTap: () => setState(() => _salary = false)),
            HelpdeskFilterChip(label: 'Salary', selected: _salary, onTap: () => setState(() => _salary = true)),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
        if (data.staff.isEmpty)
          Text('No guard, worker or maintenance staff yet. Invite them under Staff.',
              style: TextStyle(color: JanColors.muted))
        else
          ...(_salary ? _salaries(data) : _attendance(data)),
      ];
}

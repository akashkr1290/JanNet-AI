import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../household/resident_home.dart';
import '../living/booking_money_screen.dart';
import '../staff/staff_pay_screen.dart';
import 'bill_actions.dart';
import 'bill_settings_screen.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';
import 'budget_screen.dart';
import 'dues_screen.dart';
import 'extra_charge_screen.dart';
import 'ledger_view.dart';

enum _Tab { bills, payments, expenses, ledger }

/// Society Admin: "Accounting and Billing". Drafts and bills of a month,
/// payments to check, expenses, and the ledger residents see.
class BillingScreen extends StatefulWidget {
  /// True as a tab of the society home (no own app bar).
  final bool embedded;
  const BillingScreen({super.key, this.embedded = false});

  @override
  State<BillingScreen> createState() => _BillingScreenState();
}

class _BillingScreenState extends State<BillingScreen> {
  _Tab _tab = _Tab.bills;
  String _period = periodOf(DateTime.now());
  String? _status;
  late Future<void> _future = _load();
  BillMonth? _month;
  List<PendingPayment> _pending = const [];
  Ledger? _ledger;
  bool _busy = false;
  String? _error;

  String get _next => shiftPeriod(periodOf(DateTime.now()), 1);

  Future<void> _load() async {
    final pending = await BillingApi.instance.pending();
    final month = await BillingApi.instance.month(_period);
    final past = _period.compareTo(_next) < 0;
    final ledger = _tab == _Tab.expenses && past ? await BillingApi.instance.ledger(_period) : null;
    _pending = pending;
    _month = month;
    _ledger = ledger;
  }

  void _reload() => setState(() {
        _error = null;
        _future = _load();
      });

  void _open(_Tab tab) {
    _tab = tab;
    if (tab == _Tab.expenses && _period.compareTo(_next) >= 0) _period = periodOf(DateTime.now());
    _reload();
  }

  void _show(String period) {
    _period = period;
    _reload();
  }

  void _say(String message) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(message)));

  Future<void> _run(Future<String?> Function() work) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final message = await work();
      if (!mounted) return;
      if (message != null) _say(message);
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _settings() async {
    final saved =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => const BillSettingsScreen()));
    if (saved == true && mounted) {
      _say('Settings saved');
      _reload();
    }
  }

  Future<void> _send(BillMonth month) async {
    var dueOn = month.suggestedDueOn ?? todayDate().add(const Duration(days: 10));
    final sent = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Send bills to residents?',
        action: 'Send bills',
        fields: (context, refresh) => [
          Text(trs('{0} units get their bill for {1}. You cannot change the amounts after that.')
              .replaceAll('{0}', '${month.drafts}')
              .replaceAll('{1}', monthLabel(month.period))),
          const SizedBox(height: JanSpace.sm),
          DayField(
            label: 'Pay by',
            value: dueOn,
            first: todayDate(),
            last: todayDate().add(const Duration(days: 60)),
            onChanged: (d) => refresh(() => dueOn = d),
          ),
        ],
        onDone: () async {
          await BillingApi.instance.sendDrafts(month.period, dueOn);
          return null;
        },
      ),
    );
    if (sent == true && mounted) {
      _say('Bills sent');
      _reload();
    }
  }

  Future<void> _actions(Bill bill) async {
    final message = await showBillActions(context, bill);
    if (message == null || !mounted) return;
    if (message.isNotEmpty) _say(message);
    _reload();
  }

  Future<void> _addExpense() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const ExpenseDialog());
    if (added == true && mounted) {
      _open(_Tab.expenses);
    }
  }

  Future<void> _go(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload();
  }

  Future<void> _addIncome() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const IncomeDialog());
    if (added == true && mounted) {
      _say('Income added');
      _reload();
    }
  }

  Future<void> _removeIncome(Income i) async {
    final removed = await askReason(
      context,
      title: 'Remove this income?',
      message: 'It leaves the ledger. The audit log keeps it with your reason.',
      action: 'Remove',
      run: (reason) => BillingApi.instance.removeIncome(i.incomeId, reason),
    );
    if (removed && mounted) _reload();
  }

  Future<void> _removeExpense(Expense e) async {
    final removed = await askReason(
      context,
      title: 'Remove this expense?',
      message: e.byApp
          ? 'It leaves the ledger and these salaries count as not paid again.'
          : 'It leaves the ledger. The audit log keeps it with your reason.',
      action: 'Remove',
      run: (reason) => BillingApi.instance.removeExpense(e.expenseId, reason),
    );
    if (removed && mounted) _reload();
  }

  List<Widget> _bills(BillMonth m) {
    final shown = m.bills
        .where((b) => switch (_status) {
              null => true,
              'LATE' => b.late,
              _ => b.status == _status,
            })
        .toList();
    final late = m.bills.where((b) => b.late).length;
    return [
      HomeActions([
        (Icons.assignment_late_outlined, 'Unpaid bills', () => _go(const DuesScreen())),
        (Icons.post_add_rounded, 'Extra charge', () => _go(const ExtraChargeScreen())),
        (Icons.payments_outlined, 'Booking money', () => _go(const BookingMoneyScreen())),
        (Icons.badge_outlined, 'Salaries', () => _go(const StaffPayScreen())),
      ]),
      const SizedBox(height: JanSpace.sm),
      MonthBar(period: _period, last: _next, onChanged: _show),
      const SizedBox(height: JanSpace.xs),
      if (m.drafts > 0) ...[
        JanCard(
          color: JanColors.amberLight,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                trs('{0} drafts. Residents do not see them yet. Tap a unit to change its amount.')
                    .replaceAll('{0}', '${m.drafts}'),
                style: TextStyle(color: JanColors.amberDark, fontWeight: FontWeight.w700),
              ),
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  FilledButton.icon(
                    onPressed: _busy ? null : () => _send(m),
                    icon: const Icon(Icons.send_rounded),
                    label: const Text('Send bills'),
                  ),
                  TextButton(
                    onPressed: _busy
                        ? null
                        : () => _run(() async {
                              await BillingApi.instance.deleteDrafts(m.period);
                              return 'Drafts deleted';
                            }),
                    child: const Text('Delete drafts'),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: JanSpace.xs),
      ],
      if (m.billedCount > 0) ...[
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final (label, amount, count) in [
              ('Billed', m.billed, m.billedCount),
              ('Received', m.received, m.receivedCount),
              ('Still due', m.stillDue, m.stillDueCount),
            ])
              SizedBox(
                width: 170,
                child: MoneyCard(label: label, amount: amount, note: trs('{0} bills').replaceAll('{0}', '$count')),
              ),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
      ],
      Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          OutlinedButton.icon(
            onPressed: _busy
                ? null
                : () => _run(() async {
                      await BillingApi.instance.createDrafts(_period);
                      return null;
                    }),
            icon: const Icon(Icons.note_add_outlined),
            label: Text(trs('Create bills for {0}').replaceAll('{0}', monthLabel(_period))),
          ),
          if (late > 0)
            OutlinedButton.icon(
              onPressed: _busy
                  ? null
                  : () => _run(() async {
                        final n = await BillingApi.instance.remindLate(_period);
                        return trs('{0} units reminded').replaceAll('{0}', '$n');
                      }),
              icon: const Icon(Icons.notifications_active_outlined),
              label: const Text('Remind all late units'),
            ),
        ],
      ),
      const SizedBox(height: JanSpace.sm),
      if (m.bills.isEmpty)
        Text('No bills for this month yet.', style: TextStyle(color: JanColors.muted))
      else
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final (label, value) in const [
              ('All', null),
              ('Late', 'LATE'),
              ('Check payment', BillStatus.check),
              ('Paid', BillStatus.paid),
            ])
              HelpdeskFilterChip(
                  label: label, selected: _status == value, onTap: () => setState(() => _status = value)),
          ],
        ),
      const SizedBox(height: JanSpace.xs),
      for (final b in shown) BillRow(bill: b, onTap: b.status == BillStatus.cancelled ? null : () => _actions(b)),
    ];
  }

  List<Widget> _payments() => [
        Text('Look up each UTR number in the bank account of the society. Confirm only when the money is there.',
            style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
        if (_pending.isEmpty) Text('No payment waits for you.', style: TextStyle(color: JanColors.muted)),
        for (final p in _pending)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: JanCard(
              onTap: () => _actions(p.bill),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  AmountLine('${p.bill.unitLabel}, ${p.bill.name}', rupees(p.bill.total), strong: true),
                  SelectableText('UTR ${p.bill.reference ?? '-'}', style: const TextStyle(fontWeight: FontWeight.w700)),
                  Text('${p.enteredByName}  |  ${dayLabel(p.bill.paidOn)}', style: TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
          ),
      ];

  List<Widget> _expenses() => [
        MonthBar(period: _period, last: periodOf(DateTime.now()), onChanged: _show),
        const SizedBox(height: JanSpace.xs),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            FilledButton.icon(
                onPressed: _addExpense, icon: const Icon(Icons.add_rounded), label: const Text('Add expense')),
            OutlinedButton.icon(
                onPressed: _addIncome, icon: const Icon(Icons.add_rounded), label: const Text('Add other income')),
            OutlinedButton.icon(
                onPressed: () => _go(const BudgetScreen()),
                icon: const Icon(Icons.bar_chart_rounded),
                label: const Text('Budget')),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
        if (_ledger?.expenses.isEmpty ?? true)
          Text('No expenses this month.', style: TextStyle(color: JanColors.muted)),
        for (final e in _ledger?.expenses ?? const <Expense>[])
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: JanCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  AmountLine(e.title, rupees(e.amount), strong: true),
                  Text([dayLabel(e.spentOn), trs(ExpenseKind.label(e.kind))].join('  |  '),
                      style: TextStyle(color: JanColors.muted)),
                  Wrap(
                    children: [
                      if (e.billAdded)
                        TextButton(
                          onPressed: () => openFile(context, () => BillingApi.instance.expensePhoto(e.expenseId)),
                          child: const Text('View bill'),
                        ),
                      if (e.canRemove)
                        TextButton(
                          onPressed: () => _removeExpense(e),
                          child: Text('Remove', style: TextStyle(color: JanColors.error)),
                        ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        if (_ledger?.otherIncome.isNotEmpty ?? false) const JanSectionHeader(title: 'Other income'),
        for (final i in _ledger?.otherIncome ?? const <Income>[])
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: JanCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  AmountLine(i.title, rupees(i.amount), strong: true),
                  Text(dayLabel(i.receivedOn), style: TextStyle(color: JanColors.muted)),
                  if (!i.byApp)
                    Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton(
                        onPressed: () => _removeIncome(i),
                        child: Text('Remove', style: TextStyle(color: JanColors.error)),
                      ),
                    ),
                ],
              ),
            ),
          ),
      ];

  Widget get _body => FutureBuilder<void>(
        future: _future,
        builder: (context, snapshot) {
          final loading = snapshot.connectionState != ConnectionState.done;
          final month = _month;
          final List<Widget> content;
          if (_tab == _Tab.ledger) {
            content = const [LedgerView()];
          } else if (loading) {
            content = const [Padding(padding: EdgeInsets.all(JanSpace.xl), child: JanLoadingView())];
          } else if (snapshot.hasError || month == null) {
            content = [JanErrorState(message: '${snapshot.error}', onRetry: _reload)];
          } else {
            content = switch (_tab) {
              _Tab.bills => _bills(month),
              _Tab.payments => _payments(),
              _ => _expenses(),
            };
          }
          final head = [
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                for (final (tab, label) in const [
                  (_Tab.bills, 'Bills'),
                  (_Tab.payments, 'Payments'),
                  (_Tab.expenses, 'Expenses'),
                  (_Tab.ledger, 'Ledger'),
                ])
                  HelpdeskFilterChip(
                    label: label,
                    count: tab == _Tab.payments ? _pending.length : null,
                    selected: _tab == tab,
                    onTap: () => _open(tab),
                  ),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            if (widget.embedded)
              Align(
                alignment: Alignment.centerRight,
                child: TextButton.icon(
                    onPressed: _settings, icon: const Icon(Icons.settings_outlined), label: const Text('Bill settings')),
              ),
            if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.sm)],
          ];
          final all = [...head, ...content];
          return ListView.builder(
            padding: const EdgeInsets.all(JanSpace.md),
            itemCount: all.length,
            itemBuilder: (_, i) => all[i],
          );
        },
      );

  @override
  Widget build(BuildContext context) => widget.embedded
      ? _body
      : JanPage(
          title: 'Accounting and Billing',
          maxWidth: 900,
          actions: [
            IconButton(tooltip: trs('Bill settings'), onPressed: _settings, icon: const Icon(Icons.settings_outlined)),
          ],
          body: _body,
        );
}

/// One unit in the list of a month.
class BillRow extends StatelessWidget {
  final Bill bill;
  final VoidCallback? onTap;
  const BillRow({super.key, required this.bill, this.onTap});

  @override
  Widget build(BuildContext context) {
    final b = bill;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        onTap: onTap,
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        semanticLabel: '${b.unitLabel}, ${rupees(b.total)}, ${trs(BillStatus.label(b))}',
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(b.title == null ? b.unitLabel : '${b.unitLabel}, ${b.title}',
                      style: const TextStyle(fontWeight: FontWeight.w800)),
                  if (b.paidPart > 0 && b.status != BillStatus.paid)
                    Text(trs('{0} already paid').replaceAll('{0}', rupees(b.paidPart)),
                        style: TextStyle(fontSize: 13, color: JanColors.teal)),
                  Text(
                    b.penalty > 0
                        ? trs('{0} with {1} penalty')
                            .replaceAll('{0}', rupees(b.total))
                            .replaceAll('{1}', rupees(b.penalty))
                        : rupees(b.total),
                    style: TextStyle(color: JanColors.muted),
                  ),
                ],
              ),
            ),
            BillChip(b),
          ],
        ),
      ),
    );
  }
}

/// What the society paid for, with an optional photo of the bill.
class ExpenseDialog extends StatefulWidget {
  const ExpenseDialog({super.key});

  @override
  State<ExpenseDialog> createState() => _ExpenseDialogState();
}

class _ExpenseDialogState extends State<ExpenseDialog> {
  final _title = TextEditingController();
  final _amount = TextEditingController();
  DateTime _spentOn = todayDate();
  String _kind = ExpenseKind.other;
  PickedPhoto? _photo;

  @override
  void dispose() {
    _title.dispose();
    _amount.dispose();
    super.dispose();
  }

  Future<void> _pick() async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final file = await ImagePicker()
          .pickImage(source: ImageSource.gallery, imageQuality: 85, maxWidth: 2200, maxHeight: 2200);
      if (file == null) return;
      final photo = await PickedPhoto.fromXFile(file);
      if (photo.validationError != null) {
        messenger.showSnackBar(SnackBar(content: Text(photo.validationError!)));
      } else if (mounted) {
        setState(() => _photo = photo);
      }
    } catch (_) {
      messenger.showSnackBar(const SnackBar(content: Text('Could not open the camera or gallery.')));
    }
  }

  @override
  Widget build(BuildContext context) {
    final today = todayDate();
    return FormDialog(
      title: 'Add expense',
      action: 'Add expense',
      fields: (context, refresh) => [
        TextField(
          controller: _title,
          maxLength: 80,
          decoration: InputDecoration(labelText: trs('What was it for?'), hintText: trs('Example: Lift service')),
        ),
        TextField(
          controller: _amount,
          keyboardType: TextInputType.number,
          inputFormatters: rupeeInput,
          decoration: InputDecoration(labelText: trs('Amount'), prefixText: '₹ '),
        ),
        const SizedBox(height: JanSpace.sm),
        DropdownButtonFormField<String>(
          initialValue: _kind,
          isExpanded: true,
          decoration: InputDecoration(labelText: trs('Kind')),
          items: [for (final k in ExpenseKind.all) DropdownMenuItem(value: k, child: Text(ExpenseKind.label(k)))],
          onChanged: (k) => setState(() => _kind = k ?? ExpenseKind.other),
        ),
        const SizedBox(height: JanSpace.sm),
        DayField(
          label: 'Paid on',
          value: _spentOn,
          first: today.subtract(const Duration(days: 365)),
          last: today,
          onChanged: (d) => setState(() => _spentOn = d),
        ),
        const SizedBox(height: JanSpace.sm),
        OutlinedButton.icon(
          onPressed: _pick,
          icon: Icon(_photo == null ? Icons.add_a_photo_outlined : Icons.check_rounded),
          label: Text(_photo == null ? 'Add a photo of the bill (optional)' : 'Photo added'),
        ),
        const SizedBox(height: JanSpace.xs),
        Text(
            'Residents see the name, the day and the amount. Do not write names of people. Only you can open the photo.',
            style: TextStyle(color: JanColors.muted)),
      ],
      onDone: () async {
        final amount = int.tryParse(_amount.text) ?? 0;
        if (_title.text.trim().isEmpty) return 'Write what the money was for';
        if (amount < 1) return 'Enter the amount in whole rupees';
        final messenger = ScaffoldMessenger.of(context);
        final waits = await BillingApi.instance
            .addExpense(_title.text.trim(), amount, _spentOn, _kind, _photo?.upload);
        messenger.showSnackBar(SnackBar(
            content: Text(
                waits ? 'Above the limit: it enters the ledger when a second person says yes.' : 'Expense added')));
        return null;
      },
    );
  }
}

/// Money that is not from bills: rent of a tower, interest of the bank.
class IncomeDialog extends StatefulWidget {
  const IncomeDialog({super.key});

  @override
  State<IncomeDialog> createState() => _IncomeDialogState();
}

class _IncomeDialogState extends State<IncomeDialog> {
  final _title = TextEditingController();
  final _amount = TextEditingController();
  DateTime _day = todayDate();

  @override
  void dispose() {
    _title.dispose();
    _amount.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => FormDialog(
        title: 'Add other income',
        action: 'Add income',
        fields: (context, refresh) => [
          TextField(
            controller: _title,
            maxLength: 80,
            decoration: InputDecoration(labelText: trs('What was it for?'), hintText: trs('Example: Rent of the tower')),
          ),
          TextField(
            controller: _amount,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Amount'), prefixText: '₹ '),
          ),
          const SizedBox(height: JanSpace.sm),
          DayField(
            label: 'Received on',
            value: _day,
            first: todayDate().subtract(const Duration(days: 365)),
            last: todayDate(),
            onChanged: (d) => setState(() => _day = d),
          ),
          const SizedBox(height: JanSpace.xs),
          Text('Bills and bookings are counted by the app. Do not add them here. Residents see this line.',
              style: TextStyle(color: JanColors.muted)),
        ],
        onDone: () async {
          final amount = int.tryParse(_amount.text) ?? 0;
          if (_title.text.trim().isEmpty) return 'Write what the money was for';
          if (amount < 1) return 'Enter the amount in whole rupees';
          await BillingApi.instance.addIncome(_title.text.trim(), amount, _day);
          return null;
        },
      );
}

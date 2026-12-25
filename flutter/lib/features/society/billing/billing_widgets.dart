import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import 'billing_api.dart';

/// Status of a bill in a coloured box, always with the word.
class BillChip extends StatelessWidget {
  final Bill bill;
  const BillChip(this.bill, {super.key});

  @override
  Widget build(BuildContext context) {
    final (Color bg, Color fg) = switch (bill.status) {
      BillStatus.paid => (JanColors.tealLight, JanColors.teal),
      BillStatus.check => (JanColors.primaryLight, JanColors.primary),
      BillStatus.due when bill.late => (JanColors.errorLight, JanColors.error),
      BillStatus.due => (JanColors.amberLight, JanColors.amberDark),
      _ => (JanColors.surfaceAlt, JanColors.muted),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(8)),
      child: Text(BillStatus.label(bill), style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: fg)),
    );
  }
}

/// "< December 2026 >"
class MonthBar extends StatelessWidget {
  final String period;
  final String? last;
  final ValueChanged<String> onChanged;
  const MonthBar({super.key, required this.period, this.last, required this.onChanged});

  @override
  Widget build(BuildContext context) => Row(
        children: [
          IconButton(
            tooltip: trs('Earlier month'),
            onPressed: () => onChanged(shiftPeriod(period, -1)),
            icon: const Icon(Icons.chevron_left_rounded),
          ),
          Expanded(
            child: Text(monthLabel(period),
                textAlign: TextAlign.center, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
          ),
          IconButton(
            tooltip: trs('Later month'),
            onPressed: last != null && period.compareTo(last!) >= 0 ? null : () => onChanged(shiftPeriod(period, 1)),
            icon: const Icon(Icons.chevron_right_rounded),
          ),
        ],
      );
}

/// "Maintenance ....... ₹2,500"
class AmountLine extends StatelessWidget {
  final String label;
  final String value;
  final bool strong;
  const AmountLine(this.label, this.value, {super.key, this.strong = false});

  @override
  Widget build(BuildContext context) {
    final style = TextStyle(fontSize: strong ? 17 : 15, fontWeight: strong ? FontWeight.w800 : FontWeight.w500);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(child: Text(label, style: style)),
          const SizedBox(width: JanSpace.sm),
          Text(value, style: style),
        ],
      ),
    );
  }
}

/// A day to tap and change, never in the future unless [last] allows it.
class DayField extends StatelessWidget {
  final String label;
  final DateTime value;
  final DateTime first;
  final DateTime last;
  final ValueChanged<DateTime> onChanged;
  const DayField({
    super.key,
    required this.label,
    required this.value,
    required this.first,
    required this.last,
    required this.onChanged,
  });

  Future<void> _pick(BuildContext context) async {
    final day = await showDatePicker(context: context, firstDate: first, lastDate: last, initialDate: value);
    if (day != null) onChanged(day);
  }

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: () => _pick(context),
        child: InputDecorator(
          decoration: InputDecoration(labelText: trs(label), suffixIcon: const Icon(Icons.event_rounded)),
          child: Text(dayLabel(value)),
        ),
      );
}

/// Today without the time.
DateTime todayDate() {
  final now = DateTime.now();
  return DateTime(now.year, now.month, now.day);
}

/// Opens a receipt, ledger or photo in the browser; says so when it cannot.
Future<void> openFile(BuildContext context, Future<Uri> Function() link) async {
  final messenger = ScaffoldMessenger.of(context);
  try {
    final opened = await openExternal(await link());
    if (!opened) messenger.showSnackBar(const SnackBar(content: Text('Could not open the file. Try again.')));
  } on ApiException catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(e.message)));
  }
}

/// A dialog with some fields that runs [onDone] and closes with true, or stays
/// open and shows why it failed. [onDone] returns a message for a wrong field.
class FormDialog extends StatefulWidget {
  final String title;
  final String action;
  final bool danger;
  final List<Widget> Function(BuildContext context, StateSetter refresh) fields;
  final Future<String?> Function() onDone;
  const FormDialog({
    super.key,
    required this.title,
    required this.action,
    this.danger = false,
    required this.fields,
    required this.onDone,
  });

  @override
  State<FormDialog> createState() => _FormDialogState();
}

class _FormDialogState extends State<FormDialog> {
  bool _busy = false;
  String? _error;

  Future<void> _done() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    String? problem;
    try {
      problem = await widget.onDone();
      if (problem == null && mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      problem = e.message;
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = problem;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(widget.title),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              ...widget.fields(context, setState),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            ],
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
          FilledButton(
            style: widget.danger ? FilledButton.styleFrom(backgroundColor: JanColors.error) : null,
            onPressed: _busy ? null : _done,
            child: Text(_busy ? 'Saving...' : widget.action),
          ),
        ],
      );
}

/// Asks for a reason and runs [run] with it. True when it was done.
Future<bool> askReason(
  BuildContext context, {
  required String title,
  required String message,
  required String action,
  required Future<void> Function(String reason) run,
}) async {
  final reason = TextEditingController();
  final done = await showDialog<bool>(
    context: context,
    builder: (_) => FormDialog(
      title: title,
      action: action,
      danger: true,
      fields: (context, refresh) => [
        Text(message, style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
        TextField(controller: reason, maxLength: 200, decoration: InputDecoration(labelText: trs('Reason'))),
      ],
      onDone: () async {
        if (reason.text.trim().isEmpty) return 'Write the reason';
        await run(reason.text.trim());
        return null;
      },
    ),
  );
  return done == true;
}

/// Digits only, for rupees.
final List<TextInputFormatter> rupeeInput = [
  FilteringTextInputFormatter.digitsOnly,
  LengthLimitingTextInputFormatter(9),
];

/// The 12-digit number of a UPI payment.
final List<TextInputFormatter> utrInput = [
  FilteringTextInputFormatter.digitsOnly,
  LengthLimitingTextInputFormatter(12),
];

bool isUtr(String text) => RegExp(r'^\d{12}$').hasMatch(text);

class MoneyCard extends StatelessWidget {
  final String label;
  final int amount;
  final String? note;
  const MoneyCard({super.key, required this.label, required this.amount, this.note});

  @override
  Widget build(BuildContext context) => JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(label, style: TextStyle(fontSize: 13, color: JanColors.muted)),
            Text(rupees(amount), style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
            if (note != null) Text(note!, style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
          ],
        ),
      );
}

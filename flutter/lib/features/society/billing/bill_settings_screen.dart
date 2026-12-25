import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// Society Admin: amount per unit, automatic drafts, late penalty and the
/// society's UPI ID. Closes with true when saved.
class BillSettingsScreen extends StatefulWidget {
  const BillSettingsScreen({super.key});

  @override
  State<BillSettingsScreen> createState() => _BillSettingsScreenState();
}

class _BillSettingsScreenState extends State<BillSettingsScreen> {
  late Future<BillingSettings> _future = BillingApi.instance.settings();

  Future<void> _save(BillingSettings settings) async {
    await BillingApi.instance.saveSettings(settings);
    if (mounted) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) => JanPage(
        title: 'Bill settings',
        maxWidth: 640,
        body: FutureBuilder<BillingSettings>(
          future: _future,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
            if (snapshot.hasError) {
              return JanErrorState(
                message: snapshot.error.toString(),
                onRetry: () => setState(() {
                  _future = BillingApi.instance.settings();
                }),
              );
            }
            return ListView(
              padding: const EdgeInsets.all(JanSpace.md),
              children: [BillSettingsForm(settings: snapshot.data!, onSave: _save)],
            );
          },
        ),
      );
}

class BillSettingsForm extends StatefulWidget {
  final BillingSettings settings;
  final Future<void> Function(BillingSettings settings) onSave;
  const BillSettingsForm({super.key, required this.settings, required this.onSave});

  @override
  State<BillSettingsForm> createState() => _BillSettingsFormState();
}

class _BillSettingsFormState extends State<BillSettingsForm> {
  late bool _auto = widget.settings.autoCreate;
  late int _createDay = widget.settings.createDay;
  late int _payByDay = widget.settings.payByDay;
  late String _penalty = widget.settings.penaltyKind;
  late final _amount = _field(widget.settings.unitAmount);
  late final _penaltyAmount = _field(widget.settings.penaltyAmount);
  late final _percent = _field(widget.settings.penaltyPercent);
  late final _grace = TextEditingController(text: '${widget.settings.graceDays}');
  late final _upi = TextEditingController(text: widget.settings.upiId ?? '');
  bool _saving = false;
  String? _error;

  static TextEditingController _field(num value) => TextEditingController(text: value == 0 ? '' : '$value');

  @override
  void dispose() {
    for (final c in [_amount, _penaltyAmount, _percent, _grace, _upi]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    final percent = double.tryParse(_percent.text.replaceAll(',', '.')) ?? 0;
    if (_penalty == PenaltyKind.percent && (percent <= 0 || percent > 5)) {
      setState(() => _error = 'The penalty is between 0.01 and 5 percent a month');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await widget.onSave(BillingSettings(
        autoCreate: _auto,
        createDay: _createDay,
        payByDay: _payByDay,
        unitAmount: int.tryParse(_amount.text) ?? 0,
        penaltyKind: _penalty,
        penaltyAmount: _penalty == PenaltyKind.fixed ? int.tryParse(_penaltyAmount.text) ?? 0 : 0,
        penaltyPercent: _penalty == PenaltyKind.percent ? double.parse(percent.toStringAsFixed(2)) : 0,
        graceDays: int.tryParse(_grace.text) ?? 0,
        upiId: _upi.text.trim().isEmpty ? null : _upi.text.trim(),
      ));
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Widget _day(String label, int value, ValueChanged<int> onChanged) => DropdownButtonFormField<int>(
        initialValue: value,
        decoration: InputDecoration(labelText: trs(label)),
        items: [for (var d = 1; d <= 28; d++) DropdownMenuItem(value: d, child: Text('$d'))],
        onChanged: (d) => setState(() => onChanged(d ?? value)),
      );

  @override
  Widget build(BuildContext context) {
    const gap = SizedBox(height: JanSpace.sm);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        TextField(
          controller: _amount,
          keyboardType: TextInputType.number,
          inputFormatters: rupeeInput,
          decoration: InputDecoration(labelText: trs('Amount per unit, each month'), prefixText: '₹ '),
        ),
        gap,
        _day('Pay by day of the month', _payByDay, (d) => _payByDay = d),
        const JanSectionHeader(title: 'Automatic bills'),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Create bills every month'),
          subtitle: const Text('You get a draft first. Nothing is sent before you confirm.'),
          value: _auto,
          onChanged: (on) => setState(() => _auto = on),
        ),
        if (_auto) _day('Create on day', _createDay, (d) => _createDay = d),
        const JanSectionHeader(title: 'Late penalty'),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final k in const [PenaltyKind.none, PenaltyKind.fixed, PenaltyKind.percent])
              ChoiceChip(
                label: Text(PenaltyKind.label(k)),
                selected: _penalty == k,
                onSelected: (_) => setState(() => _penalty = k),
              ),
          ],
        ),
        if (_penalty == PenaltyKind.fixed) ...[
          gap,
          TextField(
            controller: _penaltyAmount,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Penalty per month'), prefixText: '₹ '),
          ),
        ],
        if (_penalty == PenaltyKind.percent) ...[
          gap,
          TextField(
            controller: _percent,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: InputDecoration(labelText: trs('Percent of the bill per month'), suffixText: '%'),
          ),
        ],
        if (_penalty != PenaltyKind.none) ...[
          gap,
          TextField(
            controller: _grace,
            keyboardType: TextInputType.number,
            inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(2)],
            decoration: InputDecoration(labelText: trs('Extra days before the penalty')),
          ),
          gap,
          Text(
            'Use the rate your society has approved. You can remove a penalty from one bill, with a reason. A change counts for bills you send from now on.',
            style: TextStyle(color: JanColors.muted),
          ),
        ],
        const JanSectionHeader(title: 'How residents pay'),
        TextField(
          controller: _upi,
          autocorrect: false,
          keyboardType: TextInputType.emailAddress,
          decoration: InputDecoration(labelText: trs('UPI ID of the society'), hintText: 'greenpark@bank'),
        ),
        gap,
        const JanBanner(
          message: 'Check the UPI ID twice: all residents pay to it. The money goes straight to the society. The resident enters the UTR number and you confirm it.',
        ),
        if (_error != null) ...[gap, ErrorText(_error!)],
        const SizedBox(height: JanSpace.lg),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Save settings')),
      ],
    );
  }
}

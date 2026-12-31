import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../admin/admin_api.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// Society Admin: a charge that is not the maintenance, for all flats, a block
/// or some flats. Each flat gets its own bill.
class ExtraChargeScreen extends StatefulWidget {
  final Future<List<FlatInfo>> Function()? loadAll;
  final Future<int> Function(String title, int amount, DateTime dueOn, List<String>? unitIds)? send;
  const ExtraChargeScreen({super.key, this.loadAll, this.send});

  @override
  State<ExtraChargeScreen> createState() => _ExtraChargeScreenState();
}

class _ExtraChargeScreenState extends LivingState<ExtraChargeScreen, List<FlatInfo>> {
  final _title = TextEditingController();
  final _amount = TextEditingController();
  DateTime _dueOn = todayDate().add(const Duration(days: 10));
  bool _all = true;
  final Set<String> _chosen = {};
  String? _problem;

  @override
  String get title => 'Extra charge';

  @override
  Future<List<FlatInfo>> load() => widget.loadAll?.call() ?? AdminApi.instance.flats();

  @override
  void dispose() {
    _title.dispose();
    _amount.dispose();
    super.dispose();
  }

  Future<void> _send(List<FlatInfo> flats) async {
    final amount = int.tryParse(_amount.text) ?? 0;
    final count = _all ? flats.length : _chosen.length;
    final problem = _title.text.trim().isEmpty
        ? 'Write what the charge is for'
        : amount < 1
            ? 'Enter the amount in whole rupees'
            : count == 0
                ? 'Choose at least one flat'
                : null;
    setState(() => _problem = problem);
    if (problem != null) return;
    final navigator = Navigator.of(context);
    final yes = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Send this charge?'),
        content: Text(trs('{0} flats get a bill of {1} each. They are told at once.')
            .replaceAll('{0}', '$count')
            .replaceAll('{1}', rupees(amount))),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Send bills')),
        ],
      ),
    );
    if (yes != true || !mounted) return;
    final sent = await run(
        () => (widget.send ?? BillingApi.instance.extraCharge)(
            _title.text.trim(), amount, _dueOn, _all ? null : _chosen.toList()),
        'Bills sent');
    if (sent && navigator.mounted) navigator.pop();
  }

  @override
  List<Widget> rows(List<FlatInfo> data) {
    final blocks = {for (final f in data) if (f.blockName != null) f.blockName!}.toList()..sort();
    return [
      TextField(
        controller: _title,
        maxLength: 60,
        decoration: InputDecoration(labelText: trs('What is it for?'), hintText: trs('Example: Lost gate card')),
      ),
      TextField(
        controller: _amount,
        keyboardType: TextInputType.number,
        inputFormatters: rupeeInput,
        decoration: InputDecoration(labelText: trs('Amount for each flat'), prefixText: '₹ '),
      ),
      const SizedBox(height: JanSpace.sm),
      DayField(
        label: 'Pay by',
        value: _dueOn,
        first: todayDate(),
        last: todayDate().add(const Duration(days: 180)),
        onChanged: (d) => setState(() => _dueOn = d),
      ),
      const SizedBox(height: JanSpace.sm),
      Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          HelpdeskFilterChip(label: 'All flats', selected: _all, onTap: () => setState(() => _all = true)),
          HelpdeskFilterChip(label: 'Choose flats', selected: !_all, onTap: () => setState(() => _all = false)),
        ],
      ),
      if (!_all) ...[
        const SizedBox(height: JanSpace.sm),
        if (blocks.isNotEmpty)
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final b in blocks)
                ActionChip(
                  label: Text(trs('Add all of {0}').replaceAll('{0}', b)),
                  onPressed: () =>
                      setState(() => _chosen.addAll([for (final f in data) if (f.blockName == b) f.unitId])),
                ),
            ],
          ),
        const SizedBox(height: JanSpace.xs),
        Text(trs('{0} chosen').replaceAll('{0}', '${_chosen.length}'),
            style: const TextStyle(fontWeight: FontWeight.w700)),
        const SizedBox(height: JanSpace.xs),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final f in data)
              FilterChip(
                label: Text(f.label),
                selected: _chosen.contains(f.unitId),
                onSelected: (on) => setState(() => on ? _chosen.add(f.unitId) : _chosen.remove(f.unitId)),
              ),
          ],
        ),
      ],
      const SizedBox(height: JanSpace.md),
      if (_problem != null) ...[ErrorText(_problem!), const SizedBox(height: JanSpace.sm)],
      FilledButton.icon(
        onPressed: busy ? null : () => _send(data),
        icon: const Icon(Icons.send_rounded),
        label: const Text('Send bills'),
      ),
      const SizedBox(height: JanSpace.xs),
      Text('The flats see it in My bills and pay it like the maintenance. The late penalty is the same.',
          style: TextStyle(color: JanColors.muted)),
    ];
  }
}

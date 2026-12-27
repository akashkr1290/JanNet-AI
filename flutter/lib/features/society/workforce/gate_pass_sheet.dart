import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../billing/billing_widgets.dart';
import 'workforce_api.dart';

/// Resident: a gate pass. The guard sees at the gate what this person may
/// take out of the society on that day.
class GatePassSheet extends StatefulWidget {
  final List<DailyHelper> helpers;
  const GatePassSheet({super.key, required this.helpers});

  /// True when a pass was made.
  static Future<bool> open(BuildContext context, List<DailyHelper> helpers) async =>
      await showModalBottomSheet<bool>(
        context: context,
        isScrollControlled: true,
        showDragHandle: true,
        builder: (_) => GatePassSheet(helpers: helpers),
      ) ??
      false;

  @override
  State<GatePassSheet> createState() => _GatePassSheetState();
}

class _GatePassSheetState extends State<GatePassSheet> {
  final _items = TextEditingController();
  late DailyHelper _helper = widget.helpers.first;
  late String? _unitId = _helper.flats.isEmpty ? null : _helper.flats.first.unitId;
  int _daysAhead = 0;
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _items.dispose();
    super.dispose();
  }

  void _pick(DailyHelper helper) => setState(() {
        _helper = helper;
        _unitId = helper.flats.isEmpty ? null : helper.flats.first.unitId;
      });

  Future<void> _save() async {
    final unitId = _unitId;
    if (unitId == null || _items.text.trim().isEmpty) {
      setState(() => _error = 'Write what may be taken out');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    final now = todayDate();
    try {
      await WorkforceApi.instance.addGatePass(
          _helper.helperId, unitId, _items.text, DateTime(now.year, now.month, now.day + _daysAhead));
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) => Padding(
        padding: EdgeInsets.fromLTRB(
            JanSpace.md, 0, JanSpace.md, JanSpace.md + MediaQuery.viewInsetsOf(context).bottom),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('Gate pass', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text('The guard sees what this person may take out of the society.',
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.sm),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  if (widget.helpers.length > 1)
                    for (final h in widget.helpers)
                      ChoiceChip(
                          label: Text(h.name),
                          selected: _helper.helperId == h.helperId,
                          onSelected: (_) => _pick(h))
                  else
                    Text(_helper.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                ],
              ),
              if (_helper.flats.length > 1) ...[
                const SizedBox(height: JanSpace.xs),
                Wrap(
                  spacing: JanSpace.xs,
                  children: [
                    for (final f in _helper.flats)
                      ChoiceChip(
                          label: Text(f.unitLabel),
                          selected: _unitId == f.unitId,
                          onSelected: (_) => setState(() => _unitId = f.unitId)),
                  ],
                ),
              ],
              const SizedBox(height: JanSpace.sm),
              TextField(
                controller: _items,
                maxLength: 200,
                textCapitalization: TextCapitalization.sentences,
                decoration:
                    InputDecoration(labelText: trs('What may be taken out'), hintText: trs('2 bags of old clothes')),
              ),
              Wrap(
                spacing: JanSpace.xs,
                children: [
                  for (final (i, label) in const ['Today', 'Tomorrow'].indexed)
                    ChoiceChip(
                        label: Text(label),
                        selected: _daysAhead == i,
                        onSelected: (_) => setState(() => _daysAhead = i)),
                ],
              ),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
              const SizedBox(height: JanSpace.md),
              FilledButton(
                  onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Make the gate pass')),
            ],
          ),
        ),
      );
}

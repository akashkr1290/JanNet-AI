import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../household/household_api.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// Answer a delivery before it comes, so the guard does not have to ask.
class ExpectedDeliveryScreen extends StatefulWidget {
  final Future<(List<Home>, List<ExpectedDelivery>)> Function()? loadAll;
  const ExpectedDeliveryScreen({super.key, this.loadAll});

  @override
  State<ExpectedDeliveryScreen> createState() => _ExpectedDeliveryScreenState();
}

class _ExpectedDeliveryScreenState
    extends LivingState<ExpectedDeliveryScreen, (List<Home>, List<ExpectedDelivery>)> {
  static const _companies = ['Swiggy', 'Zomato', 'Blinkit', 'Zepto', 'Amazon', 'Flipkart'];

  final _company = TextEditingController();
  DateTime _day = todayDate();
  String _decision = ExpectedDelivery.letIn;
  String? _unitId;

  @override
  void dispose() {
    _company.dispose();
    super.dispose();
  }

  @override
  String get title => 'Expected delivery';

  @override
  Future<(List<Home>, List<ExpectedDelivery>)> load() async {
    final (homes, list) = await (widget.loadAll?.call() ??
        (HouseholdApi.instance.mine(), LivingApi.instance.expected()).wait);
    final mine = homes.where((h) => h.atHome && h.rights.makeCodes).toList();
    if (_unitId == null && mine.isNotEmpty) _unitId = mine.first.unitId;
    return (mine, list);
  }

  Future<void> _save() async {
    if (_company.text.trim().length < 2) {
      setState(() => error = trs('Write the company, for example Swiggy'));
      return;
    }
    final saved = await run(
        () => LivingApi.instance.expect(_unitId!, _company.text.trim(), _day, _decision), 'Saved. The guard will not ask you.');
    if (saved) _company.clear();
  }

  @override
  List<Widget> rows((List<Home>, List<ExpectedDelivery>) data) {
    final (homes, list) = data;
    final today = todayDate();
    return [
      if (homes.isEmpty)
        const JanBanner(message: 'You are not allowed to do this for the flat. Ask the owner or the tenant to allow it.')
      else ...[
        FlatChoice(homes: homes, unitId: _unitId, onChanged: (id) => setState(() => _unitId = id)),
        TextField(
          controller: _company,
          maxLength: 60,
          textCapitalization: TextCapitalization.words,
          decoration: InputDecoration(labelText: trs('Company'), counterText: ''),
        ),
        const SizedBox(height: JanSpace.xs),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final c in _companies)
              HelpdeskFilterChip(
                  label: c, selected: _company.text == c, onTap: () => setState(() => _company.text = c)),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
        DayField(
          label: 'Day',
          value: _day,
          first: today,
          last: today.add(const Duration(days: 7)),
          onChanged: (d) => setState(() => _day = d),
        ),
        const SizedBox(height: JanSpace.sm),
        SegmentedButton<String>(
          showSelectedIcon: false,
          segments: const [
            ButtonSegment(value: ExpectedDelivery.letIn, label: Text('Let in')),
            ButtonSegment(value: ExpectedDelivery.leaveAtGate, label: Text('Leave at gate')),
          ],
          selected: {_decision},
          onSelectionChanged: (s) => setState(() => _decision = s.first),
        ),
        const SizedBox(height: JanSpace.xs),
        Text('For one delivery of this company on this day. You get a notification when it comes.',
            style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
        FilledButton(onPressed: busy ? null : _save, child: const Text('Tell the guard')),
      ],
      if (list.isNotEmpty) const JanSectionHeader(title: 'Expected'),
      for (final e in list)
        LivingRow(
          icon: Icons.inventory_2_outlined,
          title: e.company,
          lines: [
            [
              dayLabel(e.expectedOn),
              trs(e.decision == ExpectedDelivery.letIn ? 'Let in' : 'Leave at gate'),
              e.unitLabel,
            ].join('  |  '),
          ],
          trailing: homes.isEmpty
              ? null
              : IconButton(
                  tooltip: trs('Remove {0}').replaceAll('{0}', e.company),
                  onPressed: busy ? null : () => run(() => LivingApi.instance.cancelExpected(e.deliveryId), 'Removed'),
                  icon: Icon(Icons.close_rounded, color: JanColors.muted),
                ),
        ),
    ];
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../living/living_widgets.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// Society Admin: what the society wants to spend from April to March, and
/// what it spent so far.
class BudgetScreen extends StatefulWidget {
  final Future<Budget> Function(int? year)? loadYear;
  const BudgetScreen({super.key, this.loadYear});

  @override
  State<BudgetScreen> createState() => _BudgetScreenState();
}

class _BudgetScreenState extends LivingState<BudgetScreen, Budget> {
  static final int _now = DateTime.now().month < 4 ? DateTime.now().year - 1 : DateTime.now().year;
  int _year = _now;

  @override
  String get title => 'Budget';

  @override
  Future<Budget> load() => (widget.loadYear ?? BillingApi.instance.budget)(_year);

  void _show(int year) {
    _year = year;
    reload();
  }

  Future<void> _plan(String kind, int planned) async {
    final amount = TextEditingController(text: planned == 0 ? '' : '$planned');
    final saved = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: ExpenseKind.label(kind),
        action: 'Save',
        fields: (context, refresh) => [
          TextField(
            controller: amount,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Planned for the whole year'), prefixText: '₹ '),
          ),
        ],
        onDone: () async {
          await BillingApi.instance.saveBudget(_year, {kind: int.tryParse(amount.text) ?? 0});
          return null;
        },
      ),
    );
    if (saved == true && mounted) reload();
  }

  Widget _line(String kind, int planned, int spent) {
    final over = planned > 0 && spent > planned;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        onTap: () => _plan(kind, planned),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AmountLine(ExpenseKind.label(kind), rupees(spent), strong: true),
            Text(
                planned == 0
                    ? trs('Nothing planned. Tap to plan.')
                    : over
                        ? trs('{0} more than planned ({1})')
                            .replaceAll('{0}', rupees(spent - planned))
                            .replaceAll('{1}', rupees(planned))
                        : trs('of {0} planned').replaceAll('{0}', rupees(planned)),
                style: TextStyle(fontSize: 13, color: over ? JanColors.error : JanColors.muted)),
            if (planned > 0) ...[
              const SizedBox(height: 6),
              ExcludeSemantics(
                child: LinearProgressIndicator(
                  value: (spent / planned).clamp(0, 1).toDouble(),
                  minHeight: 8,
                  borderRadius: BorderRadius.circular(4),
                  color: over ? JanColors.error : JanColors.teal,
                  backgroundColor: JanColors.surfaceAlt,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  @override
  List<Widget> rows(Budget data) => [
        Row(
          children: [
            IconButton(
                tooltip: trs('Earlier year'),
                onPressed: () => _show(_year - 1),
                icon: const Icon(Icons.chevron_left_rounded)),
            Expanded(
              child: Text(
                  '${monthLabel('${data.year}-04')} - ${monthLabel('${data.year + 1}-03')}',
                  textAlign: TextAlign.center,
                  style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
            ),
            IconButton(
                tooltip: trs('Later year'),
                onPressed: _year > _now ? null : () => _show(_year + 1),
                icon: const Icon(Icons.chevron_right_rounded)),
          ],
        ),
        const SizedBox(height: JanSpace.xs),
        Row(
          children: [
            Expanded(child: MoneyCard(label: 'Planned', amount: data.planned)),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: MoneyCard(label: 'Spent', amount: data.spent)),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
        for (final (kind, planned, spent) in data.lines) _line(kind, planned, spent),
        Text('The spent amounts come from the expenses and their kind. Only the Society Admin sees the budget.',
            style: TextStyle(fontSize: 13, color: JanColors.muted)),
      ];
}

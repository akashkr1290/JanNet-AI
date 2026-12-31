import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'billing_api.dart';
import 'billing_widgets.dart';

/// "Society ledger" for residents.
class LedgerScreen extends StatelessWidget {
  const LedgerScreen({super.key});

  @override
  Widget build(BuildContext context) => JanPage(
        title: 'Society ledger',
        maxWidth: 760,
        body: ListView(padding: const EdgeInsets.all(JanSpace.md), children: const [LedgerView()]),
      );
}

/// Money in, money out and what is left in a month.
class LedgerView extends StatefulWidget {
  const LedgerView({super.key});

  @override
  State<LedgerView> createState() => _LedgerViewState();
}

class _LedgerViewState extends State<LedgerView> {
  final String _now = periodOf(DateTime.now());
  late String _period = _now;
  late Future<Ledger> _future = BillingApi.instance.ledger(_period);

  void _show(String period) => setState(() {
        _period = period;
        _future = BillingApi.instance.ledger(period);
      });

  @override
  Widget build(BuildContext context) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          MonthBar(period: _period, last: _now, onChanged: _show),
          const SizedBox(height: JanSpace.xs),
          FutureBuilder<Ledger>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
              if (snapshot.hasError) {
                return JanErrorState(message: snapshot.error.toString(), onRetry: () => _show(_period));
              }
              return LedgerCard(ledger: snapshot.data!);
            },
          ),
          const SizedBox(height: JanSpace.sm),
          Text(
            'All residents of this society can see this page. It never shows which flat has not paid. Each flat sees only its own dues.',
            style: TextStyle(color: JanColors.muted),
          ),
          const SizedBox(height: JanSpace.sm),
          Align(
            alignment: Alignment.centerLeft,
            child: OutlinedButton.icon(
              onPressed: () => openFile(context, () => BillingApi.instance.ledgerPdf(_period)),
              icon: const Icon(Icons.download_rounded),
              label: const Text('Download as PDF'),
            ),
          ),
        ],
      );
}

class LedgerCard extends StatelessWidget {
  final Ledger ledger;
  const LedgerCard({super.key, required this.ledger});

  @override
  Widget build(BuildContext context) {
    final l = ledger;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: MoneyCard(label: 'Money in', amount: l.moneyIn)),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: MoneyCard(label: 'Money out', amount: l.moneyOut)),
          ],
        ),
        const SizedBox(height: JanSpace.xs),
        JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AmountLine('Received from bills', '+ ${rupees(l.fromBills)}'),
              Text(
                trs('{0} of {1} bills of this month are paid')
                    .replaceAll('{0}', '${l.billsPaid}')
                    .replaceAll('{1}', '${l.billsSent}'),
                style: TextStyle(fontSize: 13, color: JanColors.muted),
              ),
              for (final i in l.otherIncome) ...[
                AmountLine(i.title, '+ ${rupees(i.amount)}'),
                Text(dayLabel(i.receivedOn), style: TextStyle(fontSize: 13, color: JanColors.muted)),
              ],
              const Divider(),
              if (l.expenses.isEmpty) Text('No expenses this month.', style: TextStyle(color: JanColors.muted)),
              for (final e in l.expenses) ...[
                AmountLine(e.title, '- ${rupees(e.amount)}'),
                Text(
                    [
                      dayLabel(e.spentOn),
                      if (e.kind != ExpenseKind.other) trs(ExpenseKind.label(e.kind)),
                      if (e.billAdded) trs('Bill added'),
                    ].join('  |  '),
                    style: TextStyle(fontSize: 13, color: JanColors.muted)),
              ],
              const Divider(),
              AmountLine('Left this month', rupees(l.left), strong: true),
            ],
          ),
        ),
      ],
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../living/living_widgets.dart';

/// Expenses above the limit: a second person of the admin team says yes or no.
class ApprovalsScreen extends StatefulWidget {
  final Future<Approvals> Function()? loadAll;
  const ApprovalsScreen({super.key, this.loadAll});

  @override
  State<ApprovalsScreen> createState() => _ApprovalsScreenState();
}

class _ApprovalsScreenState extends LivingState<ApprovalsScreen, Approvals> {
  @override
  String get title => 'Big expenses';

  @override
  Future<Approvals> load() => widget.loadAll?.call() ?? BillingApi.instance.approvals();

  Future<void> _limit(int now) async {
    final amount = TextEditingController(text: now == 0 ? '10000' : '$now');
    final saved = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Two people for big expenses',
        action: 'Save',
        fields: (context, refresh) => [
          Text('An expense above this needs a yes from a second person: a Society Admin, the Treasurer or the committee.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: amount,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Above'), prefixText: '₹ '),
          ),
        ],
        onDone: () async {
          final limit = int.tryParse(amount.text) ?? 0;
          if (limit < 1) return 'Enter the amount in whole rupees';
          await BillingApi.instance.setApprovalLimit(limit);
          return null;
        },
      ),
    );
    if (saved == true && mounted) reload();
  }

  Future<void> _no(Approval a) async {
    final done = await askReason(
      context,
      title: 'Say no?',
      message: 'The expense is not entered. The person who asked sees your reason.',
      action: 'Say no',
      run: (reason) => BillingApi.instance.decideApproval(a.requestId, false, reason),
    );
    if (done && mounted) reload();
  }

  static String _status(Approval a) => switch (a.status) {
        'YES' => trs('{0} said yes').replaceAll('{0}', a.decidedBy ?? ''),
        'NO' => trs('{0} said no: {1}').replaceAll('{0}', a.decidedBy ?? '').replaceAll('{1}', a.reason ?? ''),
        'BACK' => trs('Taken back'),
        _ => trs('Waits for a second person'),
      };

  Widget _card(Approval a) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AmountLine(a.title, rupees(a.amount), strong: true),
              Text(
                  [trs(ExpenseKind.label(a.kind)), dayLabel(a.spentOn), trs('asked by {0}').replaceAll('{0}', a.askedBy)]
                      .join('  |  '),
                  style: TextStyle(color: JanColors.muted)),
              Text(_status(a),
                  style: TextStyle(
                      fontWeight: FontWeight.w700, color: a.waiting ? JanColors.amberDark : JanColors.muted)),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  if (a.billAdded)
                    TextButton.icon(
                        onPressed: () => openFile(context, () => BillingApi.instance.approvalPhoto(a.requestId)),
                        icon: const Icon(Icons.image_outlined),
                        label: const Text('See the bill')),
                  if (a.canDecide) ...[
                    FilledButton(
                        onPressed: busy
                            ? null
                            : () => run(() => BillingApi.instance.decideApproval(a.requestId, true),
                                'It is in the ledger now'),
                        child: const Text('Yes, enter it')),
                    OutlinedButton(onPressed: busy ? null : () => _no(a), child: const Text('No')),
                  ],
                  if (a.waiting && a.mine)
                    TextButton(
                        onPressed: busy
                            ? null
                            : () => run(() => BillingApi.instance.decideApproval(a.requestId, false), 'Taken back'),
                        child: const Text('Take back')),
                ],
              ),
            ],
          ),
        ),
      );

  @override
  List<Widget> rows(Approvals data) => [
        JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                  data.limit == 0
                      ? trs('Off: every expense is entered at once.')
                      : trs('Expenses above {0} need a second person.').replaceAll('{0}', rupees(data.limit)),
                  style: const TextStyle(fontWeight: FontWeight.w700)),
              Text('Salaries and booking money are not asked for.', style: TextStyle(color: JanColors.muted)),
              if (data.canChange)
                Wrap(
                  children: [
                    TextButton(
                        onPressed: busy ? null : () => _limit(data.limit),
                        child: Text(data.limit == 0 ? 'Switch on' : 'Change the amount')),
                    if (data.limit > 0)
                      TextButton(
                          onPressed: busy
                              ? null
                              : () => run(() => BillingApi.instance.setApprovalLimit(0), 'Switched off'),
                          child: const Text('Switch off')),
                  ],
                ),
            ],
          ),
        ),
        const SizedBox(height: JanSpace.sm),
        if (data.requests.isEmpty) Text('Nothing waits.', style: TextStyle(color: JanColors.muted)),
        for (final a in data.requests) _card(a),
      ];
}

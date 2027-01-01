import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../living/living_widgets.dart';
import 'office_api.dart';

/// The month in numbers, and files to download.
class ReportsScreen extends StatefulWidget {
  final Future<MonthReport> Function(String period)? loadMonth;
  const ReportsScreen({super.key, this.loadMonth});

  @override
  State<ReportsScreen> createState() => _ReportsScreenState();
}

class _ReportsScreenState extends LivingState<ReportsScreen, MonthReport> {
  final String _now = periodOf(DateTime.now());
  late String _period = _now;

  @override
  String get title => 'Reports';

  @override
  Future<MonthReport> load() => (widget.loadMonth ?? OfficeApi.instance.report)(_period);

  Widget _bar(String label, int amount, int most, Color color) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AmountLine(label, rupees(amount)),
            ExcludeSemantics(
              child: LinearProgressIndicator(
                value: most == 0 ? 0 : amount / most,
                minHeight: 10,
                borderRadius: BorderRadius.circular(5),
                color: color,
                backgroundColor: JanColors.surfaceAlt,
              ),
            ),
          ],
        ),
      );

  Widget _numbers(List<(String, String)> numbers) => Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final (value, label) in numbers)
            Expanded(
              child: MergeSemantics(
                child: Column(
                  children: [
                    Text(value,
                        textAlign: TextAlign.center,
                        style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800, color: JanColors.navy)),
                    Text(label, textAlign: TextAlign.center, style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  ],
                ),
              ),
            ),
        ],
      );

  Widget _file(IconData icon, String title, String line, String kind, String type) => LivingRow(
        icon: icon,
        title: title,
        lines: [trs(line)],
        onTap: () => openFile(context, () => OfficeApi.instance.download(kind, _period)),
        trailing: Text(type, style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.primary)),
      );

  static String _hours(int hours) => hours < 48
      ? trs('{0} hours').replaceAll('{0}', '$hours')
      : trs('{0} days').replaceAll('{0}', (hours / 24).toStringAsFixed(1));

  @override
  List<Widget> rows(MonthReport data) {
    final r = data;
    final most = r.moneyIn > r.moneyOut ? r.moneyIn : r.moneyOut;
    return [
      MonthBar(
          period: _period,
          last: _now,
          onChanged: (p) {
            _period = p;
            reload();
          }),
      JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _bar('Came in', r.moneyIn, most, JanColors.teal),
            _bar('Spent', r.moneyOut, most, JanColors.amberDark),
            AmountLine('Left this month', rupees(r.left), strong: true),
            Text(
                [
                  trs('{0} the month before').replaceAll('{0}', rupees(r.leftBefore)),
                  if (r.billsSent > 0)
                    trs('{0} of {1} bills paid')
                        .replaceAll('{0}', '${r.billsPaid}')
                        .replaceAll('{1}', '${r.billsSent}'),
                ].join('  |  '),
                style: TextStyle(fontSize: 13, color: JanColors.muted)),
          ],
        ),
      ),
      const JanSectionHeader(title: 'Repairs'),
      JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _numbers([
              ('${r.repairsFixed}', 'fixed'),
              ('${r.repairsOpen}', 'still open'),
              (r.averageHours == null ? '-' : _hours(r.averageHours!), 'on average'),
            ]),
            if (r.repairKinds.isNotEmpty) ...[
              const Divider(),
              Text(
                  trs('Most often: {0}')
                      .replaceAll('{0}', [for (final (name, n) in r.repairKinds) '${trs(name)} $n'].join(', ')),
                  style: TextStyle(color: JanColors.muted)),
            ],
          ],
        ),
      ),
      const JanSectionHeader(title: 'Gate'),
      JanCard(
        child: _numbers([
          ('${r.visitors}', 'visitors'),
          ('${r.deliveries}', 'deliveries'),
          ('${r.roundsComplete} / ${r.rounds}', 'complete rounds'),
        ]),
      ),
      const JanSectionHeader(title: 'Download'),
      _file(Icons.picture_as_pdf_outlined, 'Month report', 'For the committee, without names', 'REPORT', 'PDF'),
      if (r.money) ...[
        _file(Icons.receipt_long_outlined, 'Bills', 'Every flat and what it paid', 'BILLS', 'Excel'),
        _file(Icons.currency_rupee_rounded, 'Payments', 'With day, method and UTR number', 'PAYMENTS', 'Excel'),
        _file(Icons.account_balance_wallet_outlined, 'Income and expenses', 'For the accountant', 'EXPENSES', 'Excel'),
      ],
      if (r.admin) _file(Icons.badge_outlined, 'Staff attendance', 'Days and salary', 'ATTENDANCE', 'Excel'),
      Text('The Excel files are CSV tables. Excel and Google Sheets open them.',
          style: TextStyle(fontSize: 13, color: JanColors.muted)),
    ];
  }
}

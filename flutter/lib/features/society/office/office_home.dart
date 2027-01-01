import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../billing/billing_screen.dart';
import '../billing/budget_screen.dart';
import '../billing/dues_screen.dart';
import '../billing/ledger_view.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'approvals_screen.dart';
import 'documents_screen.dart';
import 'machines_screen.dart';
import 'meetings_screen.dart';
import 'reports_screen.dart';

/// Tab "Office" of the Treasurer and the committee.
class OfficeHome extends StatelessWidget {
  final bool? treasurer;
  const OfficeHome({super.key, this.treasurer});

  @override
  Widget build(BuildContext context) {
    final money = treasurer ?? SocietySession.instance.hasRole(SocietyRole.treasurer);
    Widget tile(IconData icon, String title, String line, Widget screen) => LivingRow(
          icon: icon,
          title: title,
          lines: [trs(line)],
          onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen)),
          trailing: Icon(Icons.chevron_right_rounded, color: JanColors.muted),
        );
    return ListView(
      padding: const EdgeInsets.all(JanSpace.md),
      children: [
        if (money) ...[
          tile(Icons.currency_rupee_rounded, 'Accounting and Billing',
              'Monthly bills, payments, expenses and the ledger.', const BillingScreen()),
          tile(Icons.assignment_late_outlined, 'Unpaid bills', 'All months together, with reminders.',
              const DuesScreen()),
        ],
        tile(Icons.how_to_reg_outlined, 'Big expenses', 'Say yes or no to an expense above the limit.',
            const ApprovalsScreen()),
        tile(Icons.assessment_outlined, 'Reports', 'Money, repairs and gate of a month.', const ReportsScreen()),
        tile(Icons.menu_book_outlined, 'Society ledger', 'What the society received and what it spent.',
            const LedgerScreen()),
        tile(Icons.bar_chart_rounded, 'Budget', 'Planned and spent from April to March.', const BudgetScreen()),
        tile(Icons.build_outlined, 'Machines and services', 'Service dates, contracts and papers that end.',
            const MachinesScreen()),
        tile(Icons.folder_outlined, 'Documents and rules', 'Papers for residents and for the admin team.',
            const DocumentsScreen()),
        tile(Icons.groups_2_outlined, 'Meetings', 'What is to be decided, voting and minutes.',
            const MeetingsScreen()),
      ],
    );
  }
}

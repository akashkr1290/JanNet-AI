import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import '../society_staff_screen.dart';
import 'approvals_screen.dart';

/// Society Admin: who else leads the society and what each role may do.
class TeamScreen extends StatefulWidget {
  final Future<List<MemberInfo>> Function()? loadAll;
  const TeamScreen({super.key, this.loadAll});

  @override
  State<TeamScreen> createState() => _TeamScreenState();
}

class _TeamScreenState extends LivingState<TeamScreen, List<MemberInfo>> {
  @override
  String get title => 'Admin team';

  @override
  Future<List<MemberInfo>> load() => widget.loadAll?.call() ?? SocietyApi.instance.members('APPROVED');

  Future<void> _add() async {
    final added = await showDialog<bool>(
        context: context, builder: (_) => const AddStaffDialog(roles: SocietyRole.team, role: SocietyRole.treasurer));
    if (added == true && mounted) reload();
  }

  Future<void> _remove(MemberInfo m) async {
    final yes = await confirmAction(context,
        title: 'End this role?',
        message: trs('{0} keeps the flat, but not the tools of this role.').replaceAll('{0}', m.fullName),
        action: 'End the role');
    if (yes && mounted) {
      await run(() async {
        await SocietyApi.instance.remove(m.membershipId);
      }, 'Role ended');
    }
  }

  @override
  List<Widget> rows(List<MemberInfo> data) => [
        for (final (role, may) in const [
          (SocietyRole.admin, 'Everything.'),
          (
            SocietyRole.treasurer,
            'Bills, payments, expenses, budget and booking money. Not the UPI ID, members or the gate.'
          ),
          (
            SocietyRole.committee,
            'Reads the ledger, budget, reports, machines and papers, and can say yes to a big expense. Changes nothing and does not see which flat has not paid.'
          ),
        ]) ...[
          JanSectionHeader(title: SocietyRole.label(role)),
          Text(may, style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.xs),
          if (data.every((m) => m.role != role)) Text('Nobody yet.', style: TextStyle(color: JanColors.muted)),
          for (final m in data.where((m) => m.role == role))
            LivingRow(
              icon: Icons.person_outline_rounded,
              title: m.fullName,
              lines: [if (m.mobileLast4 != null) '******${m.mobileLast4}'],
              // Another Society Admin goes only with a second yes: People, Members.
              trailing: role == SocietyRole.admin
                  ? null
                  : TextButton(
                      onPressed: busy ? null : () => _remove(m),
                      child: Text('End the role', style: TextStyle(color: JanColors.error))),
            ),
        ],
        const SizedBox(height: JanSpace.sm),
        Align(
          alignment: Alignment.centerLeft,
          child: FilledButton.icon(
              onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Add a person')),
        ),
        const JanSectionHeader(title: 'Two people for big things'),
        LivingRow(
          icon: Icons.how_to_reg_outlined,
          title: 'Big expenses',
          lines: [trs('An expense above your limit needs a second yes.')],
          onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ApprovalsScreen())),
          trailing: Icon(Icons.chevron_right_rounded, color: JanColors.muted),
        ),
      ];
}

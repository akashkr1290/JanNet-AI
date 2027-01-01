import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../community/new_notice_screen.dart';
import '../community/review_posts_screen.dart';
import '../gate/gate_widgets.dart';
import '../gate/guard_desk_screen.dart';
import '../gate/resident_visitors_screen.dart';
import '../gate/sos_screen.dart';
import '../guard/reports_screen.dart';
import '../guard/rounds_screen.dart';
import '../household/resident_home.dart';
import '../living/amenities_screen.dart';
import '../living/moves_screen.dart';
import '../office/approvals_screen.dart';
import '../office/machines_screen.dart';
import '../society_api.dart';
import '../society_members_screen.dart';
import '../society_staff_screen.dart';
import '../workforce/workers_live_screen.dart';
import 'admin_api.dart';

/// Home of the Society Admin: what waits, the bills of the month, who is in
/// the society, and the tools used most. Everything else is in All tools.
class AdminHome extends StatefulWidget {
  /// Opens a tab by its label ('Money', 'Repairs', 'People', 'All tools').
  final ValueChanged<String> onOpenTab;
  final Future<AdminToday> Function()? load;
  const AdminHome({super.key, required this.onOpenTab, this.load});

  @override
  State<AdminHome> createState() => _AdminHomeState();
}

class _AdminHomeState extends State<AdminHome> {
  late Future<AdminToday> _future = _load();

  Future<AdminToday> _load() => (widget.load ?? AdminApi.instance.today)();

  void _reload() => setState(() {
        _future = _load();
      });

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload();
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<AdminToday>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          return RefreshIndicator(
            onRefresh: () async => _reload(),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
              children: _sections(snapshot.data!),
            ),
          );
        },
      );

  List<Widget> _sections(AdminToday t) {
    final waiting = [
      if (t.openSos > 0)
        _Waiting.urgent(Icons.sos_rounded, 'SOS is open', t.openSos, () => _open(const SosScreen())),
      if (t.lateRepairs > 0)
        _Waiting.urgent(Icons.handyman_outlined, 'Repairs past the time limit', t.lateRepairs,
            () => widget.onOpenTab('Repairs')),
      if (t.joinRequests > 0)
        _Waiting(Icons.how_to_reg_outlined, 'People want to join', t.joinRequests,
            () => _open(const SocietyMembersScreen()),
            note: trs('{0} with proof').replaceAll('{0}', '${t.joinRequestsWithProof}')),
      if (t.adminRemovals > 0)
        _Waiting(Icons.admin_panel_settings_outlined, 'Remove a Society Admin?', t.adminRemovals,
            () => _open(const SocietyMembersScreen(requests: false))),
      if (t.paymentsToCheck > 0)
        _Waiting(Icons.currency_rupee_rounded, 'Payments to check', t.paymentsToCheck, () => widget.onOpenTab('Money'),
            note: trs('Look up the UTR number in the bank account')),
      if (t.expensesToApprove > 0)
        _Waiting(Icons.how_to_reg_outlined, 'Big expenses need your yes', t.expensesToApprove,
            () => _open(const ApprovalsScreen())),
      if (t.machinesLate > 0)
        _Waiting.urgent(Icons.build_outlined, 'Machines late or not working', t.machinesLate,
            () => _open(const MachinesScreen())),
      if (t.bookingsToApprove > 0)
        _Waiting(Icons.event_available_outlined, 'Bookings to approve', t.bookingsToApprove,
            () => _open(const AmenitiesScreen())),
      if (t.movesToDecide > 0)
        _Waiting(Icons.local_shipping_outlined, 'Moving in or out to approve', t.movesToDecide,
            () => _open(const MovesScreen())),
      if (t.gateReports > 0)
        _Waiting(Icons.report_problem_outlined, 'Reports from the gate', t.gateReports,
            () => _open(const GuardReportsScreen())),
      if (t.repairsWithoutCategory > 0)
        _Waiting(Icons.category_outlined, 'Repairs without a category', t.repairsWithoutCategory,
            () => widget.onOpenTab('Repairs')),
      if (t.postsToReview > 0)
        _Waiting(Icons.campaign_outlined, 'Posts to check', t.postsToReview, () => _open(const ReviewPostsScreen())),
    ];
    final bills = t.bills;
    return [
      // An admin who also lives here: somebody at the gate for the own flat.
      if (SocietySession.instance.isResident) const GateWaitingBanner(),
      const JanSectionHeader(title: 'Needs you today'),
      if (waiting.isEmpty)
        JanCard(
          child: Row(
            children: [
              Icon(Icons.task_alt_rounded, color: JanColors.teal),
              const SizedBox(width: JanSpace.sm),
              const Expanded(child: Text('Nothing waits for you.', style: TextStyle(fontWeight: FontWeight.w700))),
            ],
          ),
        )
      else
        JanCard(
          padding: const EdgeInsets.symmetric(vertical: JanSpace.xxs),
          child: Column(
            children: [
              for (final (i, w) in waiting.indexed) ...[if (i > 0) Divider(height: 1, color: JanColors.divider), w],
            ],
          ),
        ),
      const SizedBox(height: JanSpace.md),
      _BillsPanel(bills: bills, onOpen: () => widget.onOpenTab('Money')),
      const JanSectionHeader(title: 'In the society now'),
      JanCard(
        child: Row(
          children: [
            for (final (n, label) in [
              (t.visitorsInside, 'visitors'),
              (t.dailyHelpInside, 'daily help'),
              (t.guardsOnDuty, 'guards'),
              (t.workersOnDuty, 'workers'),
            ])
              Expanded(
                child: MergeSemantics(
                  child: Column(
                    children: [
                      Text('$n', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800, color: JanColors.navy)),
                      Text(label, textAlign: TextAlign.center, style: TextStyle(fontSize: 13, color: JanColors.muted)),
                    ],
                  ),
                ),
              ),
          ],
        ),
      ),
      const JanSectionHeader(title: 'Work'),
      HomeActions([
        (Icons.campaign_outlined, 'Send notice', () => _open(const NewNoticeScreen())),
        (Icons.event_available_outlined, 'Facilities', () => _open(const AmenitiesScreen())),
        (Icons.badge_outlined, 'Staff', () => _open(const SocietyStaffScreen())),
        (Icons.map_outlined, 'Workers now', () => _open(const WorkersLiveScreen())),
        (Icons.door_front_door_outlined, 'Gate', () => _open(const GuardDeskScreen())),
        (Icons.route_outlined, 'Rounds', () => _open(const RoundsScreen())),
        (Icons.groups_outlined, 'People', () => widget.onOpenTab('People')),
        (Icons.grid_view_outlined, 'All tools', () => widget.onOpenTab('All tools')),
      ]),
    ];
  }
}

/// One line of "Needs you today": how many, what, and where to go.
class _Waiting extends StatelessWidget {
  final IconData icon;
  final String title;
  final int count;
  final String? note;
  final bool urgent;
  final VoidCallback onTap;
  const _Waiting(this.icon, this.title, this.count, this.onTap, {this.note}) : urgent = false;
  const _Waiting.urgent(this.icon, this.title, this.count, this.onTap)
      : urgent = true,
        note = null;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: JanSpace.md, vertical: 10),
          child: Row(
            children: [
              GateTile(
                icon: icon,
                background: urgent ? JanColors.errorLight : JanColors.primaryLight,
                foreground: urgent ? JanColors.error : JanColors.primary,
              ),
              const SizedBox(width: JanSpace.sm),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title, style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                    if (note != null) Text(note!, style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  ],
                ),
              ),
              Text('$count',
                  style: TextStyle(
                      fontSize: 17, fontWeight: FontWeight.w800, color: urgent ? JanColors.error : JanColors.primary)),
              Icon(Icons.chevron_right_rounded, color: JanColors.muted),
            ],
          ),
        ),
      );
}

/// The newest bills on a dark panel, or the invitation to make the first ones.
class _BillsPanel extends StatelessWidget {
  final BillsNow? bills;
  final VoidCallback onOpen;
  const _BillsPanel({required this.bills, required this.onOpen});

  @override
  Widget build(BuildContext context) {
    final b = bills;
    final soft = TextStyle(color: JanColors.onContrastSoft);
    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(color: JanColors.contrast, borderRadius: JanRadius.lgAll),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (b == null)
            Text('No bills sent yet.', style: soft)
          else ...[
            Row(
              children: [
                Expanded(child: Text(trs('Bills of {0}').replaceAll('{0}', monthLabel(b.period)), style: soft)),
                Text(trs('{0} of {1} paid').replaceAll('{0}', '${b.paid}').replaceAll('{1}', '${b.sent}'),
                    style: const TextStyle(color: JanColors.white, fontWeight: FontWeight.w700)),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            Text(trs('{0} received').replaceAll('{0}', rupees(b.received)),
                style: const TextStyle(color: JanColors.white, fontSize: 24, fontWeight: FontWeight.w800)),
            const SizedBox(height: JanSpace.sm),
            ClipRRect(
              borderRadius: BorderRadius.circular(5),
              child: LinearProgressIndicator(
                value: b.sent == 0 ? 0 : b.paid / b.sent,
                minHeight: 10,
                color: JanColors.white,
                backgroundColor: JanColors.white.withValues(alpha: 0.22),
              ),
            ),
            const SizedBox(height: JanSpace.xs),
            Text(
                b.stillDueCount == 0
                    ? trs('All bills are paid.')
                    : trs('{0} still due from {1} flats')
                        .replaceAll('{0}', rupees(b.stillDue))
                        .replaceAll('{1}', '${b.stillDueCount}'),
                style: soft),
          ],
          const SizedBox(height: JanSpace.sm),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: JanColors.white, foregroundColor: const Color(0xFF0A2A7A)),
            onPressed: onOpen,
            child: Text(b == null ? 'Set up bills' : 'Open bills'),
          ),
        ],
      ),
    );
  }
}

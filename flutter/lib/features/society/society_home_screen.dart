import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/jan_shell.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import '../auth/auth_navigation.dart';
import '../notifications/screens/notifications_screen.dart';
import '../notifications/unread_messages.dart';
import '../settings/screens/personal_settings_screen.dart';
import 'admin/admin_home.dart';
import 'admin/people_flats_screen.dart';
import 'audit/society_audit_screen.dart';
import 'billing/billing_screen.dart';
import 'billing/ledger_view.dart';
import 'billing/my_bills_screen.dart';
import 'community/community_board_screen.dart';
import 'gate/blocklist_screen.dart';
import 'gate/guard_desk_screen.dart';
import 'gate/register_day.dart';
import 'gate/resident_visitors_screen.dart';
import 'gate/sos_screen.dart';
import 'guard/reports_screen.dart';
import 'guard/rounds_screen.dart';
import 'guard/shift_screen.dart';
import 'guard/sos_alarm.dart';
import 'helpdesk/helpdesk_queue_screen.dart';
import 'helpdesk/helpdesk_workers_screen.dart';
import 'helpdesk/resident_helpdesk_screen.dart';
import 'helpdesk/staff_categories_screen.dart';
import 'helpdesk/worker_jobs_screen.dart';
import 'household/flat_activity_screen.dart';
import 'household/my_flat_screen.dart';
import 'household/resident_home.dart';
import 'living/amenities_screen.dart';
import 'living/contacts_screen.dart';
import 'living/moves_screen.dart';
import 'mode_picker_screen.dart';
import 'mode_switch.dart';
import 'office/documents_screen.dart';
import 'office/machines_screen.dart';
import 'office/meetings_screen.dart';
import 'office/office_home.dart';
import 'office/reports_screen.dart';
import 'office/team_screen.dart';
import 'society_api.dart';
import 'society_members_screen.dart';
import 'society_staff_screen.dart';
import 'society_units_screen.dart';
import 'staff/staff_pay_screen.dart';
import 'workforce/duty_screen.dart';
import 'workforce/my_daily_help_screen.dart';
import 'workforce/staff_gate_screen.dart';
import 'workforce/workers_live_screen.dart';

/// Home inside a society. Tabs depend on my roles in this society:
/// everyone gets Home; the Society Admin People, Money, Repairs and All tools;
/// the maintenance team Queue and Workers; workers My jobs and Duty; guards
/// Gate (first, for a person who is only a guard) and My shift; other residents
/// Helpdesk, Visitors and Community; residents My flat (people, rights and
/// requests); staff My roles. The Society Admin sees AdminHome, a person who is
/// only a resident ResidentHome, everyone else a list of what they can open.
class SocietyHomeScreen extends StatefulWidget {
  const SocietyHomeScreen({super.key});

  @override
  State<SocietyHomeScreen> createState() => _SocietyHomeScreenState();
}

class _SocietyHomeScreenState extends State<SocietyHomeScreen> {
  int _tab = 0;
  Timer? _messages;
  SosWatch? _sos;

  @override
  void initState() {
    super.initState();
    UnreadMessages.instance.check();
    if (_session.hasRole(SocietyRole.guard)) (_sos = SosWatch(navigator: () => Navigator.of(context))).start();
    _messages = Timer.periodic(const Duration(minutes: 1), (_) => UnreadMessages.instance.check());
  }

  @override
  void dispose() {
    _messages?.cancel();
    _sos?.stop();
    super.dispose();
  }

  SocietySession get _session => SocietySession.instance;

  bool get _resident => _session.isResident;
  /// Treasurer or committee, and not a Society Admin: gets the tab Office.
  bool get _office => _session.isTeam && !_session.isAdmin;
  /// Works for nobody: the home shows their flat.
  bool get _onlyResident => _resident && !_session.isAdmin && !_session.roles.any(SocietyRole.staff.contains);
  /// Only a guard: the gate opens first, and there is no page with everything else.
  bool get _onlyGuard => _session.roles.isNotEmpty && _session.roles.every((r) => r == SocietyRole.guard);
  bool get _staff => _session.isAdmin || _session.hasRole(SocietyRole.maintenance);

  /// Opens the tab with this label, or does nothing when this person has no such tab.
  void _openTab(String label) {
    final index = _destinations.indexWhere((d) => d.label == label);
    if (index >= 0) setState(() => _tab = index);
  }

  String get _roleLabel {
    final roles = _session.roles;
    if (roles.isEmpty) return 'Society';
    for (final r in [...SocietyRole.team, ...SocietyRole.staff, ...SocietyRole.residents]) {
      if (roles.contains(r)) return SocietyRole.label(r);
    }
    return 'Society';
  }

  Future<void> _logout() => confirmSignOut(context);

  void _changeSociety() =>
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ModePickerScreen()));

  List<JanDestination> get _destinations => [
        if (!_onlyGuard)
          JanDestination(
            label: 'Home',
            icon: Icons.home_outlined,
            selectedIcon: Icons.home_rounded,
            heading: _onlyResident ? null : _session.societyName ?? 'My society',
            builder: (_) => _onlyResident
                ? ResidentHome(onOpenTab: _openTab)
                : _session.isAdmin
                    ? AdminHome(onOpenTab: _openTab)
                    : _SocietyOverview(onOpenTab: _openTab),
          ),
        if (_office)
          JanDestination(
            label: 'Office',
            icon: Icons.business_center_outlined,
            selectedIcon: Icons.business_center_rounded,
            heading: 'Society office',
            builder: (_) => const OfficeHome(),
          ),
        if (_session.isAdmin) ...[
          JanDestination(
            label: 'People',
            icon: Icons.groups_outlined,
            selectedIcon: Icons.groups_rounded,
            heading: 'People and flats',
            builder: (_) => const PeopleFlatsScreen(),
          ),
          JanDestination(
            label: 'Money',
            icon: Icons.currency_rupee_outlined,
            selectedIcon: Icons.currency_rupee_rounded,
            heading: 'Accounting and Billing',
            builder: (_) => const BillingScreen(embedded: true),
          ),
        ],
        if (_staff)
          JanDestination(
            label: _session.isAdmin ? 'Repairs' : 'Queue',
            icon: Icons.list_alt_outlined,
            selectedIcon: Icons.list_alt_rounded,
            heading: 'Helpdesk queue',
            builder: (_) => const HelpdeskQueueScreen(embedded: true),
          ),
        if (_staff && !_session.isAdmin)
          JanDestination(
            label: 'Workers',
            icon: Icons.engineering_outlined,
            selectedIcon: Icons.engineering_rounded,
            heading: 'Workers',
            builder: (_) => const HelpdeskWorkersScreen(),
          ),
        if (_session.hasRole(SocietyRole.guard))
          JanDestination(
            label: 'Gate',
            icon: Icons.door_front_door_outlined,
            selectedIcon: Icons.door_front_door_rounded,
            heading: 'Gate',
            builder: (_) => const GuardDeskScreen(embedded: true),
          ),
        if (_session.hasRole(SocietyRole.guard))
          JanDestination(
            label: 'My shift',
            icon: Icons.schedule_outlined,
            selectedIcon: Icons.schedule_rounded,
            heading: 'My shift',
            builder: (_) => const ShiftScreen(),
          ),
        if (_session.hasRole(SocietyRole.worker))
          JanDestination(
            label: 'My jobs',
            icon: Icons.handyman_outlined,
            selectedIcon: Icons.handyman_rounded,
            heading: 'My jobs',
            builder: (_) => const WorkerJobsScreen(embedded: true),
          ),
        if (_session.hasRole(SocietyRole.worker))
          JanDestination(
            label: 'Duty',
            icon: Icons.location_on_outlined,
            selectedIcon: Icons.location_on_rounded,
            heading: 'Duty',
            builder: (_) => const DutyScreen(embedded: true),
          ),
        if (_resident && !_staff)
          JanDestination(
            label: 'Helpdesk',
            icon: Icons.handyman_outlined,
            selectedIcon: Icons.handyman_rounded,
            heading: 'Helpdesk',
            builder: (_) => const ResidentHelpdeskScreen(embedded: true),
          ),
        if (_resident && !_staff)
          JanDestination(
            label: 'Visitors',
            icon: Icons.door_front_door_outlined,
            selectedIcon: Icons.door_front_door_rounded,
            heading: 'Visitors',
            builder: (_) => const VisitorsTab(),
          ),
        if (_resident && !_staff)
          JanDestination(
            label: 'Community',
            icon: Icons.campaign_outlined,
            selectedIcon: Icons.campaign_rounded,
            heading: 'Community Board',
            builder: (_) => const CommunityBoardScreen(embedded: true),
          ),
        if (_session.isAdmin)
          JanDestination(
            label: 'All tools',
            icon: Icons.grid_view_outlined,
            selectedIcon: Icons.grid_view_rounded,
            heading: 'All tools',
            builder: (_) => _SocietyOverview(onOpenTab: _openTab),
          ),
        // At least two tabs for everybody; the Society Admin has enough without it.
        if (_resident || !_session.isAdmin)
          JanDestination(
            label: _resident ? 'My flat' : 'My roles',
            icon: Icons.person_outline_rounded,
            selectedIcon: Icons.person_rounded,
            heading: _resident ? 'My flat' : 'My roles',
            builder: (_) => _resident ? const MyFlatScreen(embedded: true) : const _MyMemberships(),
          ),
      ];

  @override
  Widget build(BuildContext context) {
    final destinations = _destinations;
    return JanShell(
      roleLabel: _roleLabel,
      modeSwitch: const HomeModeSwitch(current: HomeMode.society),
      identity: _onlyResident && _tab == 0
          ? null // the flat and the society are at the top of the page
          : Text(_session.societyName ?? 'My society',
              style: const TextStyle(fontWeight: FontWeight.w700), overflow: TextOverflow.ellipsis),
      currentIndex: _tab.clamp(0, destinations.length - 1),
      onDestinationSelected: (i) => setState(() => _tab = i),
      onLogout: _logout,
      actions: [
        JanShellAction(
          icon: Icons.notifications_none_rounded,
          tooltip: 'Notifications',
          dot: UnreadMessages.instance.any,
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const NotificationsScreen())),
        ),
        JanShellAction(
          icon: Icons.sos_rounded,
          tooltip: trs('SOS'),
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SosScreen())),
        ),
        JanShellAction(icon: Icons.swap_horiz_rounded, tooltip: trs('Change society'), onPressed: _changeSociety),
        JanShellAction(
          icon: Icons.settings_outlined,
          tooltip: trs('Settings'),
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const PersonalSettingsScreen())),
        ),
      ],
      destinations: destinations,
    );
  }
}

class _SocietyOverview extends StatelessWidget {
  /// Opens a tab by its label ('Flats', 'Members', 'My flat', 'Helpdesk', ...).
  final ValueChanged<String> onOpenTab;
  const _SocietyOverview({required this.onOpenTab});

  @override
  Widget build(BuildContext context) {
    final session = SocietySession.instance;
    final roles = session.roles.map((r) => trs(SocietyRole.label(r))).join(', ');
    final resident = session.roles.any(SocietyRole.residents.contains);
    return ListView(
      padding: const EdgeInsets.all(JanSpace.md),
      children: [
        if (resident) const GateWaitingBanner(),
        JanCard(
          child: Row(
            children: [
              Icon(Icons.apartment_rounded, color: JanColors.teal, size: 36),
              const SizedBox(width: JanSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(session.societyName ?? 'My society',
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                    Text('You are: {0}'.replaceAll('{0}', roles), style: TextStyle(color: JanColors.muted)),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: JanSpace.md),
        if (session.isAdmin) ...[
          const JanSectionHeader(title: 'Manage Community Structure'),
          _Step(
            icon: Icons.apartment_outlined,
            title: 'Manage Blocks and Units',
            subtitle: 'Add, edit or delete towers, flats, villas and shops.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SocietyUnitsScreen())),
          ),
          _Step(
            icon: Icons.how_to_reg_outlined,
            title: 'Manage Resident Access',
            subtitle: 'Check the flat and the proof before you approve.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SocietyMembersScreen())),
          ),
          _Step(
            icon: Icons.badge_outlined,
            title: 'Manage Facility Staff',
            subtitle: 'Invite guards, workers and maintenance staff with a link.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SocietyStaffScreen())),
          ),
          _Step(
            icon: Icons.event_note_outlined,
            title: 'Attendance and salary',
            subtitle: 'Days each guard and worker was on duty, and the salary for them.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const StaffPayScreen())),
          ),
          _Step(
            icon: Icons.admin_panel_settings_outlined,
            title: 'Admin team',
            subtitle: 'Treasurer, committee, and a second yes for big expenses.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const TeamScreen())),
          ),
          _Step(
            icon: Icons.engineering_outlined,
            title: 'Define Staff Categories',
            subtitle: 'Set the work each worker does, so the right one is suggested.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const StaffCategoriesScreen())),
          ),
          _Step(
            icon: Icons.campaign_outlined,
            title: 'Community Board',
            subtitle: 'Notices, polls and events, and posts that wait for your approval.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const CommunityBoardScreen())),
          ),
          _Step(
            icon: Icons.account_balance_wallet_outlined,
            title: 'Accounting and Billing',
            subtitle: 'Monthly bills, payments, expenses and the ledger.',
            onTap: () => onOpenTab('Money'),
          ),
          _Step(
            icon: Icons.event_available_outlined,
            title: 'Facilities',
            subtitle: 'Hall, gym, pool, guest room: hours, rules, closed days and all bookings.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AmenitiesScreen())),
          ),
          _Step(
            icon: Icons.local_shipping_outlined,
            title: 'Moving in or out',
            subtitle: 'Approve the day and the vehicle. The guard sees it on that day.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MovesScreen())),
          ),
          _Step(
            icon: Icons.build_outlined,
            title: 'Machines and services',
            subtitle: 'Lift, tank, fire safety, insurance: what is due when.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MachinesScreen())),
          ),
          _Step(
            icon: Icons.folder_outlined,
            title: 'Documents and rules',
            subtitle: 'House rules, forms and accounts as PDF.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const DocumentsScreen())),
          ),
          _Step(
            icon: Icons.groups_2_outlined,
            title: 'Meetings',
            subtitle: 'What is to be decided, voting and minutes.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MeetingsScreen())),
          ),
          _Step(
            icon: Icons.assessment_outlined,
            title: 'Reports',
            subtitle: 'Money, repairs and gate of a month, with files to download.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ReportsScreen())),
          ),
          _Step(
            icon: Icons.history_rounded,
            title: 'Audit log',
            subtitle: 'Who changed what, and when.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SocietyAuditScreen())),
          ),
        ],
        if (session.isAdmin || session.hasRole(SocietyRole.guard)) ...[
          const JanSectionHeader(title: 'Gate'),
          _Step(
            icon: Icons.door_front_door_outlined,
            title: 'Gate desk',
            subtitle: 'Log visitors, ask the flat, let in guests with a code and check vehicles.',
            onTap: () => session.hasRole(SocietyRole.guard)
                ? onOpenTab('Gate')
                : Navigator.of(context).push(MaterialPageRoute(builder: (_) => const GuardDeskScreen())),
          ),
          if (session.isAdmin) ...[
            _Step(
              icon: Icons.menu_book_outlined,
              title: 'Visitor register',
              subtitle: 'Every visitor of one day, to read or download.',
              onTap: () => openRegister(context),
            ),
            _Step(
              icon: Icons.block_rounded,
              title: 'Block list',
              subtitle: 'People and vehicles that are not let in.',
              onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const BlocklistScreen())),
            ),
          ],
          _Step(
            icon: Icons.report_problem_outlined,
            title: 'Reports from the gate',
            subtitle: 'What the guards reported, with photos.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const GuardReportsScreen())),
          ),
          _Step(
            icon: Icons.route_outlined,
            title: 'Rounds',
            subtitle: 'Places the guards pass, their QR codes and the last rounds.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const RoundsScreen())),
          ),
          _Step(
            icon: Icons.badge_outlined,
            title: 'Staff and daily help',
            subtitle: 'Mark maids, cooks, drivers and society staff in and out.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const StaffGateScreen())),
          ),
        ],
        if (session.roles.any((r) => r == SocietyRole.worker || r == SocietyRole.maintenance || r == SocietyRole.guard)) ...[
          const JanSectionHeader(title: 'Duty'),
          _Step(
            icon: Icons.location_on_outlined,
            title: 'My duty',
            subtitle: 'Start duty when you reach the society and end it when you leave.',
            onTap: () => session.hasRole(SocietyRole.worker)
                ? onOpenTab('Duty')
                : Navigator.of(context).push(MaterialPageRoute(builder: (_) => const DutyScreen())),
          ),
        ],
        if (session.isAdmin || session.hasRole(SocietyRole.maintenance)) ...[
          const JanSectionHeader(title: 'Workers'),
          _Step(
            icon: Icons.map_outlined,
            title: 'Workers now',
            subtitle: 'See who is on duty inside the society, their trade and open jobs.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const WorkersLiveScreen())),
          ),
        ],
        if (session.isAdmin || session.hasRole(SocietyRole.maintenance)) ...[
          const JanSectionHeader(title: 'Helpdesk'),
          _Step(
            icon: Icons.list_alt_outlined,
            title: 'Helpdesk queue',
            subtitle: 'Pick categories AI was not sure about and give jobs to workers.',
            onTap: () => onOpenTab(session.isAdmin ? 'Repairs' : 'Queue'),
          ),
        ],
        if (session.roles.any(SocietyRole.residents.contains)) ...[
          if (!session.isAdmin && !session.hasRole(SocietyRole.maintenance))
            const JanSectionHeader(title: 'Helpdesk'),
          _Step(
            icon: Icons.handyman_outlined,
            title: 'My complaints',
            subtitle: 'Report a problem at home or in the society and follow it until it is fixed.',
            onTap: () => session.isAdmin || session.hasRole(SocietyRole.maintenance)
                ? Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ResidentHelpdeskScreen()))
                : onOpenTab('Helpdesk'),
          ),
        ],
        if (resident) ...[
          const JanSectionHeader(title: 'My flat'),
          _Step(
            icon: Icons.group_outlined,
            title: 'People in my flat',
            subtitle: 'Add or remove people and set what they may do.',
            onTap: () => onOpenTab('My flat'),
          ),
          const JanSectionHeader(title: 'Bills'),
          _Step(
            icon: Icons.receipt_long_outlined,
            title: 'My bills',
            subtitle: 'Pay the maintenance with UPI and get your receipts.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MyBillsScreen())),
          ),
          _Step(
            icon: Icons.menu_book_outlined,
            title: 'Society ledger',
            subtitle: 'What the society received and what it spent.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const LedgerScreen())),
          ),
          const JanSectionHeader(title: 'Daily help'),
          _Step(
            icon: Icons.cleaning_services_outlined,
            title: 'Maid, cook and driver',
            subtitle: 'Add your daily help, see when they come and their days this month.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MyDailyHelpScreen())),
          ),
        ],
        if (resident) ...[
          const JanSectionHeader(title: 'Visitors'),
          _Step(
            icon: Icons.door_front_door_outlined,
            title: 'Visitors and guests',
            subtitle: 'Let visitors in, give guests a code in advance and list your vehicles.',
            onTap: () => session.isAdmin || session.hasRole(SocietyRole.maintenance)
                ? Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ResidentVisitorsScreen()))
                : onOpenTab('Visitors'),
          ),
        ],
        const JanSectionHeader(title: 'Contacts'),
        _Step(
          icon: Icons.phone_outlined,
          title: 'Contacts',
          subtitle: 'Gate, office, plumber and emergency numbers.',
          onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ContactsScreen())),
        ),
        if (resident && !session.isAdmin) ...[
          _Step(
            icon: Icons.groups_2_outlined,
            title: 'Meetings',
            subtitle: 'What is to be decided, voting and minutes.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MeetingsScreen())),
          ),
          _Step(
            icon: Icons.folder_outlined,
            title: 'Documents and rules',
            subtitle: 'House rules, forms and accounts as PDF.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const DocumentsScreen())),
          ),
        ],
        if (resident && !session.isAdmin)
          _Step(
            icon: Icons.event_available_outlined,
            title: 'Facilities',
            subtitle: 'Book the hall, gym or court.',
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AmenitiesScreen())),
          ),
        if (!session.isAdmin) ...[
          const JanSectionHeader(title: 'Community'),
          _Step(
            icon: Icons.campaign_outlined,
            title: 'Community Board',
            subtitle: 'Notices and events from the Society Admin, polls and posts from neighbours.',
            onTap: () => resident && !session.hasRole(SocietyRole.maintenance)
                ? onOpenTab('Community')
                : Navigator.of(context).push(MaterialPageRoute(builder: (_) => const CommunityBoardScreen())),
          ),
        ],
      ],
    );
  }
}

class _Step extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;
  const _Step({required this.icon, required this.title, required this.subtitle, required this.onTap});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        onTap: onTap,
        semanticLabel: trs(title),
        child: Row(
          children: [
            Icon(icon, color: JanColors.primary),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
                  Text(subtitle, style: TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
            Icon(Icons.chevron_right_rounded, color: JanColors.muted),
          ],
        ),
      ),
    );
  }
}

/// My roles and flats in the current society, and requests still waiting.
class _MyMemberships extends StatefulWidget {
  const _MyMemberships();

  @override
  State<_MyMemberships> createState() => _MyMembershipsState();
}

class _MyMembershipsState extends State<_MyMemberships> {
  late Future<List<SocietyMembership>> _future;

  @override
  void initState() {
    super.initState();
    _future = SocietyApi.instance.mine();
  }

  @override
  Widget build(BuildContext context) {
    final societyId = SocietySession.instance.societyId;
    return FutureBuilder<List<SocietyMembership>>(
      future: _future,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
        if (snapshot.hasError) {
          return JanErrorState(
            message: snapshot.error.toString(),
            onRetry: () => setState(() => _future = SocietyApi.instance.mine()),
          );
        }
        final mine = snapshot.data!.where((m) => m.societyId == societyId).toList();
        return ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            for (final m in mine)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: JanCard(
                  child: Row(
                    children: [
                      Icon(m.isApproved ? Icons.verified_outlined : Icons.hourglass_top_rounded,
                          color: m.isApproved ? JanColors.teal : JanColors.warning),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(SocietyRole.label(m.role), style: const TextStyle(fontWeight: FontWeight.w700)),
                            if (m.unitLabel != null) Text(m.unitLabel!, style: TextStyle(color: JanColors.muted)),
                          ],
                        ),
                      ),
                      Text(m.isApproved ? 'Approved' : (m.isPending ? 'Waiting for approval' : m.status),
                          style: TextStyle(color: JanColors.muted)),
                    ],
                  ),
                ),
              ),
          ],
        );
      },
    );
  }
}

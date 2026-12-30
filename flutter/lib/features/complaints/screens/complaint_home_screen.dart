import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/widgets/jan_liquid.dart';
import '../../../core/widgets/jan_shell.dart';
import '../../assistant/assistant_screen.dart';
import '../../auth/auth_navigation.dart';
import '../../civic_access/civic_access.dart';
import '../../dashboard/screens/citizen_dashboard_screen.dart';
import '../../dashboard/screens/community_heatmap_screen.dart';
import '../../notifications/screens/notifications_screen.dart';
import '../../settings/screens/personal_settings_screen.dart';
import '../../society/mode_picker_screen.dart';
import '../../society/mode_switch.dart';
import '../pending_submission_sync.dart';
import 'complaint_list_screen.dart';
import 'complaint_submission_screen.dart';
import '../../users/widgets/signed_in_identity.dart';
import '../../../core/l10n/tr_text.dart';

/// Citizen home shell. Gap-backlog strict recheck (Sep 2026): now four tabs -
/// Dashboard (Patch 08), Submit, My Complaints, and Community heatmap
/// (Patch 12, previously built but unreachable) - with labels from
/// AppStrings so the saved EN/HI language setting takes effect (Patch 47).
class ComplaintHomeScreen extends StatefulWidget {
  const ComplaintHomeScreen({super.key});

  @override
  State<ComplaintHomeScreen> createState() => _ComplaintHomeScreenState();
}

class _ComplaintHomeScreenState extends State<ComplaintHomeScreen> {
  static const _reportTab = 1;
  int _tab = 0;

  /// Opened with the passcode while it is closed for everyone else.
  bool _withPasscode = false;

  // Gap-backlog Patch 45: automatic upload of complaints queued while offline.
  @override
  void initState() {
    super.initState();
    PendingSubmissionSync.instance.messages.addListener(_onSyncMessage);
    PendingSubmissionSync.instance.start();
    CivicAccess.instance.forEveryone().then((everyone) {
      if (mounted) setState(() => _withPasscode = !everyone);
    });
  }

  @override
  void dispose() {
    PendingSubmissionSync.instance.messages.removeListener(_onSyncMessage);
    super.dispose();
  }

  void _onSyncMessage() {
    final message = PendingSubmissionSync.instance.messages.value;
    if (message == null || !mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(message)));
    PendingSubmissionSync.instance.messages.value = null;
  }

  Future<void> _lockCivic() async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      await CivicAccess.instance.lock();
      if (mounted) openAsOnlyPage(Navigator.of(context), const ModePickerScreen());
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _logout() => confirmSignOut(context);

  void _openNotifications() =>
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const NotificationsScreen()));

  void _openSettings() =>
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const PersonalSettingsScreen()));

  /// JanNet Sahayak v1: a small chat window in the bottom-right corner. The chat
  /// can send the citizen to the Submit tab (with a drafted description, see
  /// ComplaintPrefill) or to My Complaints.
  Future<void> _openAssistant() async {
    final exit = await AssistantScreen.open(context);
    if (!mounted || exit == null) return;
    setState(() => _tab = exit == AssistantExit.report ? _reportTab : 2);
  }

  // UI redesign: the shared adaptive JanShell (bottom navigation on phones,
  // navy side rail on web). Same four tabs, same localized labels.
  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<String>(
      valueListenable: AppStrings.currentLanguage,
      builder: (context, _, __) {
        return JanShell(
          roleLabel: 'Citizen',
          identity: const SignedInIdentity(fallbackRole: 'Citizen'),
          currentIndex: _tab,
          onDestinationSelected: (i) => setState(() => _tab = i),
          onLogout: _logout,
          modeSwitch: const HomeModeSwitch(current: HomeMode.civic),
          // Not over the report form, where it covered the description box.
          floatingActionButton: _tab == _reportTab
              ? null
              : JanLiquidButton(
                  icon: Icons.support_agent_rounded,
                  label: 'Ask Sahayak',
                  tooltip: 'Ask MyNivjan Sahayak',
                  onPressed: _openAssistant,
                ),
          actions: [
            if (_withPasscode) JanShellAction(icon: Icons.lock_outline_rounded, tooltip: trs('Close Civic again'), onPressed: _lockCivic),
            JanShellAction(icon: Icons.notifications_outlined, tooltip: trs('Notifications'), onPressed: _openNotifications),
            JanShellAction(icon: Icons.settings_outlined, tooltip: trs(AppStrings.of('nav_settings')), onPressed: _openSettings),
          ],
          destinations: [
            JanDestination(
              label: AppStrings.of('nav_dashboard'),
              icon: Icons.space_dashboard_outlined,
              selectedIcon: Icons.space_dashboard_rounded,
              builder: (_) => CitizenDashboardScreen(onReportIssue: () => setState(() => _tab = _reportTab)),
            ),
            JanDestination(
              label: AppStrings.of('nav_submit'),
              icon: Icons.add_a_photo_outlined,
              selectedIcon: Icons.add_a_photo_rounded,
              heading: AppStrings.of('title_report_issue'),
              subheading: AppStrings.of('subtitle_report_issue'),
              builder: (_) => const ComplaintSubmissionScreen(),
            ),
            JanDestination(
              label: AppStrings.of('nav_my_complaints'),
              icon: Icons.list_alt_outlined,
              selectedIcon: Icons.list_alt_rounded,
              heading: AppStrings.of('nav_my_complaints'),
              builder: (_) => ComplaintListScreen(onSubmitComplaint: () => setState(() => _tab = _reportTab)),
            ),
            JanDestination(
              label: AppStrings.of('nav_community'),
              icon: Icons.people_outline_rounded,
              selectedIcon: Icons.people_rounded,
              heading: AppStrings.of('nav_community'),
              subheading: AppStrings.of('subtitle_community'),
              builder: (_) => CommunityHeatmapScreen(embedded: true, onSubmitComplaint: () => setState(() => _tab = _reportTab)),
            ),
          ],
        );
      },
    );
  }
}

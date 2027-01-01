import 'package:flutter/material.dart';

import '../core/app_preferences.dart';
import '../core/auth/session.dart';
import '../core/push/push_messages.dart';
import 'admin/screens/admin_home_screen.dart';
import 'civic_access/civic_access.dart';
import 'complaints/screens/complaint_home_screen.dart';
import 'complaints/screens/department_head_home_screen.dart';
import 'complaints/screens/officer_home_screen.dart';
import 'complaints/screens/verification_home_screen.dart';
import 'settings/settings_api.dart';
import 'society/invitation_screen.dart';
import 'society/mode_picker_screen.dart';
import 'society/mode_switch.dart';
import 'society/society_api.dart';
import 'society/society_home_screen.dart';

/// Phase 12 addition: both the app's startup gate (main.dart, an already-
/// logged-in session) and the post-login navigation (login_screen.dart, a
/// fresh session) need the exact same "which home screen for this role"
/// decision - factored out once here rather than duplicated in both
/// places. See Session's Javadoc-equivalent comment: this is convenience
/// routing only, never a security boundary.
///
/// Phase 13 fix: the `session.dart` import above was
/// `'../auth/session.dart'` (resolving to the non-existent
/// `lib/features/auth/session.dart` / `lib/auth/session.dart` depending
/// on how it's read - the real file is `lib/core/auth/session.dart`), a
/// pre-existing broken import from Phase 12 that would have failed to
/// resolve at build time. Corrected here rather than left in place, since
/// this file needed touching for Phase 13's own routing change anyway
/// (see PROJECT_INTEGRATION.md Section 6 for the decision record).
///
/// Phase 13 addition: DEPARTMENT_HEAD now gets its own home shell
/// (DepartmentHeadHomeScreen: Queue + Performance tabs) instead of
/// sharing OfficerHomeScreen's single-tab shell with GOVERNMENT_OFFICER -
/// see DepartmentHeadHomeScreen's Javadoc-equivalent comment for why they
/// weren't merged into one role-branching screen instead.
/// Phase 14 (Admin & Settings Module) addition: ADMIN/SUPER_ADMIN now get
/// their own home shell (AdminHomeScreen: Users/Settings/Routing
/// Rules/Audit Log tabs) instead of falling through to
/// ComplaintHomeScreen (the citizen-only default) - same reasoning as
/// Phase 13's DEPARTMENT_HEAD branch above: a distinct role gets a
/// distinct shell rather than a shared screen branching internally.
Future<Widget> resolveHomeScreen() async {
  _loadPreferences();
  PushMessages.start(); // not awaited: the home does not wait for it
  // Signed in for a staff invitation: back to it first.
  try {
    final invitation = await SocietySession.instance.pendingInvitation;
    if (invitation != null) return InvitationScreen(code: invitation);
  } catch (_) {
    // Storage cannot be read: the link still works.
  }
  final role = await Session.instance.role;
  if (role == 'ADMIN' || role == 'SUPER_ADMIN') return const AdminHomeScreen();
  if (role == 'DEPARTMENT_HEAD') return const DepartmentHeadHomeScreen();
  // Gap-backlog strict recheck: VERIFICATION_TEAM used to fall through to the
  // CITIZEN shell below.
  if (role == 'VERIFICATION_TEAM') return const VerificationHomeScreen();
  // MAINTENANCE_TEAM was removed in V31 (its accounts became officers); kept
  // here only for a session saved before that update, until its next sign-in.
  if (role == 'GOVERNMENT_OFFICER' || role == 'MAINTENANCE_TEAM') return const OfficerHomeScreen();
  return _citizenHome();
}

/// JanNet Society: a citizen account opens the mode chosen last time on this
/// device (Public, or the same society). With no choice yet, a person who
/// belongs to a society sees the Public/Society picker; everyone else goes
/// straight to Public. Any failure falls back to Public.
/// While Public is closed for this person (CivicAccess) the picker takes its
/// place; its Civic choice shows "Coming soon".
Future<Widget> _citizenHome() async {
  final session = SocietySession.instance;
  // Opened with the passcode only: the app still starts on the other side.
  final open = await CivicAccess.instance.isOpen() && await CivicAccess.instance.forEveryone();
  if (!open) await CivicAccess.instance.leave();
  try {
    final mode = await session.lastMode;
    if (open && mode == SocietySession.modePublic) return const ComplaintHomeScreen();
    if (mode == SocietySession.modeSociety) {
      try {
        if (await enterMySociety()) return const SocietyHomeScreen();
      } catch (_) {
        // Offline or society features off: let the person choose.
      }
      return const ModePickerScreen();
    }
    if (!open) return const ModePickerScreen();
    final mine = await SocietyApi.instance.mine();
    if (mine.isNotEmpty) return const ModePickerScreen();
  } catch (_) {
    // Society features off (503) or offline: Public still works.
  }
  return open ? const ComplaintHomeScreen() : const ModePickerScreen();
}

/// Gap-backlog Patches 46/47: apply the signed-in user's saved high-contrast
/// and language settings. Best effort - a failure leaves the defaults.
Future<void> _loadPreferences() async {
  try {
    AppPreferences.apply(await SettingsApi.instance.getSettings());
  } catch (_) {}
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_client.dart';
import '../../../core/api/api_time.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import '../society_api.dart';

/// One row of the society audit log (Section 7).
class AuditEntry {
  final int auditId;
  final String actorName;
  final String actorRole;
  final String action;
  final String targetType;
  final String? detail;
  final DateTime? createdAt;

  const AuditEntry({required this.auditId, required this.actorName, required this.actorRole, required this.action,
      required this.targetType, this.detail, this.createdAt});

  factory AuditEntry.fromJson(Map<String, dynamic> json) => AuditEntry(
        auditId: (json['auditId'] as num).toInt(),
        actorName: json['actorName'] as String? ?? '',
        actorRole: json['actorRole'] as String? ?? '',
        action: json['action'] as String? ?? '',
        targetType: json['targetType'] as String? ?? '',
        detail: json['detail'] as String?,
        createdAt: parseApiTimestamp(json['createdAt']),
      );

  /// English label of an action code; the Text widget translates it.
  static String actionLabel(String action) => switch (action) {
        'STRUCTURE_BLOCK_CHANGED' => 'Block changed',
        'STRUCTURE_BLOCK_DELETED' => 'Block deleted',
        'UNIT_CHANGED' => 'Unit changed',
        'UNIT_DELETED' => 'Unit deleted',
        'CATEGORY_ADDED' => 'Staff category added',
        'CATEGORY_CHANGED' => 'Staff category changed',
        'CATEGORY_REMOVED' => 'Staff category removed',
        'BLOCK_ADDED' => 'Blocked at the gate',
        'BLOCK_LIFTED' => 'Block lifted',
        'GEOFENCE_CHANGED' => 'Society boundary changed',
        'STAFF_IN' => 'Staff marked in',
        'STAFF_OUT' => 'Staff marked out',
        'DAILY_HELP_IN' => 'Daily help marked in',
        'DAILY_HELP_OUT' => 'Daily help marked out',
        'DAILY_HELP_REMOVED' => 'Daily help removed from a flat',
        'NOTICE_POSTED' => 'Notice posted',
        'EVENT_POSTED' => 'Event posted',
        'BOARD_SETTINGS' => 'Board settings changed',
        'BILL_SETTINGS' => 'Bill settings changed',
        'BILL_UNIT_AMOUNT' => 'Amount of a unit changed',
        'BILLS_SENT' => 'Bills sent',
        'BILL_CANCELLED' => 'Bill cancelled',
        'PENALTY_REMOVED' => 'Penalty removed',
        'PAYMENT_ENTERED' => 'Payment entered',
        'PAYMENT_CONFIRMED' => 'Payment confirmed',
        'PAYMENT_REFUSED' => 'Payment not confirmed',
        'EXPENSE_LIMIT' => 'Limit for big expenses changed',
        'EXPENSE_ASKED' => 'Second yes asked',
        'EXPENSE_YES' => 'Big expense approved',
        'EXPENSE_NO' => 'Big expense refused',
        'EXPENSE_BACK' => 'Big expense taken back',
        'NOTICE_PLANNED' => 'Notice planned',
        'MACHINE_ADDED' => 'Machine added',
        'MACHINE_CHANGED' => 'Machine changed',
        'MACHINE_REMOVED' => 'Machine removed',
        'MACHINE_SERVICED' => 'Service done',
        'MACHINE_STOPPED' => 'Machine stopped',
        'MACHINE_RUNS' => 'Machine works again',
        'DOCUMENT_ADDED' => 'Document added',
        'DOCUMENT_REMOVED' => 'Document removed',
        'MEETING_ADDED' => 'Meeting added',
        'MEETING_CHANGED' => 'Meeting changed',
        'MEETING_CANCELLED' => 'Meeting cancelled',
        'VOTING_OPENED' => 'Voting opened',
        'MINUTES_SAVED' => 'Minutes saved',
        'REPORT_DOWNLOADED' => 'Table downloaded',
        'EXTRA_CHARGE' => 'Extra charge sent',
        'PART_PAYMENT' => 'Part payment entered',
        'INCOME_ADDED' => 'Income added',
        'INCOME_REMOVED' => 'Income removed',
        'BUDGET_SAVED' => 'Budget saved',
        'BOOKING_PAID' => 'Booking paid',
        'BOOKING_NOT_PAID' => 'Booking marked as not paid',
        'BOOKING_SETTLED' => 'Booking money given back',
        'STAFF_PAY_SET' => 'Pay of a staff member changed',
        'SALARIES_PAID' => 'Salaries paid',
        'EXPENSE_ADDED' => 'Expense added',
        'EXPENSE_REMOVED' => 'Expense removed',
        'MEMBER_APPROVED' => 'Member approved',
        'MEMBER_REJECTED' => 'Request rejected',
        'MEMBER_REMOVED' => 'Member removed',
        'MEMBER_LEFT' => 'Member left',
        'STAFF_ADDED' => 'Staff added',
        'ADMIN_REMOVAL_ASKED' => 'Asked to remove a Society Admin',
        'ADMIN_REMOVAL_REFUSED' => 'Society Admin stays',
        'AMENITY_ADDED' => 'Facility added',
        'AMENITY_CHANGED' => 'Facility changed',
        'AMENITY_REMOVED' => 'Facility removed',
        'AMENITY_CLOSED' => 'Facility closed for some days',
        'AMENITY_OPENED' => 'Facility opened again',
        'BOOKING_APPROVED' => 'Booking approved',
        'BOOKING_REFUSED' => 'Booking refused',
        'MOVE_APPROVED' => 'Moving approved',
        'MOVE_REFUSED' => 'Moving refused',
        'CONTACT_ADDED' => 'Contact added',
        'CONTACT_REMOVED' => 'Contact removed',
        'GUARD_REPORT_DONE' => 'Report from the gate done',
        'ROUND_POINT_ADDED' => 'Place for rounds added',
        'ROUND_POINT_REMOVED' => 'Place for rounds removed',
        'POST_APPROVED' => 'Post approved',
        'POST_HIDDEN' => 'Post hidden',
        'POST_DELETED' => 'Post deleted',
        'POST_PINNED' => 'Post pinned',
        'POST_UNPINNED' => 'Post unpinned',
        'COMMENT_APPROVED' => 'Comment approved',
        'COMMENT_HIDDEN' => 'Comment hidden',
        'COMMENT_DELETED' => 'Comment deleted',
        // A newer server action this app does not know yet: "AMENITY_ADDED" reads "Amenity added".
        _ => action.isEmpty ? '' : action[0] + action.substring(1).toLowerCase().replaceAll('_', ' '),
      };
}

Future<List<AuditEntry>> fetchAudit({int? before}) async {
  final json = await SocietyApi.instance.inSociety((t) => ApiClient.instance
      .get('/society/audit', query: {if (before != null) 'before': '$before'}, bearer: t)) as List<dynamic>;
  return json.map((e) => AuditEntry.fromJson(e as Map<String, dynamic>)).toList();
}

/// Society Admin: who did what, newest first, 50 at a time.
class SocietyAuditScreen extends StatefulWidget {
  const SocietyAuditScreen({super.key});

  @override
  State<SocietyAuditScreen> createState() => _SocietyAuditScreenState();
}

class _SocietyAuditScreenState extends State<SocietyAuditScreen> {
  final List<AuditEntry> _rows = [];
  bool _loading = true;
  bool _more = true;
  Object? _error;

  @override
  void initState() {
    super.initState();
    _next();
  }

  Future<void> _next() async {
    setState(() => _loading = true);
    try {
      final page = await fetchAudit(before: _rows.isEmpty ? null : _rows.last.auditId);
      if (!mounted) return;
      setState(() {
        _rows.addAll(page);
        _more = page.length == 50;
        _error = null;
      });
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    Widget body;
    if (_rows.isEmpty && _error != null) {
      body = JanErrorState(message: _error.toString(), onRetry: _next);
    } else if (_rows.isEmpty && _loading) {
      body = const JanLoadingView();
    } else if (_rows.isEmpty) {
      body = const JanEmptyState(
        icon: Icons.history_rounded,
        title: 'Nothing recorded yet',
        message: 'Changes to units, the block list and the board, and gate actions on staff and daily help appear here.',
      );
    } else {
      body = ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          for (final r in _rows)
            Padding(
              padding: const EdgeInsets.only(bottom: JanSpace.xs),
              child: JanCard(
                padding: const EdgeInsets.all(12),
                borderRadius: JanRadius.mdAll,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(AuditEntry.actionLabel(r.action),
                        style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                    if (r.detail != null) Text(r.detail!),
                    Text(
                      [
                        '${r.actorName} (${trs(SocietyRole.label(r.actorRole))})',
                        if (r.createdAt != null) '${r.createdAt!.day}/${r.createdAt!.month}, ${clockTime(r.createdAt)}',
                      ].join('  |  '),
                      style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                    ),
                  ],
                ),
              ),
            ),
          if (_more)
            Center(
              child: TextButton(onPressed: _loading ? null : _next, child: const Text('Show older')),
            ),
        ],
      );
    }
    return JanPage(title: 'Audit log', body: body, maxWidth: 760);
  }
}

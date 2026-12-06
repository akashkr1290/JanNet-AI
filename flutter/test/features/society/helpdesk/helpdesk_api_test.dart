import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_api.dart';

void main() {
  test('ComplaintSummary parses the list item and reads times as UTC', () {
    final s = ComplaintSummary.fromJson({
      'complaintId': 'c-1',
      'number': 'HD-0042',
      'status': 'ASSIGNED',
      'categoryCode': 'PLUMBING',
      'categoryName': 'Plumbing',
      'unitLabel': 'A-101',
      'locationType': 'COMMON',
      'title': 'Kitchen tap leaking',
      'workerName': 'Ramesh',
      'escalated': true,
      'createdAt': '2026-12-05T10:00:00',
      'dueAt': null,
    });
    expect(s.number, 'HD-0042');
    expect(s.commonArea, isTrue);
    expect(s.escalated, isTrue);
    expect(s.createdAt!.toUtc(), DateTime.utc(2026, 12, 5, 10));
    expect(s.dueAt, isNull);
  });

  test('ComplaintDetail parses photos, history and actions', () {
    final d = ComplaintDetail.fromJson({
      'complaintId': 'c-1',
      'number': 'HD-0042',
      'status': 'RESOLVED',
      'categoryCode': 'PLUMBING',
      'categoryName': 'Plumbing',
      'categorySource': 'AI',
      'aiConfidence': 0.91,
      'unitLabel': 'A-101',
      'locationType': 'FLAT',
      'description': 'Kitchen tap leaking',
      'reopenCount': 1,
      'photos': [
        {'kind': 'BEFORE', 'url': 'https://x/a.jpg'},
        {'kind': 'AFTER', 'url': 'https://x/b.jpg'},
      ],
      'history': [
        {'type': 'FILED', 'toStatus': 'OPEN', 'actorRole': 'RESIDENT', 'at': '2026-12-05T10:00:00'},
        {'type': 'RESOLVED', 'fromStatus': 'IN_PROGRESS', 'toStatus': 'RESOLVED', 'actorRole': 'WORKER', 'note': 'Washer changed'},
      ],
      'actions': {'canClose': true, 'canReopen': true},
    });
    expect(d.categoryByAi, isTrue);
    expect(d.aiConfidence, 0.91);
    expect(d.beforePhotos.single.url, 'https://x/a.jpg');
    expect(d.afterPhotos.single.isAfter, isTrue);
    expect(d.history.last.label, 'Marked as fixed');
    expect(d.actions.canClose && d.actions.canReopen, isTrue);
    expect(d.actions.canAssign, isFalse);
    expect(d.actions.any, isTrue);
  });

  test('missing actions mean no buttons', () {
    final d = ComplaintDetail.fromJson({'complaintId': 'c', 'number': 'HD-0001', 'status': 'OPEN'});
    expect(d.actions.any, isFalse);
    expect(d.photos, isEmpty);
  });

  test('WorkerOption and category parse', () {
    final w = WorkerOption.fromJson({
      'membershipId': 'w-1',
      'name': 'Ramesh',
      'trades': ['PLUMBING'],
      'openJobs': 0,
      'matchesCategory': true,
      'suggested': true,
    });
    expect(w.suggested, isTrue);
    expect(w.trades, ['PLUMBING']);
    final c = HelpdeskCategory.fromJson({'code': 'LIFT', 'name': 'Lift', 'slaHours': 8});
    expect(c.slaHours, 8);
  });

  test('every status has a label', () {
    for (final s in ['NEEDS_CATEGORY', 'OPEN', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED', 'CANCELLED']) {
      expect(HelpdeskStatus.label(s), isNot(s));
    }
  });
}

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_api.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_widgets.dart';

void main() {
  final now = DateTime(2026, 12, 5, 12);

  test('timeAgo uses short English forms', () {
    expect(timeAgo(null), '');
    expect(timeAgo(now.subtract(const Duration(seconds: 20)), now: now), 'Just now');
    expect(timeAgo(now.subtract(const Duration(minutes: 12)), now: now), '12 min ago');
    expect(timeAgo(now.subtract(const Duration(hours: 3)), now: now), '3 h ago');
    expect(timeAgo(now.subtract(const Duration(hours: 30)), now: now), 'Yesterday');
    expect(timeAgo(now.subtract(const Duration(days: 4)), now: now), '4 days ago');
  });

  test('every category has its own icon and unknown shows a question mark', () {
    final icons = {
      for (final c in ['PLUMBING', 'ELECTRICAL', 'LIFT', 'CLEANING', 'SECURITY', 'PARKING', 'WATER', 'OTHER'])
        CategoryTile.styleFor(c).$1,
    };
    expect(icons.length, 8);
    expect(CategoryTile.styleFor(null).$1, Icons.help_outline_rounded);
  });

  testWidgets('complaint card shows number, flat, status and the time-limit label', (tester) async {
    var tapped = false;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: ComplaintCard(
          complaint: const ComplaintSummary(
            complaintId: 'c-1',
            number: 'HD-0039',
            status: 'IN_PROGRESS',
            categoryCode: 'LIFT',
            unitLabel: 'Tower A',
            locationType: 'COMMON',
            title: 'Tower A lift stops at 7th floor',
            escalated: true,
          ),
          onTap: () => tapped = true,
        ),
      ),
    ));
    expect(find.text('Tower A lift stops at 7th floor'), findsOneWidget);
    expect(find.textContaining('HD-0039'), findsOneWidget);
    expect(find.text('In progress'), findsOneWidget);
    expect(find.text('Past time limit'), findsOneWidget);
    await tester.tap(find.text('Tower A lift stops at 7th floor'));
    expect(tapped, isTrue);
  });
}

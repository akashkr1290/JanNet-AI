import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/community/community_api.dart';
import 'package:jannet_ai/features/society/community/community_widgets.dart';

CommunityPost _poll({int? mine, bool open = true}) => CommunityPost.fromJson({
      'postId': 'p-1',
      'kind': 'POLL',
      'title': 'New Year event: which day?',
      'body': '',
      'authorName': 'Asha',
      'authorUnitLabel': 'B-204',
      'status': 'VISIBLE',
      'createdAt': '2026-12-06T04:00:00',
      'pollClosesAt': '2026-12-09T15:30:00',
      'pollOpen': open,
      'options': [
        {'optionId': 11, 'label': '31 Dec evening', 'votes': 41, 'percent': 62},
        {'optionId': 12, 'label': '1 Jan lunch', 'votes': 25, 'percent': 38},
      ],
      'totalVotes': 66,
      'myOptionId': mine,
      'commentCount': 4,
    });

void main() {
  test('a poll parses its options, my vote and the byline', () {
    final p = _poll(mine: 11);
    expect(p.options, hasLength(2));
    expect(p.myOptionId, 11);
    expect(p.byline, 'Asha, B-204');
    expect(p.held, isFalse);
    expect(p.pollClosesAt!.toUtc(), DateTime.utc(2026, 12, 9, 15, 30));
  });

  test('a held post and the review list', () {
    final r = ReviewList.fromJson({
      'posts': [
        {'postId': 'p-2', 'kind': 'POST', 'body': 'x', 'authorName': 'Rahul', 'status': 'HELD', 'moderationNote': 'Held: abusive words'}
      ],
      'comments': [
        {'commentId': 'c-1', 'authorName': 'Rahul', 'body': 'bc', 'status': 'HELD'}
      ],
    });
    expect(r.count, 2);
    expect(r.posts.single.held, isTrue);
    expect(r.comments.single.held, isTrue);
  });

  test('times are sent as UTC wall-clock time', () {
    expect(utcWallClock(DateTime.utc(2026, 12, 9, 15, 30, 5)), '2026-12-09T15:30:05');
  });

  test('ago labels', () {
    final now = DateTime(2026, 12, 6, 12);
    expect(agoLabel(null), '');
    expect(agoLabel(now.subtract(const Duration(seconds: 20)), now: now), 'Just now');
    expect(agoLabel(now.subtract(const Duration(minutes: 5)), now: now), '5 min ago');
    expect(agoLabel(now.subtract(const Duration(hours: 2)), now: now), '2 h ago');
    expect(agoLabel(now.subtract(const Duration(days: 1, hours: 2)), now: now), 'Yesterday');
    expect(agoLabel(DateTime(2026, 12, 1, 9), now: now), '1/12');
  });

  testWidgets('a poll card shows the options and votes by tapping an option', (tester) async {
    int? voted;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: SingleChildScrollView(child: PostCard(post: _poll(), onVote: (o) => voted = o))),
    ));
    expect(find.text('New Year event: which day?'), findsOneWidget);
    expect(find.text('31 Dec evening'), findsOneWidget);
    expect(find.text('66 votes'), findsOneWidget);
    await tester.tap(find.text('1 Jan lunch'));
    expect(voted, 12);
  });

  testWidgets('a closed poll does not take votes', (tester) async {
    int? voted;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: SingleChildScrollView(child: PostCard(post: _poll(open: false), onVote: (o) => voted = o))),
    ));
    await tester.tap(find.text('1 Jan lunch'));
    expect(voted, isNull);
    expect(find.textContaining('Closed'), findsOneWidget);
  });
}

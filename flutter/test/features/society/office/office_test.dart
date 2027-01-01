import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/admin/admin_api.dart';
import 'package:jannet_ai/features/society/billing/billing_api.dart';
import 'package:jannet_ai/features/society/community/community_api.dart';
import 'package:jannet_ai/features/society/community/community_widgets.dart';
import 'package:jannet_ai/features/society/community/new_notice_screen.dart';
import 'package:jannet_ai/features/society/office/approvals_screen.dart';
import 'package:jannet_ai/features/society/office/documents_screen.dart';
import 'package:jannet_ai/features/society/office/machines_screen.dart';
import 'package:jannet_ai/features/society/office/meetings_screen.dart';
import 'package:jannet_ai/features/society/office/office_api.dart';
import 'package:jannet_ai/features/society/office/office_home.dart';
import 'package:jannet_ai/features/society/office/reports_screen.dart';
import 'package:jannet_ai/features/society/office/team_screen.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget screen) async {
    tester.view.physicalSize = const Size(430, 2600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pumpAndSettle();
  }

  /// For a page that closes itself when it is done.
  Future<void> openFrom(WidgetTester tester, Widget screen) async {
    await show(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen)),
          child: const Text('Open'),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
  }

  testWidgets('a notice goes only to the chosen flats', (tester) async {
    final sent = <NoticeDraft>[];
    await openFrom(
      tester,
      NewNoticeScreen(
        loadFlats: () async => const [
          FlatInfo(unitId: 'u1', label: 'A-101', blockName: 'Tower A'),
          FlatInfo(unitId: 'u2', label: 'B-101', blockName: 'Tower B'),
        ],
        send: (d) async => sent.add(d),
      ),
    );
    await tester.tap(find.text('Some flats'));
    await tester.pump();
    await tester.enterText(find.byType(TextField).at(0), 'No water');
    await tester.enterText(find.byType(TextField).at(1), 'On Sunday from 10 to 1');
    await tester.tap(find.text('Send notice'));
    await tester.pump();
    expect(find.text('Choose at least one flat'), findsOneWidget);
    await tester.tap(find.text('Add all of Tower B'));
    await tester.pump();
    await tester.tap(find.text('Urgent'));
    await tester.pump();
    await tester.tap(find.text('Send notice'));
    await tester.pumpAndSettle();
    expect(find.text('Open'), findsOneWidget);
    expect(sent.single.unitIds, ['u2']);
    expect(sent.single.urgent, isTrue);
  });

  testWidgets('only the Society Admin sees how many opened a notice', (tester) async {
    CommunityPost post(NoticeInfo n) => CommunityPost(
        postId: 'p', kind: PostKind.notice, title: 'Water', body: 'Text', authorName: 'Admin', status: 'VISIBLE', notice: n);
    await show(
        tester,
        Scaffold(
            body: PostCard(
                post: post(const NoticeInfo(urgent: true, audience: 'UNITS', audienceLabel: 'A-101', people: 5, seen: 2)))));
    expect(find.text('Urgent'), findsOneWidget);
    expect(find.text('A-101  |  Opened by 2 of 5 people'), findsOneWidget);
    await show(tester, Scaffold(body: PostCard(post: post(const NoticeInfo(fileName: 'PDF')))));
    expect(find.textContaining('Opened by'), findsNothing);
    expect(find.text('Open the PDF'), findsOneWidget);
  });

  testWidgets('the committee reads the machines, the Society Admin changes them', (tester) async {
    Machines machines(bool canChange) => Machines(canChange: canChange, all: [
          Machine(
              machineId: 'm', name: 'Lift', kind: 'LIFT', blockName: 'Tower B', nextOn: DateTime(2026, 12, 27),
              phone: '9876543210', state: Machine.late),
        ]);
    await show(tester, MachinesScreen(loadAll: () async => machines(false)));
    expect(find.text('Late'), findsOneWidget);
    await tester.tap(find.text('Lift, Tower B'));
    await tester.pump();
    expect(find.text('Call'), findsOneWidget);
    expect(find.text('Service done'), findsNothing);
    expect(find.text('Add a machine'), findsNothing);
    await tester.pumpWidget(const SizedBox());
    await show(tester, MachinesScreen(loadAll: () async => machines(true)));
    await tester.tap(find.text('Lift, Tower B'));
    await tester.pump();
    expect(find.text('Service done'), findsOneWidget);
    expect(find.text('Not working'), findsOneWidget);
    expect(find.text('Add a machine'), findsOneWidget);
  });

  testWidgets('a machine is saved with its name', (tester) async {
    final saved = <Machine>[];
    await openFrom(tester, MachineFormScreen(loadBlocks: () async => const [], save: (m) async => saved.add(m)));
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('Write a name'), findsOneWidget);
    await tester.enterText(find.byType(TextField).first, 'Lift left');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    expect(saved.single.name, 'Lift left');
    expect(saved.single.toJson()['kind'], 'LIFT');
  });

  testWidgets('residents see documents without the tools of the admin', (tester) async {
    Future<List<SocietyDocument>> documents() async => const [
          SocietyDocument(documentId: 'd', title: 'House rules', readBy: 81),
          SocietyDocument(documentId: 'e', title: 'Offers', forCommittee: true),
        ];
    await show(tester, DocumentsScreen(loadAll: documents, admin: false));
    expect(find.text('House rules'), findsOneWidget);
    expect(find.text('Only for the admin team'), findsNothing);
    expect(find.byTooltip('Remove'), findsNothing);
    await tester.pumpWidget(const SizedBox());
    await show(tester, DocumentsScreen(loadAll: documents, admin: true));
    expect(find.textContaining('Opened by 81 people'), findsOneWidget);
    await tester.tap(find.text('Only for the admin team'));
    await tester.pump();
    expect(find.text('Offers'), findsOneWidget);
    expect(find.text('House rules'), findsNothing);
  });

  testWidgets('only the owner votes, and the numbers come after the voting', (tester) async {
    Meeting meeting(String voting, {bool owner = true}) => Meeting(
          meetingId: 'm',
          title: 'Yearly meeting',
          meetsAt: DateTime.now().add(const Duration(days: 3)),
          place: 'Hall',
          voting: voting,
          votingUntil: DateTime(2027, 1, 18, 11),
          flats: 120,
          items: [
            MeetingItem(
                itemId: 1, text: 'Painting', votes: 46, mine: const {'u': 'YES'},
                yes: voting == 'OVER' ? 30 : null, no: voting == 'OVER' ? 12 : null, abstain: voting == 'OVER' ? 4 : null),
          ],
          mine: [MeetingFlat(unitId: 'u', unitLabel: 'A-101', mayVote: owner)],
        );
    await show(tester, MeetingsScreen(loadAll: () async => [meeting('OPEN')], admin: false));
    expect(find.text('46 of 120 flats voted'), findsOneWidget);
    expect(find.text('No opinion'), findsOneWidget);
    expect(find.textContaining('Yes 30'), findsNothing);
    expect(find.text('New meeting'), findsNothing);
    await tester.pumpWidget(const SizedBox());
    await show(tester, MeetingsScreen(loadAll: () async => [meeting('OPEN', owner: false)], admin: false));
    expect(find.text('No opinion'), findsNothing);
    expect(find.text('We are coming'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    await show(tester, MeetingsScreen(loadAll: () async => [meeting('OVER')], admin: false));
    expect(find.text('Yes 30, no 12, no opinion 4'), findsOneWidget);
    expect(find.text('No opinion'), findsNothing);
  });

  testWidgets('the committee gets the report without tables of flats', (tester) async {
    MonthReport report(String p, bool money) => MonthReport(
        period: p, moneyIn: 1000, moneyOut: 400, left: 600, averageHours: 34, repairKinds: const [('Lift', 4)],
        rounds: 31, roundsComplete: 26, money: money);
    await show(tester, ReportsScreen(loadMonth: (p) async => report(p, false)));
    expect(find.text('34 hours'), findsOneWidget);
    expect(find.text('26 / 31'), findsOneWidget);
    expect(find.text('Most often: Lift 4'), findsOneWidget);
    expect(find.text('Month report'), findsOneWidget);
    expect(find.text('Payments'), findsNothing);
    await tester.pumpWidget(const SizedBox());
    await show(tester, ReportsScreen(loadMonth: (p) async => report(p, true)));
    expect(find.text('Payments'), findsOneWidget);
    expect(find.text('Staff attendance'), findsNothing);
  });

  testWidgets('the person who asked can only take a big expense back', (tester) async {
    await show(
      tester,
      ApprovalsScreen(
        loadAll: () async => const Approvals(limit: 10000, requests: [
          Approval(requestId: 'a', title: 'Pump', amount: 45000, askedBy: 'Asha', canDecide: true),
          Approval(requestId: 'b', title: 'Sofa', amount: 20000, askedBy: 'Me', mine: true),
        ]),
      ),
    );
    expect(find.text('Expenses above ₹10,000 need a second person.'), findsOneWidget);
    expect(find.text('Yes, enter it'), findsOneWidget);
    expect(find.text('Take back'), findsOneWidget);
    expect(find.text('Switch off'), findsNothing);
  });

  testWidgets('the admin team says what each role may do', (tester) async {
    await show(tester, TeamScreen(loadAll: () async => const []));
    expect(find.text('TREASURER'), findsOneWidget);
    expect(find.text('COMMITTEE MEMBER'), findsOneWidget);
    expect(find.text('Nobody yet.'), findsNWidgets(3));
  });

  testWidgets('the committee does not get the bills of the flats', (tester) async {
    await show(tester, const Scaffold(body: OfficeHome(treasurer: false)));
    expect(find.text('Reports'), findsOneWidget);
    expect(find.text('Unpaid bills'), findsNothing);
    await show(tester, const Scaffold(body: OfficeHome(treasurer: true)));
    expect(find.text('Unpaid bills'), findsOneWidget);
  });
}

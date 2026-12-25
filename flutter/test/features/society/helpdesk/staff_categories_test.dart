import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_api.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_widgets.dart';
import 'package:jannet_ai/features/society/helpdesk/staff_categories_screen.dart';
import 'package:jannet_ai/features/society/workforce/workers_live_screen.dart';
import 'package:jannet_ai/features/society/workforce/workforce_api.dart';

void main() {
  const plumbing = HelpdeskCategory(code: 'PLUMBING', name: 'Plumbing', slaHours: 24);
  const pests = HelpdeskCategory(code: 'C_1', name: 'Pest control', slaHours: 48);
  const other = HelpdeskCategory(code: 'OTHER', name: 'Other', slaHours: 72);

  Future<void> show(WidgetTester tester, Widget child, {Size size = const Size(390, 844), double text = 1}) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
      home: MediaQuery(
        data: MediaQueryData(size: size, textScaler: TextScaler.linear(text)),
        child: Scaffold(body: Align(alignment: Alignment.topCenter, child: child)),
      ),
    ));
  }

  /// Opens the dialog the way the screen does, over a page.
  Future<void> openDialog(WidgetTester tester, Widget dialog) async {
    await show(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () => showDialog<String>(context: context, builder: (_) => dialog),
          child: const Text('Open'),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
  }

  test('a worker has the names of the categories, also of new ones', () {
    final w = WorkerOption.fromJson({
      'membershipId': 'm', 'name': 'Imran', 'trades': ['PLUMBING', 'C_1'],
      'tradeNames': ['Plumbing', 'Pest control'], 'openJobs': 1,
    });
    expect(w.tradeNames, ['Plumbing', 'Pest control']);
    const live = [
      WorkerLive(membershipId: 'a', name: 'A', role: 'WORKER', trades: ['C_1'], tradeNames: ['Pest control']),
      WorkerLive(membershipId: 'b', name: 'B', role: 'WORKER', trades: ['LIFT', 'C_1'], tradeNames: ['Lift', 'Pest control']),
    ];
    expect(tradesOf(live), {'C_1': 'Pest control', 'LIFT': 'Lift'});
  });

  test('a category added by the society has an icon of its own', () {
    expect(CategoryTile.styleFor('C_1').$1, isNot(CategoryTile.styleFor(null).$1));
  });

  testWidgets('a tick tells which worker and which work, also with large text on a phone', (tester) async {
    final ticks = <(String, String, bool)>[];
    Widget table(Set<String> saving) => SkillTable(
          categories: const [plumbing, pests, other],
          workers: const [
            WorkerOption(membershipId: 'm1', name: 'Imran Khan', trades: ['PLUMBING'], openJobs: 1),
            WorkerOption(membershipId: 'm2', name: 'Deepak', openJobs: 2),
          ],
          saving: saving,
          onTick: (w, code, on) => ticks.add((w.membershipId, code, on)),
        );
    await show(tester, table(const {}), text: 1.6);
    expect(tester.takeException(), isNull); // nothing overflows
    expect(find.text('1 open job'), findsOneWidget);
    expect(find.byType(Checkbox), findsNWidgets(6));
    await tester.tap(find.byType(Checkbox).at(0)); // Imran, Plumbing
    await tester.tap(find.byType(Checkbox).at(3)); // Deepak, Plumbing
    expect(ticks, [('m1', 'PLUMBING', false), ('m2', 'PLUMBING', true)]);

    await show(tester, table(const {'m1'}));
    expect(tester.widget<Checkbox>(find.byType(Checkbox).at(0)).onChanged, isNull);
    expect(tester.widget<Checkbox>(find.byType(Checkbox).at(3)).onChanged, isNotNull);
  });

  testWidgets('a new category needs a name and a time limit', (tester) async {
    final saved = <(String, int)>[];
    await openDialog(
      tester,
      CategoryDialog(onSave: (name, hours) async => saved.add((name, hours)), onRemove: () async {}),
    );
    expect(find.text('Remove category'), findsNothing);
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('Enter a name for the category'), findsOneWidget);

    await tester.enterText(find.byType(TextField).at(0), 'Pest control');
    await tester.enterText(find.byType(TextField).at(1), '800');
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('The time limit is 1 to 720 hours'), findsOneWidget);
    expect(saved, isEmpty);

    await tester.enterText(find.byType(TextField).at(1), '48');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    expect(saved, [('Pest control', 48)]);
    expect(find.byType(CategoryDialog), findsNothing);
  });

  testWidgets('removing asks first and shows why it was refused', (tester) async {
    var asked = 0;
    await openDialog(
      tester,
      CategoryDialog(
        category: pests,
        onSave: (name, hours) async {},
        onRemove: () async {
          asked++;
          throw ApiException(status: 409, error: 'CONFLICT', message: 'Still open complaints');
        },
      ),
    );
    await tester.tap(find.text('Remove category'));
    await tester.pump();
    expect(asked, 0);
    await tester.tap(find.text('Yes, remove'));
    await tester.pump();
    await tester.pump();
    expect(asked, 1);
    expect(find.text('Still open complaints'), findsOneWidget);
  });

  testWidgets('Other keeps its name and cannot be removed', (tester) async {
    await openDialog(
        tester, CategoryDialog(category: other, onSave: (name, hours) async {}, onRemove: () async {}));
    expect(find.text('Remove category'), findsNothing);
    expect(tester.widget<TextField>(find.byType(TextField).at(0)).enabled, isFalse);
  });
}

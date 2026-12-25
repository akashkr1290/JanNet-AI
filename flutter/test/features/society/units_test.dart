import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/society/society_api.dart';
import 'package:jannet_ai/features/society/units/add_units_sheet.dart';
import 'package:jannet_ai/features/society/units/unit_dialogs.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget dialog) async {
    tester.view.physicalSize = const Size(1000, 1400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: dialog)));
  }

  const tower = BlockInfo(blockId: 'b1', name: 'Tower A', kind: 'TOWER', unitCount: 4);

  test('a unit carries its block and, for the Society Admin, its people', () {
    final unit = UnitOption.fromJson({
      'unitId': 'u1', 'label': 'A-101', 'blockId': 'b1', 'blockName': 'Tower A', 'unitType': 'FLAT', 'floor': 1,
      'active': true, 'residents': 2, 'waiting': 1,
    });
    expect((unit.blockId, unit.residents, unit.waiting), ('b1', 2, 1));
    expect(UnitOption.fromJson({'unitId': 'u1', 'label': 'A-101'}).residents, isNull);
  });

  testWidgets('a unit needs a number and a possible floor', (tester) async {
    await show(tester, const UnitDialog(blocks: [tower]));
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('Enter the unit number'), findsOneWidget);

    await tester.enterText(find.byType(TextField).first, 'A-101');
    await tester.enterText(find.byType(TextField).last, '400');
    await tester.tap(find.text('Save'));
    await tester.pump();
    expect(find.text('The floor must be a number from -5 to 200'), findsOneWidget);
  });

  testWidgets('editing starts with the values of the unit', (tester) async {
    await show(
      tester,
      const UnitDialog(
        blocks: [tower],
        unit: UnitOption(unitId: 'u1', label: 'A-101', blockId: 'b1', unitType: 'SHOP', floor: 0),
      ),
    );
    expect(find.text('Edit unit'), findsOneWidget);
    expect(find.text('A-101'), findsWidgets);
    expect(find.text('Tower A'), findsOneWidget);
    expect(find.text('Shop'), findsOneWidget);
  });

  testWidgets('a refused delete shows the reason and stays open', (tester) async {
    await show(
      tester,
      DeleteDialog(
        title: 'Delete unit?',
        message: 'A-101',
        onDelete: () async => throw ApiException(
            status: 409, error: 'CONFLICT', message: 'Somebody lives in this unit. Remove its residents first'),
      ),
    );
    await tester.tap(find.text('Delete'));
    await tester.pump();
    expect(find.text('Somebody lives in this unit. Remove its residents first'), findsOneWidget);
    expect(find.text('Delete unit?'), findsOneWidget);
  });

  testWidgets('adding by floor shows how many units come', (tester) async {
    await show(tester, const AddUnitsSheet(blocks: [tower]));
    expect(find.text('48 units will be added'), findsOneWidget);
    expect(find.text('Add 48 units'), findsOneWidget);
  });
}

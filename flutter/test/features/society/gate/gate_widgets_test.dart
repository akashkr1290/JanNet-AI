import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/gate/gate_api.dart';
import 'package:jannet_ai/features/society/gate/gate_widgets.dart';

void main() {
  test('waiting clock shows minutes and seconds', () {
    expect(waitingClock(0), '0:00');
    expect(waitingClock(160), '2:40');
    expect(waitingClock(-5), '0:00');
  });

  test('clock time uses AM and PM', () {
    expect(clockTime(null), '');
    expect(clockTime(DateTime(2026, 12, 6, 8, 5)), '08:05 AM');
    expect(clockTime(DateTime(2026, 12, 6, 0, 30)), '12:30 AM');
    expect(clockTime(DateTime(2026, 12, 6, 18, 0)), '06:00 PM');
  });

  test('every visitor type has an icon', () {
    final icons = {for (final k in [...GateKind.visitorKinds, GateKind.resident]) gateKindIcon(k)};
    expect(icons.length, 5);
  });

  testWidgets('entry card shows the visitor, flat, waiting time and buttons', (tester) async {
    var called = false;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: GateEntryCard(
          entry: const GateEntry(
            entryId: 'e-1',
            number: 'GE-0042',
            kind: 'DELIVERY',
            visitorName: 'Ravi',
            company: 'Swiggy',
            unitLabel: 'A-101',
            vehiclePlate: 'UP32AB1234',
            status: 'WAITING',
            waitingSeconds: 160,
          ),
          actions: [GateButton(label: 'Call flat', kind: GateButtonKind.primary, onPressed: () => called = true)],
        ),
      ),
    ));
    expect(find.textContaining('Ravi'), findsOneWidget);
    expect(find.textContaining('A-101'), findsOneWidget);
    expect(find.textContaining('UP 32 AB 1234'), findsOneWidget);
    expect(find.text('Waiting 2:40'), findsOneWidget);
    await tester.tap(find.text('Call flat'));
    expect(called, isTrue);
  });

  testWidgets('resident vehicle rows say so instead of a visitor name', (tester) async {
    await tester.pumpWidget(const MaterialApp(
      home: Scaffold(
        body: GateEntryCard(
          entry: GateEntry(
            entryId: 'e-2',
            number: 'GE-0043',
            kind: 'RESIDENT',
            visitorName: 'Resident vehicle',
            unitLabel: 'B-204',
            status: 'INSIDE',
          ),
        ),
      ),
    ));
    expect(find.text('Resident vehicle'), findsOneWidget);
    expect(find.text('Inside'), findsOneWidget);
  });
}

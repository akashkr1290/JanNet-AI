import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/gate/gate_api.dart';
import 'package:jannet_ai/features/society/gate/resident_visitors_screen.dart';

void main() {
  Future<void> pump(WidgetTester tester, GateEntry entry) => tester.pumpWidget(MaterialApp(
        home: Scaffold(body: SingleChildScrollView(child: VisitorAtGateCard(entry: entry, onAnswered: () {}))),
      ));

  testWidgets('a delivery at the gate can be let in, left at the gate or denied', (tester) async {
    await pump(
        tester,
        const GateEntry(
          entryId: 'e-1',
          number: 'GE-0042',
          kind: 'DELIVERY',
          visitorName: 'Ravi',
          company: 'Swiggy',
          unitLabel: 'A-101',
          vehiclePlate: 'UP32AB1234',
          guardName: 'Gopal Singh',
          status: 'WAITING',
          waitingSeconds: 40,
          actions: GateActions(canApprove: true, canDeny: true, canLeaveAtGate: true),
        ));
    expect(find.text('AT THE GATE NOW'), findsOneWidget);
    expect(find.text('Ravi'), findsOneWidget);
    expect(find.text('UP 32 AB 1234'), findsOneWidget);
    expect(find.text('Let in'), findsOneWidget);
    expect(find.text('Leave at gate'), findsOneWidget);
    expect(find.text('Deny'), findsOneWidget);
  });

  testWidgets('a guest cannot be left at the gate', (tester) async {
    await pump(
        tester,
        const GateEntry(
          entryId: 'e-2',
          number: 'GE-0043',
          kind: 'GUEST',
          visitorName: 'Meera',
          guestCount: 2,
          status: 'WAITING',
          actions: GateActions(canApprove: true, canDeny: true),
        ));
    expect(find.text('Meera + 1'), findsOneWidget);
    expect(find.text('Leave at gate'), findsNothing);
  });
}

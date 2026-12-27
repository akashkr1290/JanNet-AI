import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/proof_widgets.dart';
import 'package:jannet_ai/features/society/society_api.dart';

void main() {
  Future<void> show(WidgetTester tester, Widget child) =>
      tester.pumpWidget(MaterialApp(home: Scaffold(body: SingleChildScrollView(child: child))));

  test('the Society Admin approves owners and tenants only with a proof', () {
    const waiting = RequestChecks(proofNeeded: true);
    const added = RequestChecks(proofNeeded: true, proofAdded: true, proofType: ProofType.rentAgreement);
    const family = RequestChecks();
    expect((waiting.mayApprove, added.mayApprove, family.mayApprove), (false, true, true));
    // A co-owner is invited by the owner, who vouches for them, and confirmed by the Society Admin.
    expect({for (final r in SocietyRole.residents) r: ProofType.neededFor(r)}, {
      SocietyRole.owner: true,
      SocietyRole.coOwner: false,
      SocietyRole.tenant: true,
      SocietyRole.family: false,
    });
  });

  test('checks are read from a waiting request and missing for an owner', () {
    final json = {
      'membershipId': 'm1', 'fullName': 'Ravi', 'role': 'TENANT', 'status': 'PENDING', 'unitLabel': 'A-103',
      'checks': {
        'contactVerified': true, 'flatOwner': 'Asha', 'proofNeeded': true, 'proofType': 'ELECTRICITY_BILL',
        'proofAdded': true, 'proofRequested': false,
      },
    };
    final checks = MemberInfo.fromJson(json).checks!;
    expect((checks.contactVerified, checks.flatOwner, checks.proofType), (true, 'Asha', ProofType.electricityBill));
    expect(MemberInfo.fromJson({...json, 'checks': null}).checks, isNull);
  });

  testWidgets('a tenant with a proof shows every check', (tester) async {
    await show(
      tester,
      const RequestCheckList(
        role: SocietyRole.tenant,
        checks: RequestChecks(
          contactVerified: true, flatOwner: 'Asha', proofNeeded: true, proofAdded: true,
          proofType: ProofType.rentAgreement,
        ),
      ),
    );
    expect(find.text('Mobile number or email verified'), findsOneWidget);
    expect(find.text('Owner of this flat: Asha'), findsOneWidget);
    expect(find.text('Proof added: Rent agreement'), findsOneWidget);
  });

  testWidgets('a second owner and a missing proof stand out', (tester) async {
    await show(
      tester,
      const RequestCheckList(
        role: SocietyRole.owner,
        checks: RequestChecks(flatOwner: 'Asha', proofNeeded: true, proofRequested: true),
      ),
    );
    expect(find.text('This flat already has an owner: Asha'), findsOneWidget);
    expect(find.text('You asked for a proof. Not added yet'), findsOneWidget);
    expect(find.byIcon(Icons.error_outline_rounded), findsNWidgets(3));
  });

  testWidgets('the proof can be sent only with a photo and says no Aadhaar', (tester) async {
    await show(
      tester,
      const AddProofSheet(
        request: SocietyMembership(
          membershipId: 'm1', societyId: 's', societyName: 'Demo Greens', societyStatus: 'ACTIVE', role: 'TENANT',
          status: 'PENDING', unitLabel: 'A-101',
        ),
      ),
    );
    expect(find.text('Proof for A-101'), findsOneWidget);
    expect(find.textContaining('Do not add Aadhaar'), findsOneWidget);
    expect(tester.widget<FilledButton>(find.byType(FilledButton)).onPressed, isNull);
  });
}

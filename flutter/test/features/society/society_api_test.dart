import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/society_api.dart';

void main() {
  test('SocietyMembership parses GET /societies/mine', () {
    final m = SocietyMembership.fromJson({
      'membershipId': 'm-1',
      'societyId': 's-1',
      'societyName': 'Demo Greens',
      'societyStatus': 'ACTIVE',
      'role': 'OWNER',
      'status': 'APPROVED',
      'unitLabel': 'A-101',
    });
    expect(m.isApproved, isTrue);
    expect(m.societyActive, isTrue);
    expect(m.unitLabel, 'A-101');
  });

  test('EnterableSociety groups approved roles of active societies only', () {
    SocietyMembership m(String sid, String role, String status, [String societyStatus = 'ACTIVE']) =>
        SocietyMembership(
          membershipId: '$sid-$role',
          societyId: sid,
          societyName: 'Society $sid',
          societyStatus: societyStatus,
          role: role,
          status: status,
        );
    final list = EnterableSociety.fromMemberships([
      m('s1', 'OWNER', 'APPROVED'),
      m('s1', 'SOCIETY_ADMIN', 'APPROVED'),
      m('s1', 'OWNER', 'APPROVED'),
      m('s2', 'TENANT', 'PENDING'),
      m('s3', 'GUARD', 'APPROVED', 'SUSPENDED'),
    ]);
    expect(list, hasLength(1));
    expect(list.single.societyId, 's1');
    expect(list.single.roles, ['OWNER', 'SOCIETY_ADMIN']);
  });

  test('UnitOption, BlockInfo, BulkUnitsResult and MemberInfo parse backend JSON', () {
    final unit = UnitOption.fromJson({'unitId': 'u1', 'label': 'A-101', 'blockName': 'Tower A', 'unitType': 'FLAT', 'floor': 1});
    expect(unit.floor, 1);
    final block = BlockInfo.fromJson({'blockId': 'b1', 'name': 'Tower A', 'kind': 'TOWER', 'unitCount': 48});
    expect(block.unitCount, 48);
    final bulk = BulkUnitsResult.fromJson({'created': 40, 'skipped': 2, 'blocksCreated': 1, 'errors': ['Line 3: label is missing']});
    expect(bulk.errors.single, contains('Line 3'));
    final member = MemberInfo.fromJson({
      'membershipId': 'm1',
      'userId': 7,
      'fullName': 'Ravi Kumar',
      'mobileLast4': '4321',
      'role': 'TENANT',
      'status': 'PENDING',
      'unitLabel': 'B-202',
      'requestedAt': '2026-12-05T10:00:00',
    });
    expect(member.userId, 7);
    expect(member.mobileLast4, '4321');
  });

  test('SocietySearchResult joins the place parts that are present', () {
    final r = SocietySearchResult.fromJson({'societyId': 's1', 'name': 'Demo Greens', 'city': 'Patna', 'state': null, 'pincode': '800001'});
    expect(r.place, 'Patna, 800001');
  });

  test('UnitLabelPreview follows the backend generator rule', () {
    expect(UnitLabelPreview.floors('A-', 0, 1, 2), ['A-G01', 'A-G02', 'A-101', 'A-102']);
    expect(UnitLabelPreview.series('V-', 1, 3), ['V-1', 'V-2', 'V-3']);
  });

  test('SocietyRole labels every role', () {
    for (final role in [...SocietyRole.staff, ...SocietyRole.residents]) {
      expect(SocietyRole.label(role), isNot(role));
    }
  });
}

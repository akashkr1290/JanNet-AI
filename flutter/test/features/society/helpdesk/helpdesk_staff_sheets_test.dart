import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/helpdesk/helpdesk_staff_sheets.dart';

void main() {
  test('every category code has an English trade name', () {
    for (final code in ['PLUMBING', 'ELECTRICAL', 'LIFT', 'CLEANING', 'SECURITY', 'PARKING', 'WATER', 'OTHER']) {
      expect(tradeLabel(code), isNot(code));
    }
    expect(tradeLabel('NEW_ONE'), 'NEW_ONE');
  });
}

import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/features/society/admin_societies_screen.dart';

void main() {
  test('suggestSocietySlug makes a valid society code from the name', () {
    final rule = RegExp(r'^[a-z][a-z0-9_]{2,23}$');
    expect(suggestSocietySlug('Demo Greens Phase 2'), 'demo_greens_phase_2');
    expect(suggestSocietySlug('  Shanti Vihar!! '), 'shanti_vihar');
    expect(suggestSocietySlug('21st Avenue'), 's_21st_avenue');
    final long = suggestSocietySlug('Very Long Society Name With Many Words In It');
    expect(long.length, lessThanOrEqualTo(24));
    expect(rule.hasMatch(long), isTrue);
  });
}

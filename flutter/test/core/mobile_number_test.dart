import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/mobile_number.dart';

void main() {
  test('keeps digits only and never more than ten', () {
    expect(MobileNumberFormatter.clean('98765 43210'), '9876543210');
    expect(MobileNumberFormatter.clean('+91 98765-43210'), '9876543210');
    expect(MobileNumberFormatter.clean('09876543210'), '9876543210');
    expect(MobileNumberFormatter.clean('98765432109999'), '9876543210');
    expect(MobileNumberFormatter.clean('9187654321'), '9187654321'); // a real number that starts with 91
    expect(MobileNumberFormatter.clean('98ab'), '98');
  });

  test('typing an eleventh digit changes nothing', () {
    TextEditingValue value(String text) =>
        TextEditingValue(text: text, selection: TextSelection.collapsed(offset: text.length));
    const formatter = MobileNumberFormatter();
    expect(formatter.formatEditUpdate(value('9876543210'), value('98765432101')).text, '9876543210');
    expect(formatter.formatEditUpdate(value('9187654321'), value('91876543210')).text, '9187654321');
    expect(formatter.formatEditUpdate(value('987'), value('9876')).text, '9876');
  });
}

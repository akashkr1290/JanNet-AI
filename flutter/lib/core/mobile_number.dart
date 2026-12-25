import 'package:flutter/services.dart';

/// The one input rule for Indian mobile numbers, used by every form: digits
/// only and never more than 10. A pasted "+91 98765 43210" or "098765 43210"
/// becomes 9876543210.
class MobileNumberFormatter extends TextInputFormatter {
  const MobileNumberFormatter();

  static const maxDigits = 10;

  static String clean(String text) {
    var digits = text.replaceAll(RegExp(r'[^0-9]'), '');
    if (digits.length > maxDigits && digits.startsWith('91')) digits = digits.substring(2);
    if (digits.length > maxDigits && digits.startsWith('0')) digits = digits.substring(1);
    return digits.length > maxDigits ? digits.substring(0, maxDigits) : digits;
  }

  @override
  TextEditingValue formatEditUpdate(TextEditingValue oldValue, TextEditingValue newValue) {
    final text = clean(newValue.text);
    if (text == newValue.text) return newValue;
    // Typing an 11th digit changes nothing, wherever the cursor is.
    if (oldValue.text.length == maxDigits && newValue.text.length == maxDigits + 1) return oldValue;
    return TextEditingValue(text: text, selection: TextSelection.collapsed(offset: text.length));
  }
}

const List<TextInputFormatter> mobileNumberInput = [MobileNumberFormatter()];

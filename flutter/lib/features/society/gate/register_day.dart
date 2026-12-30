import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../billing/billing_widgets.dart';
import 'gate_api.dart';

/// Asks for a day (the register is kept for 90 days) and opens the visitor
/// register of it as a page; the PDF is behind its Download button.
Future<void> openRegister(BuildContext context) async {
  final today = todayDate();
  var day = today;
  final yes = await showDialog<bool>(
    context: context,
    builder: (_) => StatefulBuilder(
      builder: (context, refresh) => AlertDialog(
        title: const Text('Visitor register'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            DayField(
              label: 'Day',
              value: day,
              first: today.subtract(const Duration(days: 89)),
              last: today,
              onChanged: (d) => refresh(() => day = d),
            ),
            const SizedBox(height: JanSpace.xs),
            Text('Visitors are kept for 90 days.', style: TextStyle(color: JanColors.muted)),
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Open')),
        ],
      ),
    ),
  );
  if (yes != true || !context.mounted) return;
  await openFile(context, () async => Uri.parse(await GateApi.instance.registerPdfUrl(day)));
}

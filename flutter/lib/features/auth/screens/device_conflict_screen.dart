import 'package:flutter/material.dart' hide Text;
import 'package:intl/intl.dart';

import '../../../core/api/api_time.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../widgets/auth_layout.dart';

/// One account works on one device at a time. Shown after the right password
/// when the account is open somewhere else; pops true to continue here (the
/// other device is signed out) or false to leave everything as it is.
class DeviceConflictScreen extends StatelessWidget {
  /// "Phone app", "Chrome on Windows" ... as named by the server.
  final String device;
  final DateTime? lastUsed;

  const DeviceConflictScreen({super.key, required this.device, this.lastUsed});

  /// From the details of the server's SESSION_ACTIVE_ELSEWHERE answer.
  factory DeviceConflictScreen.fromDetails(List<String> details) => DeviceConflictScreen(
        device: details.isEmpty ? 'Another device' : details.first,
        lastUsed: details.length < 2 ? null : parseApiTimestamp(details[1]),
      );

  @override
  Widget build(BuildContext context) {
    final used = lastUsed;
    return JanAuthLayout(
      showBackButton: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const JanAuthHeader(
            title: 'Your account is open on another device',
            subtitle: 'For your safety, one account works on one device at a time.',
          ),
          JanCard(
            child: Row(
              children: [
                Icon(device == 'Phone app' ? Icons.smartphone_rounded : Icons.devices_rounded,
                    color: JanColors.primary, size: 32),
                const SizedBox(width: JanSpace.md),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(device, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
                      if (used != null)
                        Text(trs('Last used: {0}').replaceAll('{0}', DateFormat('dd MMM yyyy, hh:mm a').format(used)),
                            style: const TextStyle(color: JanColors.slate)),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.md),
          const Text(
            'If you continue, that device is signed out. If you do not know that device, continue here and then set a new password with Forgot Password.',
            style: TextStyle(color: JanColors.slate, fontSize: 15, height: 1.4),
          ),
          const SizedBox(height: JanSpace.xl),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Continue on this device'),
          ),
          const SizedBox(height: JanSpace.xs),
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
        ],
      ),
    );
  }
}

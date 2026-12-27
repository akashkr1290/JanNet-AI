import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import 'gate/gate_widgets.dart';
import 'invitation_api.dart';

/// The one-time link right after it was made: send it on WhatsApp or copy it.
class InvitationLink extends StatelessWidget {
  final StaffInvitation invitation;
  final String mobileNumber;
  const InvitationLink({super.key, required this.invitation, required this.mobileNumber});

  Future<void> _copy(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    await Clipboard.setData(ClipboardData(text: invitation.link ?? ''));
    messenger.showSnackBar(const SnackBar(content: Text('Link copied')));
  }

  Future<void> _whatsApp(BuildContext context) async {
    final text = Uri.encodeComponent(invitation.shareText ?? invitation.link ?? '');
    final opened = await openExternal(Uri.parse('https://wa.me/91$mobileNumber?text=$text'));
    if (!opened && context.mounted) await _copy(context);
  }

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: JanSpace.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(trs('Link ready for {0}').replaceAll('{0}', '******${invitation.mobileLast4}'),
                style: TextStyle(color: JanColors.teal, fontWeight: FontWeight.w800)),
            const SizedBox(height: JanSpace.xs),
            SelectableText(invitation.link ?? '', style: const TextStyle(fontWeight: FontWeight.w600)),
            const SizedBox(height: JanSpace.sm),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                FilledButton.icon(
                  onPressed: () => _whatsApp(context),
                  icon: const Icon(Icons.chat_outlined),
                  label: const Text('WhatsApp'),
                ),
                OutlinedButton.icon(
                  onPressed: () => _copy(context),
                  icon: const Icon(Icons.copy_rounded),
                  label: const Text('Copy link'),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            Text('Send it now: the link is shown only once. If it gets lost, create a new one.',
                style: TextStyle(color: JanColors.muted)),
          ],
        ),
      );
}

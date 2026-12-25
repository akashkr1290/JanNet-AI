import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../complaints/picked_photo.dart';
import 'society_api.dart';

/// A proof chosen on this device and not sent yet.
class ProofDraft {
  final String type;
  final PickedPhoto? photo;
  const ProofDraft({this.type = ProofType.rentAgreement, this.photo});
}

/// Chooses the kind of proof and its photo.
class ProofField extends StatefulWidget {
  final ProofDraft value;
  final ValueChanged<ProofDraft> onChanged;
  const ProofField({super.key, required this.value, required this.onChanged});

  @override
  State<ProofField> createState() => _ProofFieldState();
}

class _ProofFieldState extends State<ProofField> {
  String? _error;

  Future<void> _pick(ImageSource source) async {
    try {
      // Larger than other photos, so the text on the paper stays readable.
      final file = await ImagePicker().pickImage(source: source, imageQuality: 85, maxWidth: 2200, maxHeight: 2200);
      if (file == null) return;
      final photo = await PickedPhoto.fromXFile(file);
      if (!mounted) return;
      setState(() => _error = photo.validationError);
      if (_error == null) widget.onChanged(ProofDraft(type: widget.value.type, photo: photo));
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not open the camera or gallery.');
    }
  }

  @override
  Widget build(BuildContext context) {
    final photo = widget.value.photo;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const JanBanner(
          message: 'Only the Society Admin sees the proof. It is deleted after the decision. Do not add Aadhaar.',
        ),
        const SizedBox(height: JanSpace.sm),
        SegmentedButton<String>(
          segments: [
            for (final t in ProofType.all) ButtonSegment(value: t, label: Text(ProofType.label(t))),
          ],
          selected: {widget.value.type},
          onSelectionChanged: (s) => widget.onChanged(ProofDraft(type: s.first, photo: photo)),
        ),
        const SizedBox(height: JanSpace.sm),
        if (photo != null) ...[
          ClipRRect(
            borderRadius: JanRadius.mdAll,
            child: Image.memory(photo.upload.bytes,
                height: 180, fit: BoxFit.contain, semanticLabel: trs('Photo of the proof')),
          ),
          const SizedBox(height: JanSpace.xs),
        ],
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            OutlinedButton.icon(
              onPressed: () => _pick(ImageSource.camera),
              icon: const Icon(Icons.photo_camera_outlined),
              label: const Text('Take a photo'),
            ),
            OutlinedButton.icon(
              onPressed: () => _pick(ImageSource.gallery),
              icon: const Icon(Icons.photo_library_outlined),
              label: const Text('Choose from gallery'),
            ),
          ],
        ),
        if (_error != null) ...[const SizedBox(height: JanSpace.xs), ErrorText(_error!)],
      ],
    );
  }
}

/// Adds a proof to a request that is already sent. Closes with true when sent.
class AddProofSheet extends StatefulWidget {
  final SocietyMembership request;
  const AddProofSheet({super.key, required this.request});

  @override
  State<AddProofSheet> createState() => _AddProofSheetState();
}

class _AddProofSheetState extends State<AddProofSheet> {
  ProofDraft _draft = const ProofDraft();
  bool _sending = false;
  String? _error;

  Future<void> _send() async {
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await SocietyApi.instance.addProof(widget.request.membershipId, _draft.type, _draft.photo!.upload);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text('Proof for {0}'.replaceAll('{0}', widget.request.unitLabel ?? '-'),
              style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
          const SizedBox(height: JanSpace.sm),
          ProofField(value: _draft, onChanged: (d) => setState(() => _draft = d)),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const SizedBox(height: JanSpace.md),
          FilledButton(
            onPressed: _draft.photo == null || _sending ? null : _send,
            child: Text(_sending ? 'Sending...' : 'Send proof'),
          ),
        ],
      ),
    );
  }
}

/// The checks of one request, for the Society Admin.
class RequestCheckList extends StatelessWidget {
  final RequestChecks checks;
  final String role;
  const RequestCheckList({super.key, required this.checks, required this.role});

  Widget _line(bool ok, String text) => Padding(
        padding: const EdgeInsets.only(bottom: 4),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(ok ? Icons.check_circle_outline_rounded : Icons.error_outline_rounded,
                size: 20, color: ok ? JanColors.teal : JanColors.amberDark),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: Text(text, style: TextStyle(color: JanColors.slate, height: 1.35))),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) {
    final owner = checks.flatOwner;
    return Column(
      children: [
        _line(checks.contactVerified,
            checks.contactVerified ? 'Mobile number or email verified' : 'Mobile number and email not verified'),
        if (role == SocietyRole.owner)
          _line(
            owner == null,
            owner == null
                ? 'No other owner in this flat'
                : 'This flat already has an owner: {0}'.replaceAll('{0}', owner),
          )
        else
          _line(
            owner != null,
            owner == null
                ? 'No approved owner in this flat yet'
                : 'Owner of this flat: {0}'.replaceAll('{0}', owner),
          ),
        if (checks.proofAdded)
          _line(true, 'Proof added: {0}'.replaceAll('{0}', trs(ProofType.label(checks.proofType))))
        else if (checks.proofNeeded)
          _line(false, checks.proofRequested ? 'You asked for a proof. Not added yet' : 'No proof added yet'),
      ],
    );
  }
}

/// Shows the photo of a proof.
Future<void> showProof(BuildContext context, String url) => showDialog<void>(
      context: context,
      builder: (context) => Dialog(
        insetPadding: const EdgeInsets.all(JanSpace.md),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Flexible(
              child: InteractiveViewer(
                maxScale: 5,
                child: Image.network(
                  url,
                  fit: BoxFit.contain,
                  semanticLabel: trs('Photo of the proof'),
                  errorBuilder: (context, error, stack) => const Padding(
                    padding: EdgeInsets.all(JanSpace.lg),
                    child: Text('The photo could not be loaded. Close it and try again.'),
                  ),
                ),
              ),
            ),
            TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Close')),
          ],
        ),
      ),
    );

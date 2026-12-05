import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';

/// Worker: mark a job fixed (Figma "Worker: Mark as fixed"). At least one
/// after photo is required; a short note is optional. Returns true when sent.
class ResolveJobScreen extends StatefulWidget {
  final String complaintId;
  final String number;
  const ResolveJobScreen({super.key, required this.complaintId, required this.number});

  @override
  State<ResolveJobScreen> createState() => _ResolveJobScreenState();
}

class _ResolveJobScreenState extends State<ResolveJobScreen> {
  static const _maxPhotos = 3;
  final List<PickedPhoto> _photos = [];
  final _note = TextEditingController();
  bool _sending = false;
  String? _error;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Future<void> _takePhoto() async {
    if (_photos.length >= _maxPhotos) return;
    try {
      final file = await ImagePicker()
          .pickImage(source: ImageSource.camera, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
      if (file == null) return;
      final photo = await PickedPhoto.fromXFile(file);
      final problem = photo.validationError;
      if (!mounted) return;
      setState(() {
        if (problem != null) {
          _error = problem;
        } else {
          _photos.add(photo);
          _error = null;
        }
      });
    } catch (_) {
      if (mounted) setState(() => _error = trs('Could not open the camera or gallery.'));
    }
  }

  Future<void> _send() async {
    if (_photos.isEmpty) {
      setState(() => _error = trs('Add at least one photo'));
      return;
    }
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await HelpdeskApi.instance.resolve(widget.complaintId,
          note: _note.text, photos: [for (final p in _photos) p.upload]);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: widget.number,
      maxWidth: 640,
      bottomBar: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.sm, JanSpace.md, JanSpace.md),
          child: FilledButton(onPressed: _sending ? null : _send, child: Text(_sending ? 'Sending...' : 'Send as fixed')),
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.lg),
        children: [
          const HelpdeskLabel('AFTER PHOTO (REQUIRED)'),
          Wrap(
            spacing: 10,
            runSpacing: 10,
            children: [
              for (var i = 0; i < _photos.length; i++)
                Stack(
                  children: [
                    ClipRRect(
                      borderRadius: BorderRadius.circular(12),
                      child: Image.memory(_photos[i].upload.bytes, width: 96, height: 96, fit: BoxFit.cover,
                          semanticLabel: trs('Photo {0}').replaceAll('{0}', '${i + 1}')),
                    ),
                    Positioned(
                      right: 0,
                      top: 0,
                      child: IconButton(
                        tooltip: trs('Remove photo'),
                        visualDensity: VisualDensity.compact,
                        style: IconButton.styleFrom(backgroundColor: JanColors.white),
                        icon: const Icon(Icons.close_rounded, size: 18),
                        onPressed: () => setState(() => _photos.removeAt(i)),
                      ),
                    ),
                  ],
                ),
              if (_photos.length < _maxPhotos)
                Semantics(
                  button: true,
                  label: trs('Take a photo'),
                  child: InkWell(
                    onTap: _takePhoto,
                    borderRadius: BorderRadius.circular(12),
                    child: Container(
                      width: 96,
                      height: 96,
                      decoration: BoxDecoration(
                        color: JanColors.white,
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: JanColors.border, width: 1.2),
                      ),
                      child: const Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Icon(Icons.photo_camera_outlined, color: JanColors.primary),
                          SizedBox(height: 4),
                          Text('Add photo', style: TextStyle(fontSize: 11.5, color: JanColors.primary, fontWeight: FontWeight.w600)),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
          const HelpdeskLabel('WHAT DID YOU DO?'),
          TextField(
            controller: _note,
            minLines: 2,
            maxLines: 5,
            maxLength: 1000,
            decoration: InputDecoration(hintText: trs('For example: washer changed, no leak now'), border: const OutlineInputBorder()),
          ),
          const SizedBox(height: JanSpace.sm),
          const AiNote(
            text: 'The resident gets a notification and checks the work.',
            icon: Icons.check_circle_outline,
            background: JanColors.primaryLight,
            foreground: JanColors.navy,
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        ],
      ),
    );
  }
}

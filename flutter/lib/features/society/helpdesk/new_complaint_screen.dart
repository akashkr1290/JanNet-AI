import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../society_api.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';

/// Resident: file a helpdesk complaint (Figma "Resident: New complaint").
/// The flat comes from my approved memberships (no typing); inside my flat or
/// a common area; description in any language; up to 3 photos. Returns the
/// filed complaint to the caller.
class NewComplaintScreen extends StatefulWidget {
  const NewComplaintScreen({super.key});

  @override
  State<NewComplaintScreen> createState() => _NewComplaintScreenState();
}

class _NewComplaintScreenState extends State<NewComplaintScreen> {
  static const _maxPhotos = 3;

  late Future<List<SocietyMembership>> _flats;
  String? _unitId;
  bool _common = false;
  final _description = TextEditingController();
  final List<PickedPhoto> _photos = [];
  bool _sending = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _flats = _loadFlats();
  }

  @override
  void dispose() {
    _description.dispose();
    super.dispose();
  }

  /// My approved resident memberships with a flat, in the current society.
  Future<List<SocietyMembership>> _loadFlats() async {
    final societyId = SocietySession.instance.societyId;
    final seen = <String>{};
    final flats = (await SocietyApi.instance.mine())
        .where((m) => m.societyId == societyId && m.isApproved && SocietyRole.residents.contains(m.role))
        .where((m) => m.unitId != null && seen.add(m.unitId!))
        .toList();
    if (flats.length == 1 && mounted) setState(() => _unitId = flats.single.unitId);
    return flats;
  }

  Future<void> _addPhoto(ImageSource source) async {
    if (_photos.length >= _maxPhotos) return;
    try {
      final file = await ImagePicker().pickImage(source: source, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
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

  Future<void> _choosePhotoSource() async {
    final source = await showModalBottomSheet<ImageSource>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.photo_camera_outlined),
              title: const Text('Take a photo'),
              onTap: () => Navigator.of(context).pop(ImageSource.camera),
            ),
            ListTile(
              leading: const Icon(Icons.photo_library_outlined),
              title: const Text('Choose from gallery'),
              onTap: () => Navigator.of(context).pop(ImageSource.gallery),
            ),
          ],
        ),
      ),
    );
    if (source != null) await _addPhoto(source);
  }

  Future<void> _send() async {
    final text = _description.text.trim();
    if (_unitId == null) {
      setState(() => _error = trs('Choose your flat'));
      return;
    }
    if (text.length < 5) {
      setState(() => _error = trs('Please describe the problem (at least 5 characters)'));
      return;
    }
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      final filed = await HelpdeskApi.instance.file(
        unitId: _unitId!,
        locationType: _common ? 'COMMON' : 'FLAT',
        description: text,
        photos: [for (final p in _photos) p.upload],
      );
      if (mounted) Navigator.of(context).pop(filed);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Widget _whereOption(String label, bool common) {
    final on = _common == common;
    return Expanded(
      child: Semantics(
        button: true,
        selected: on,
        child: InkWell(
          onTap: () => setState(() => _common = common),
          borderRadius: BorderRadius.circular(9),
          child: Container(
            padding: const EdgeInsets.symmetric(vertical: 10),
            alignment: Alignment.center,
            decoration: BoxDecoration(color: on ? JanColors.primary : null, borderRadius: BorderRadius.circular(9)),
            child: Text(label,
                style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: on ? JanColors.onPrimary : JanColors.ink)),
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'New complaint',
      maxWidth: 640,
      bottomBar: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.sm, JanSpace.md, JanSpace.md),
          child: FilledButton(
            onPressed: _sending ? null : _send,
            child: Text(_sending ? 'Sending...' : 'Send complaint'),
          ),
        ),
      ),
      body: FutureBuilder<List<SocietyMembership>>(
        future: _flats,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) {
            return JanErrorState(message: snapshot.error.toString(), onRetry: () => setState(() => _flats = _loadFlats()));
          }
          final flats = snapshot.data!;
          if (flats.isEmpty) {
            return const JanEmptyState(
              icon: Icons.apartment_rounded,
              title: 'No flat yet',
              message: 'Only residents of an approved flat can file helpdesk complaints.',
            );
          }
          return ListView(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.lg),
            children: [
              const HelpdeskLabel('FLAT'),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  for (final f in flats)
                    ChoiceChip(
                      avatar: const Icon(Icons.apartment_rounded, size: 18),
                      label: Text(f.unitLabel ?? '-'),
                      selected: _unitId == f.unitId,
                      onSelected: (_) => setState(() => _unitId = f.unitId),
                    ),
                ],
              ),
              const HelpdeskLabel('WHERE IS THE PROBLEM?'),
              Container(
                padding: const EdgeInsets.all(4),
                decoration: BoxDecoration(
                  color: JanColors.card,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: JanColors.border),
                ),
                child: Row(children: [_whereOption('Inside my flat', false), const SizedBox(width: 4), _whereOption('Common area', true)]),
              ),
              const HelpdeskLabel('WHAT IS WRONG?'),
              TextField(
                controller: _description,
                minLines: 4,
                maxLines: 8,
                maxLength: 2000,
                textCapitalization: TextCapitalization.sentences,
                decoration: InputDecoration(
                  hintText: trs('Describe the problem'),
                  helperText: trs('Any language is fine'),
                  border: const OutlineInputBorder(),
                ),
              ),
              HelpdeskLabel(trs('PHOTOS (UP TO {0})').replaceAll('{0}', '$_maxPhotos')),
              Wrap(
                spacing: 10,
                runSpacing: 10,
                children: [
                  for (var i = 0; i < _photos.length; i++)
                    Stack(
                      children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(12),
                          child: Image.memory(_photos[i].upload.bytes,
                              width: 96, height: 96, fit: BoxFit.cover, semanticLabel: trs('Photo {0}').replaceAll('{0}', '${i + 1}')),
                        ),
                        Positioned(
                          right: 0,
                          top: 0,
                          child: IconButton(
                            tooltip: trs('Remove photo'),
                            visualDensity: VisualDensity.compact,
                            style: IconButton.styleFrom(backgroundColor: JanColors.card),
                            icon: const Icon(Icons.close_rounded, size: 18),
                            onPressed: () => setState(() => _photos.removeAt(i)),
                          ),
                        ),
                      ],
                    ),
                  if (_photos.length < _maxPhotos)
                    Semantics(
                      button: true,
                      label: trs('Add photo'),
                      child: InkWell(
                        onTap: _choosePhotoSource,
                        borderRadius: BorderRadius.circular(12),
                        child: Container(
                          width: 96,
                          height: 96,
                          decoration: BoxDecoration(
                            color: JanColors.card,
                            borderRadius: BorderRadius.circular(12),
                            border: Border.all(color: JanColors.border, width: 1.2),
                          ),
                          child: Column(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Icon(Icons.photo_camera_outlined, color: JanColors.primary),
                              const SizedBox(height: 4),
                              Text('Add photo', style: TextStyle(fontSize: 11.5, color: JanColors.primary, fontWeight: FontWeight.w600)),
                            ],
                          ),
                        ),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: JanSpace.md),
              const AiNote(text: 'NagrikConnect picks the category. If it is not sure, the maintenance team picks it.'),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            ],
          );
        },
      ),
    );
  }
}

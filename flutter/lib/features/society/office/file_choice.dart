import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/upload_file.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../complaints/picked_photo.dart';
import 'pdf_file.dart';

/// "Add a PDF" and "Add a photo"; shows which one was added and can take it away.
class FileChoice extends StatelessWidget {
  final UploadFile? file;
  final ValueChanged<UploadFile?> onChanged;
  const FileChoice({super.key, required this.file, required this.onChanged});

  static const _maxBytes = 10 * 1024 * 1024;

  Future<void> _choose(BuildContext context, Future<UploadFile?> Function() pick) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final chosen = await pick();
      if (chosen == null) return;
      if (chosen.bytes.length > _maxBytes) {
        messenger.showSnackBar(const SnackBar(content: Text('The file is too large (at most 10 MB)')));
        return;
      }
      onChanged(chosen);
    } catch (_) {
      messenger.showSnackBar(const SnackBar(content: Text('Could not open the file. Try again.')));
    }
  }

  static Future<UploadFile?> _photo() async {
    final photo =
        await ImagePicker().pickImage(source: ImageSource.gallery, imageQuality: 85, maxWidth: 2200, maxHeight: 2200);
    return photo == null ? null : (await PickedPhoto.fromXFile(photo)).upload;
  }

  @override
  Widget build(BuildContext context) => file == null
      ? Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            OutlinedButton.icon(
                onPressed: () => _choose(context, pickPdf),
                icon: const Icon(Icons.picture_as_pdf_outlined),
                label: const Text('Add a PDF')),
            OutlinedButton.icon(
                onPressed: () => _choose(context, _photo),
                icon: const Icon(Icons.add_a_photo_outlined),
                label: const Text('Add a photo')),
          ],
        )
      : Row(
          children: [
            Icon(Icons.check_circle_rounded, color: JanColors.teal),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: Text(file!.contentType == 'application/pdf' ? 'PDF added' : 'Photo added')),
            TextButton(onPressed: () => onChanged(null), child: const Text('Remove')),
          ],
        );
}

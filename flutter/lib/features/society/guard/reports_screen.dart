import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart';
import '../living/living_widgets.dart';
import 'guard_api.dart';

/// "14/1/2027, 08:15 PM".
String dayAndTime(DateTime? time) => time == null ? '' : '${dayLabel(time.toLocal())}, ${clockTime(time)}';

/// What guards reported to the Society Admin (a broken lock, a leak). A guard
/// adds with words, a place and one photo; the Society Admin marks it as done.
class GuardReportsScreen extends StatefulWidget {
  final Future<List<GuardReport>> Function()? loadAll;

  /// Opens the form at once.
  final bool add;
  const GuardReportsScreen({super.key, this.loadAll, this.add = false});

  @override
  State<GuardReportsScreen> createState() => _GuardReportsScreenState();
}

class _GuardReportsScreenState extends LivingState<GuardReportsScreen, List<GuardReport>> {
  @override
  void initState() {
    super.initState();
    if (widget.add) WidgetsBinding.instance.addPostFrameCallback((_) => _add());
  }

  @override
  String get title => 'Reports from the gate';

  @override
  Future<List<GuardReport>> load() => (widget.loadAll ?? GuardApi.instance.reports)();

  Future<void> _add() async {
    final words = TextEditingController();
    final place = TextEditingController();
    PickedPhoto? photo;
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Report something',
        action: 'Send',
        fields: (context, refresh) => [
          TextField(
              controller: words,
              maxLength: 500,
              minLines: 2,
              maxLines: 5,
              decoration: InputDecoration(labelText: trs('What happened?'), counterText: '')),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: place,
              maxLength: 80,
              decoration: InputDecoration(labelText: trs('Place (optional)'), counterText: '')),
          const SizedBox(height: JanSpace.sm),
          OutlinedButton.icon(
            onPressed: () async {
              try {
                final file = await ImagePicker()
                    .pickImage(source: ImageSource.camera, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
                if (file == null) return;
                final picked = await PickedPhoto.fromXFile(file);
                if (picked.validationError == null && context.mounted) refresh(() => photo = picked);
              } catch (_) {
                // No camera: the report also works without a photo.
              }
            },
            icon: Icon(photo == null ? Icons.photo_camera_outlined : Icons.check_rounded),
            label: Text(photo == null ? 'Take a photo (optional)' : 'Photo added'),
          ),
        ],
        onDone: () async {
          if (words.text.trim().length < 3) return 'Write what happened';
          await GuardApi.instance.report(place: place.text, words: words.text.trim(), photo: photo?.upload);
          return null;
        },
      ),
    );
    if (done == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The Society Admin was told')));
      reload();
    }
  }

  Future<void> _close(GuardReport r) async {
    final note = TextEditingController();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Mark as done?',
        action: 'Done',
        fields: (context, refresh) => [
          TextField(
              controller: note,
              maxLength: 200,
              decoration: InputDecoration(labelText: trs('What was done? (optional)'), counterText: '')),
        ],
        onDone: () async {
          await GuardApi.instance.closeReport(r.reportId, note.text);
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  @override
  Widget? fab(List<GuardReport> data) => FloatingActionButton.extended(
      onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Report something'));

  @override
  List<Widget> rows(List<GuardReport> data) => [
        if (data.isEmpty) Text('No reports yet.', style: TextStyle(color: JanColors.muted)),
        for (final r in data)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: JanCard(
              padding: const EdgeInsets.all(14),
              borderRadius: JanRadius.mdAll,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                          child: Text(r.words, style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy))),
                      const SizedBox(width: JanSpace.xs),
                      Text(r.done ? 'Done' : 'Open',
                          style: TextStyle(fontWeight: FontWeight.w700, color: r.done ? JanColors.teal : JanColors.amberDark)),
                    ],
                  ),
                  Text([if (r.place != null) r.place!, r.createdByName, dayAndTime(r.createdAt)].join('  |  '),
                      style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  if (r.photoUrl != null) ...[
                    const SizedBox(height: JanSpace.xs),
                    ClipRRect(
                      borderRadius: JanRadius.mdAll,
                      child: Image.network(r.photoUrl!,
                          height: 180,
                          fit: BoxFit.cover,
                          semanticLabel: trs('Photo of the report'),
                          errorBuilder: (_, __, ___) => Text('The photo cannot be shown.', style: TextStyle(color: JanColors.muted))),
                    ),
                  ],
                  if (r.done && r.closedByName != null)
                    Text([trs('Done by {0}').replaceAll('{0}', r.closedByName!), if (r.closedNote != null) r.closedNote!].join(': '),
                        style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  if (r.canClose) ...[
                    const SizedBox(height: JanSpace.xs),
                    OutlinedButton(onPressed: busy ? null : () => _close(r), child: const Text('Mark as done')),
                  ],
                ],
              ),
            ),
          ),
      ];
}

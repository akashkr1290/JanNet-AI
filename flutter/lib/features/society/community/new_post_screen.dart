import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'community_api.dart';

/// New post, poll or notice (Figma "Resident: New post or poll"). Notices are
/// only for the Society Admin. Member posts are checked for abuse and spam.
class NewPostScreen extends StatefulWidget {
  const NewPostScreen({super.key});

  @override
  State<NewPostScreen> createState() => _NewPostScreenState();
}

class _NewPostScreenState extends State<NewPostScreen> {
  final _title = TextEditingController();
  final _body = TextEditingController();
  final List<TextEditingController> _options = [TextEditingController(), TextEditingController()];
  String _kind = PostKind.post;
  late DateTime _closes = DateTime.now().add(const Duration(days: 3));
  bool _saving = false;
  String? _error;

  bool get _admin => SocietySession.instance.isAdmin;

  @override
  void dispose() {
    for (final c in [_title, _body, ..._options]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _pickClose() async {
    final now = DateTime.now();
    final day = await showDatePicker(
      context: context,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 30)),
      initialDate: _closes,
    );
    if (day == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(_closes));
    if (time == null || !mounted) return;
    setState(() => _closes = DateTime(day.year, day.month, day.day, time.hour, time.minute));
  }

  Future<void> _save() async {
    final poll = _kind == PostKind.poll;
    if ((poll || _kind == PostKind.notice) && _title.text.trim().isEmpty) {
      setState(() => _error = trs(poll ? 'Write the poll question' : 'Write a title'));
      return;
    }
    if (!poll && _body.text.trim().isEmpty) {
      setState(() => _error = trs('Write something to post'));
      return;
    }
    final options = _options.map((c) => c.text.trim()).where((o) => o.isNotEmpty).toList();
    if (poll && options.length < 2) {
      setState(() => _error = trs('A poll needs 2 to 6 different options'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final created = await CommunityApi.instance.create(
        kind: _kind,
        title: _title.text,
        body: _body.text,
        options: poll ? options : null,
        closesAt: poll ? _closes : null,
      );
      if (mounted) Navigator.of(context).pop(created);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final kinds = [PostKind.post, PostKind.poll, if (_admin) PostKind.notice];
    final poll = _kind == PostKind.poll;
    return JanPage(
      title: 'New post',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          Wrap(
            spacing: JanSpace.xs,
            children: [
              for (final k in kinds)
                HelpdeskFilterChip(label: PostKind.label(k), selected: _kind == k, onTap: () => setState(() => _kind = k)),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          if (_kind != PostKind.post)
            TextField(
              controller: _title,
              maxLength: 140,
              decoration: InputDecoration(labelText: trs(poll ? 'Question' : 'Title'), counterText: ''),
            ),
          if (!poll) ...[
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _body,
              maxLength: 2000,
              minLines: 3,
              maxLines: 8,
              decoration: InputDecoration(labelText: trs(_kind == PostKind.notice ? 'Notice text' : 'What do you want to say?')),
            ),
          ],
          if (poll) ...[
            for (var i = 0; i < _options.length; i++)
              Padding(
                padding: const EdgeInsets.only(top: JanSpace.sm),
                child: TextField(
                  controller: _options[i],
                  maxLength: 80,
                  decoration: InputDecoration(
                    labelText: trs('Option {0}').replaceAll('{0}', '${i + 1}'),
                    counterText: '',
                    suffixIcon: _options.length > 2
                        ? IconButton(
                            tooltip: trs('Remove option'),
                            onPressed: () => setState(() => _options.removeAt(i).dispose()),
                            icon: const Icon(Icons.close_rounded),
                          )
                        : null,
                  ),
                ),
              ),
            if (_options.length < 6)
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton.icon(
                  onPressed: () => setState(() => _options.add(TextEditingController())),
                  icon: const Icon(Icons.add_rounded),
                  label: const Text('Add option'),
                ),
              ),
            JanCard(
              onTap: _pickClose,
              semanticLabel: trs('Closes'),
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
              borderRadius: JanRadius.mdAll,
              child: Row(
                children: [
                  const Icon(Icons.event_rounded, color: JanColors.primary),
                  const SizedBox(width: JanSpace.sm),
                  const Text('Closes', style: TextStyle(color: JanColors.muted)),
                  const Spacer(),
                  Text('${_closes.day}/${_closes.month}, ${clockTime(_closes)}',
                      style: const TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                ],
              ),
            ),
          ],
          const SizedBox(height: JanSpace.sm),
          AiNote(
            icon: Icons.verified_user_outlined,
            background: JanColors.primaryLight,
            foreground: JanColors.primary,
            text: _kind == PostKind.notice
                ? 'Every member is told about a notice. It stays pinned until you unpin it.'
                : 'Checked for abuse and spam before it is shown. Your name and flat are shown with the post.',
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const SizedBox(height: JanSpace.lg),
          FilledButton(
            onPressed: _saving ? null : _save,
            child: Text(switch (_kind) { PostKind.poll => 'Post poll', PostKind.notice => 'Post notice', _ => 'Post' }),
          ),
        ],
      ),
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'community_api.dart';
import 'community_widgets.dart';

/// New post, poll, notice or event. Notices and events are only for the
/// Society Admin, who can also keep polls to themselves. Member posts are checked for abuse and spam.
class NewPostScreen extends StatefulWidget {
  final BoardSettings settings;

  /// What is chosen first; only the Society Admin starts with a notice.
  final String kind;
  const NewPostScreen({super.key, this.settings = const BoardSettings(), this.kind = PostKind.post});

  @override
  State<NewPostScreen> createState() => _NewPostScreenState();
}

class _NewPostScreenState extends State<NewPostScreen> {
  final _title = TextEditingController();
  final _body = TextEditingController();
  final _place = TextEditingController();
  final List<TextEditingController> _options = [TextEditingController(), TextEditingController()];
  late String _kind = widget.kind;
  late DateTime _closes = DateTime.now().add(const Duration(days: 3));
  DateTime? _eventAt;
  bool _saving = false;
  String? _error;

  bool get _admin => SocietySession.instance.isAdmin;

  @override
  void dispose() {
    for (final c in [_title, _body, _place, ..._options]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<DateTime?> _pick(DateTime initial, int days) async {
    final now = DateTime.now();
    final day = await showDatePicker(
      context: context,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(Duration(days: days)),
      initialDate: initial,
    );
    if (day == null || !mounted) return null;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(initial));
    return time == null ? null : DateTime(day.year, day.month, day.day, time.hour, time.minute);
  }

  Future<void> _pickClose() async {
    final time = await _pick(_closes, 30);
    if (time != null && mounted) setState(() => _closes = time);
  }

  Future<void> _pickEvent() async {
    final tomorrow = DateTime.now().add(const Duration(days: 1));
    final time = await _pick(_eventAt ?? DateTime(tomorrow.year, tomorrow.month, tomorrow.day, 18), 365);
    if (time != null && mounted) setState(() => _eventAt = time);
  }

  Future<void> _save() async {
    final poll = _kind == PostKind.poll;
    final event = _kind == PostKind.event;
    if (_kind != PostKind.post && _title.text.trim().isEmpty) {
      setState(() => _error = trs(poll ? 'Write the poll question' : 'Write a title'));
      return;
    }
    if (event && _eventAt == null) {
      setState(() => _error = trs('Choose the date and time'));
      return;
    }
    if (!poll && !event && _body.text.trim().isEmpty) {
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
        eventAt: event ? _eventAt : null,
        eventPlace: event ? _place.text : null,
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
    final kinds = [
      PostKind.post,
      if (_admin || widget.settings.residentPolls) PostKind.poll,
      if (_admin) ...PostKind.official,
    ];
    final event = _kind == PostKind.event;
    final poll = _kind == PostKind.poll;
    return JanPage(
      title: 'New post',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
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
              decoration: InputDecoration(labelText: trs(poll ? 'Question' : event ? 'Name of the event' : 'Title'), counterText: ''),
            ),
          if (event) ...[
            const SizedBox(height: JanSpace.sm),
            _TimeCard(label: 'Date and time', value: _eventAt == null ? trs('Choose') : eventTime(_eventAt!), onTap: _pickEvent),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _place,
              maxLength: 120,
              decoration: InputDecoration(labelText: trs('Place (optional)'), counterText: ''),
            ),
          ],
          if (!poll) ...[
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _body,
              maxLength: 2000,
              minLines: 3,
              maxLines: 8,
              decoration: InputDecoration(labelText: trs(switch (_kind) {
                PostKind.notice => 'Notice text',
                PostKind.event => 'About the event (optional)',
                _ => 'What do you want to say?',
              })),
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
            _TimeCard(label: 'Closes', value: eventTime(_closes), onTap: _pickClose),
          ],
          const SizedBox(height: JanSpace.sm),
          AiNote(
            icon: Icons.verified_user_outlined,
            background: JanColors.primaryLight,
            foreground: JanColors.primary,
            text: switch (_kind) {
              PostKind.notice => 'Every member is told about a notice. It stays pinned until you unpin it.',
              PostKind.event => 'Every member is told about an event and can say that they come.',
              _ when widget.settings.approveEveryPost && !_admin =>
                'The Society Admin approves every post before others see it. Your name and flat are shown with the post.',
              _ => 'Checked for abuse and spam before it is shown. Your name and flat are shown with the post.',
            },
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const SizedBox(height: JanSpace.lg),
          FilledButton(
            onPressed: _saving ? null : _save,
            child: Text(switch (_kind) { PostKind.poll => 'Post poll', PostKind.notice => 'Post notice', PostKind.event => 'Post event', _ => 'Post' }),
          ),
        ],
      ),
    );
  }
}

class _TimeCard extends StatelessWidget {
  final String label;
  final String value;
  final VoidCallback onTap;
  const _TimeCard({required this.label, required this.value, required this.onTap});

  @override
  Widget build(BuildContext context) => JanCard(
        onTap: onTap,
        semanticLabel: '${trs(label)}: $value',
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        borderRadius: JanRadius.mdAll,
        child: Row(
          children: [
            Icon(Icons.event_rounded, color: JanColors.primary),
            const SizedBox(width: JanSpace.sm),
            Expanded(child: Text(label, style: TextStyle(color: JanColors.muted))),
            Text(value, style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
          ],
        ),
      );
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/upload_file.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../admin/admin_api.dart';
import '../billing/billing_widgets.dart' show todayDate;
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import '../office/file_choice.dart';
import 'community_api.dart';
import 'community_widgets.dart';

/// Society Admin: a notice to everybody or only to the people it is for, now
/// or later, with a PDF or photo.
class NewNoticeScreen extends StatefulWidget {
  final Future<List<FlatInfo>> Function()? loadFlats;
  final Future<void> Function(NoticeDraft draft)? send;
  const NewNoticeScreen({super.key, this.loadFlats, this.send});

  @override
  State<NewNoticeScreen> createState() => _NewNoticeScreenState();
}

class _NewNoticeScreenState extends LivingState<NewNoticeScreen, List<FlatInfo>> {
  final _title = TextEditingController();
  final _body = TextEditingController();
  String _audience = NoticeAudience.all;
  final Set<String> _units = {};
  bool _urgent = false;
  DateTime? _sendAt;
  UploadFile? _file;

  @override
  String get title => 'New notice';

  @override
  Future<List<FlatInfo>> load() => widget.loadFlats?.call() ?? AdminApi.instance.flats();

  @override
  void dispose() {
    _title.dispose();
    _body.dispose();
    super.dispose();
  }

  Future<void> _later(bool on) async {
    if (!on) {
      setState(() => _sendAt = null);
      return;
    }
    final start = DateTime.now().add(const Duration(days: 1));
    final day = await showDatePicker(
        context: context,
        firstDate: todayDate(),
        lastDate: todayDate().add(const Duration(days: 89)),
        initialDate: start);
    if (day == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: const TimeOfDay(hour: 18, minute: 0));
    if (time == null || !mounted) return;
    setState(() => _sendAt = DateTime(day.year, day.month, day.day, time.hour, time.minute));
  }

  Future<void> _send() async {
    final problem = _title.text.trim().isEmpty || _body.text.trim().isEmpty
        ? 'A notice needs a title and text'
        : _audience == NoticeAudience.units && _units.isEmpty
            ? 'Choose at least one flat'
            : _sendAt != null && _sendAt!.isBefore(DateTime.now())
                ? 'This time is over. Choose a later one'
                : null;
    if (problem != null) {
      setState(() => error = trs(problem));
      return;
    }
    final navigator = Navigator.of(context);
    final draft = NoticeDraft(
        title: _title.text.trim(),
        body: _body.text.trim(),
        audience: _audience,
        unitIds: _audience == NoticeAudience.units ? _units.toList() : const [],
        urgent: _urgent,
        sendAt: _sendAt,
        file: _file);
    final sent = await run(() => (widget.send ?? CommunityApi.instance.sendNotice)(draft),
        _sendAt == null ? 'Notice sent' : 'Saved. It is sent at the chosen time.');
    if (sent && navigator.mounted) navigator.pop(true);
  }

  @override
  List<Widget> rows(List<FlatInfo> data) {
    final blocks = {for (final f in data) if (f.blockName != null) f.blockName!}.toList()..sort();
    const gap = SizedBox(height: JanSpace.sm);
    return [
      Text('Who gets it?', style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
      const SizedBox(height: JanSpace.xs),
      Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          for (final a in NoticeAudience.choices)
            HelpdeskFilterChip(
                label: NoticeAudience.label(a), selected: _audience == a, onTap: () => setState(() => _audience = a)),
        ],
      ),
      if (_audience == NoticeAudience.units) ...[
        gap,
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final b in blocks)
              ActionChip(
                label: Text(trs('Add all of {0}').replaceAll('{0}', b)),
                onPressed: () =>
                    setState(() => _units.addAll([for (final f in data) if (f.blockName == b) f.unitId])),
              ),
          ],
        ),
        const SizedBox(height: JanSpace.xs),
        Text(trs('{0} chosen').replaceAll('{0}', '${_units.length}'),
            style: const TextStyle(fontWeight: FontWeight.w700)),
        const SizedBox(height: JanSpace.xs),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            for (final f in data)
              FilterChip(
                label: Text(f.label),
                selected: _units.contains(f.unitId),
                onSelected: (on) => setState(() => on ? _units.add(f.unitId) : _units.remove(f.unitId)),
              ),
          ],
        ),
      ],
      gap,
      TextField(controller: _title, maxLength: 140, decoration: InputDecoration(labelText: trs('Title'))),
      TextField(
          controller: _body,
          minLines: 3,
          maxLines: 8,
          maxLength: 2000,
          decoration: InputDecoration(labelText: trs('Notice text'))),
      FileChoice(file: _file, onChanged: (f) => setState(() => _file = f)),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _urgent,
        onChanged: (v) => setState(() => _urgent = v),
        title: const Text('Urgent'),
        subtitle: const Text('The message starts with URGENT and the notice is red. For water, fire, lift.'),
      ),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _sendAt != null,
        onChanged: _later,
        title: const Text('Send later'),
        subtitle: _sendAt == null ? null : Text(eventTime(_sendAt!)),
      ),
      gap,
      FilledButton.icon(
          onPressed: busy ? null : _send,
          icon: const Icon(Icons.campaign_outlined),
          label: Text(_sendAt == null ? 'Send notice' : 'Save')),
      const SizedBox(height: JanSpace.xs),
      Text('Only the people you choose can read it. You see how many opened it and can remind the rest.',
          style: TextStyle(fontSize: 13, color: JanColors.muted)),
    ];
  }
}

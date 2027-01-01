import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart';
import '../community/community_widgets.dart' show eventTime;
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'office_api.dart';

/// Meetings with what is to be decided, voting and the minutes. One vote for
/// each flat, by its owner; numbers are shown only after the voting.
class MeetingsScreen extends StatefulWidget {
  final Future<List<Meeting>> Function()? loadAll;
  final bool? admin;
  const MeetingsScreen({super.key, this.loadAll, this.admin});

  @override
  State<MeetingsScreen> createState() => _MeetingsScreenState();
}

class _MeetingsScreenState extends LivingState<MeetingsScreen, List<Meeting>> {
  bool get _admin => widget.admin ?? SocietySession.instance.isAdmin;

  @override
  String get title => 'Meetings';

  @override
  Future<List<Meeting>> load() => widget.loadAll?.call() ?? OfficeApi.instance.meetings();

  Future<void> _form([Meeting? m]) async {
    final saved =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => MeetingFormScreen(meeting: m)));
    if (saved == true && mounted) reload();
  }

  Future<void> _openVoting(Meeting m) async {
    var days = 3;
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Open the voting',
        action: 'Open now',
        fields: (context, refresh) => [
          Text('The owners are told at once. The end cannot be changed later, and nobody sees the numbers before it.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final d in const [0, 1, 3, 7, 14])
                ChoiceChip(
                  label: Text(switch (d) {
                    0 => trs('1 hour'),
                    1 => trs('1 day'),
                    _ => trs('{0} days').replaceAll('{0}', '$d'),
                  }),
                  selected: days == d,
                  onSelected: (_) => refresh(() => days = d),
                ),
            ],
          ),
        ],
        onDone: () async {
          await OfficeApi.instance
              .openVoting(m.meetingId, DateTime.now().add(days == 0 ? const Duration(hours: 1) : Duration(days: days)));
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _minutes(Meeting m) async {
    final text = TextEditingController(text: m.minutes);
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Minutes',
        action: 'Save',
        fields: (context, refresh) => [
          Text('All residents can read them.', style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: text,
              minLines: 5,
              maxLines: 12,
              maxLength: 10000,
              decoration: InputDecoration(labelText: trs('What was said and decided'))),
        ],
        onDone: () async {
          if (text.text.trim().isEmpty) return 'Write the minutes';
          await OfficeApi.instance.saveMinutes(m.meetingId, text.text.trim());
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _cancel(Meeting m) async {
    final yes = await confirmAction(context,
        title: 'Cancel the meeting?', message: 'All residents are told.', action: 'Cancel the meeting');
    if (yes && mounted) await run(() => OfficeApi.instance.cancelMeeting(m.meetingId), 'Meeting cancelled');
  }

  List<Widget> _item(Meeting m, int number, MeetingItem i) {
    final voters = m.mine.where((f) => f.mayVote).toList();
    return [
      const SizedBox(height: JanSpace.xs),
      Text('$number. ${i.text}', style: const TextStyle(fontWeight: FontWeight.w700)),
      if (m.votingOver)
        Text(
            trs('Yes {0}, no {1}, no opinion {2}')
                .replaceAll('{0}', '${i.yes ?? 0}')
                .replaceAll('{1}', '${i.no ?? 0}')
                .replaceAll('{2}', '${i.abstain ?? 0}'),
            style: TextStyle(color: JanColors.teal, fontWeight: FontWeight.w700)),
      if (m.votingOpen) ...[
        Text(trs('{0} of {1} flats voted').replaceAll('{0}', '${i.votes}').replaceAll('{1}', '${m.flats}'),
            style: TextStyle(fontSize: 13, color: JanColors.muted)),
        for (final f in voters)
          Padding(
            padding: const EdgeInsets.only(top: JanSpace.xs),
            child: Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                if (voters.length > 1) Text(f.unitLabel, style: const TextStyle(fontWeight: FontWeight.w700)),
                for (final c in VoteChoice.all)
                  ChoiceChip(
                    label: Text(VoteChoice.label(c)),
                    selected: i.mine[f.unitId] == c,
                    onSelected: busy
                        ? null
                        : (_) => run(() => OfficeApi.instance.vote(m.meetingId, i.itemId, f.unitId, c), 'Vote saved'),
                  ),
              ],
            ),
          ),
      ],
    ];
  }

  Widget _card(Meeting m) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.sm),
        child: JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(m.title, style: TextStyle(fontSize: 17, fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text([if (m.meetsAt != null) eventTime(m.meetsAt!), m.place].join('  |  ')),
              if (m.cancelled)
                Text('Cancelled', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.error))
              else ...[
                Text(
                    trs(m.started ? '{0} flats wanted to come' : '{0} flats are coming')
                        .replaceAll('{0}', '${m.flatsComing}'),
                    style: TextStyle(color: JanColors.muted)),
                if (m.details != null) ...[const SizedBox(height: JanSpace.xs), Text(m.details!)],
                if (!m.started && m.mine.isNotEmpty)
                  Wrap(
                    spacing: JanSpace.xs,
                    runSpacing: JanSpace.xs,
                    children: [
                      for (final f in m.mine)
                        FilterChip(
                          label: Text(m.mine.length == 1
                              ? trs('We are coming')
                              : trs('{0} is coming').replaceAll('{0}', f.unitLabel)),
                          selected: f.coming,
                          onSelected: busy
                              ? null
                              : (on) =>
                                  run(() => OfficeApi.instance.comingTo(m.meetingId, f.unitId, on), 'Saved'),
                        ),
                    ],
                  ),
                if (m.items.isNotEmpty) ...[
                  const Divider(),
                  Text(
                      m.votingOpen
                          ? trs('To decide. Voting until {0}').replaceAll('{0}', eventTime(m.votingUntil!))
                          : m.votingOver
                              ? trs('Result')
                              : trs('To decide'),
                      style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
                  for (final (n, i) in m.items.indexed) ..._item(m, n + 1, i),
                  const SizedBox(height: JanSpace.xs),
                  Text('One vote for each flat, by its owner. Only numbers are shown, never who voted what.',
                      style: TextStyle(fontSize: 13, color: JanColors.muted)),
                ],
                if (m.minutes != null) ...[
                  const Divider(),
                  Text('Minutes', style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
                  Text(m.minutes!),
                ],
                if (m.canChange)
                  Wrap(
                    spacing: JanSpace.xs,
                    runSpacing: JanSpace.xs,
                    children: [
                      if (m.items.isNotEmpty && m.voting == 'NONE')
                        FilledButton(
                            onPressed: busy ? null : () => _openVoting(m), child: const Text('Open the voting')),
                      if (m.started)
                        OutlinedButton(
                            onPressed: busy ? null : () => _minutes(m),
                            child: Text(m.minutes == null ? 'Write the minutes' : 'Change the minutes')),
                      if (!m.started) ...[
                        TextButton(onPressed: busy ? null : () => _form(m), child: const Text('Change')),
                        TextButton(
                            onPressed: busy ? null : () => _cancel(m),
                            child: Text('Cancel the meeting', style: TextStyle(color: JanColors.error))),
                      ],
                    ],
                  ),
              ],
            ],
          ),
        ),
      );

  @override
  Widget? fab(List<Meeting> data) => _admin
      ? FloatingActionButton.extended(
          onPressed: _form, icon: const Icon(Icons.add_rounded), label: const Text('New meeting'))
      : null;

  @override
  List<Widget> rows(List<Meeting> data) => [
        if (data.isEmpty) Text('No meeting yet.', style: TextStyle(color: JanColors.muted)),
        for (final m in data) _card(m),
      ];
}

class MeetingFormScreen extends StatefulWidget {
  final Meeting? meeting;
  const MeetingFormScreen({super.key, this.meeting});

  @override
  State<MeetingFormScreen> createState() => _MeetingFormScreenState();
}

class _MeetingFormScreenState extends LivingState<MeetingFormScreen, bool> {
  late final Meeting? _old = widget.meeting;
  late final _title = TextEditingController(text: _old?.title);
  late final _place = TextEditingController(text: _old?.place);
  late final _details = TextEditingController(text: _old?.details);
  late final List<TextEditingController> _items = [
    for (final i in _old?.items ?? const <MeetingItem>[]) TextEditingController(text: i.text),
  ];
  late DateTime? _at = _old?.meetsAt;

  @override
  String get title => _old == null ? 'New meeting' : 'Change the meeting';

  @override
  Future<bool> load() async => true;

  @override
  void dispose() {
    for (final c in [_title, _place, _details, ..._items]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _pick() async {
    final start = _at ?? todayDate().add(const Duration(days: 7, hours: 11));
    final day = await showDatePicker(
        context: context,
        firstDate: todayDate(),
        lastDate: todayDate().add(const Duration(days: 364)),
        initialDate: start);
    if (day == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(start));
    if (time == null || !mounted) return;
    setState(() => _at = DateTime(day.year, day.month, day.day, time.hour, time.minute));
  }

  Future<void> _save() async {
    final problem = _title.text.trim().isEmpty || _place.text.trim().isEmpty
        ? 'Write the title and the place'
        : _at == null
            ? 'Choose the date and time'
            : null;
    if (problem != null) {
      setState(() => error = trs(problem));
      return;
    }
    final navigator = Navigator.of(context);
    final items = [for (final c in _items) c.text.trim()].where((t) => t.isNotEmpty).toList();
    final saved = await run(
        () => OfficeApi.instance.saveMeeting(
            _old?.meetingId, _title.text.trim(), _at!, _place.text.trim(), _details.text.trim(), items),
        'Saved. The residents are told.');
    if (saved && navigator.mounted) navigator.pop(true);
  }

  @override
  List<Widget> rows(bool data) {
    final fixed = _old != null && _old.voting != 'NONE';
    return [
      TextField(
          controller: _title,
          maxLength: 100,
          decoration: InputDecoration(labelText: trs('Title'), hintText: trs('Example: Yearly meeting'))),
      OutlinedButton.icon(
          onPressed: _pick,
          icon: const Icon(Icons.event_rounded),
          label: Text(_at == null ? trs('Date and time') : eventTime(_at!))),
      const SizedBox(height: JanSpace.sm),
      TextField(controller: _place, maxLength: 120, decoration: InputDecoration(labelText: trs('Place'))),
      TextField(
          controller: _details,
          minLines: 2,
          maxLines: 6,
          maxLength: 1000,
          decoration: InputDecoration(labelText: trs('More about it (optional)'))),
      const JanSectionHeader(title: 'To decide'),
      Text(
          fixed
              ? 'The voting has started, so this cannot be changed.'
              : 'Write each thing so that it can be answered with yes or no.',
          style: TextStyle(color: JanColors.muted)),
      for (final (n, c) in _items.indexed)
        Padding(
          padding: const EdgeInsets.only(top: JanSpace.sm),
          child: TextField(
            controller: c,
            enabled: !fixed,
            maxLength: 200,
            decoration: InputDecoration(
              labelText: '${n + 1}',
              hintText: trs('Example: Paint the towers this year?'),
              counterText: '',
              suffixIcon: fixed
                  ? null
                  : IconButton(
                      tooltip: trs('Remove'),
                      onPressed: () => setState(() => _items.removeAt(n).dispose()),
                      icon: const Icon(Icons.close_rounded)),
            ),
          ),
        ),
      if (!fixed && _items.length < 15)
        Align(
          alignment: Alignment.centerLeft,
          child: TextButton.icon(
              onPressed: () => setState(() => _items.add(TextEditingController())),
              icon: const Icon(Icons.add_rounded),
              label: const Text('Add a thing to decide')),
        ),
      const SizedBox(height: JanSpace.sm),
      FilledButton(onPressed: busy ? null : _save, child: const Text('Save and tell everybody')),
    ];
  }
}

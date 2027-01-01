import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart' show openExternal;
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'office_api.dart';

/// Lifts, pumps, fire extinguishers, insurance: what is due when. The Society
/// Admin changes it, the Treasurer and the committee read it.
class MachinesScreen extends StatefulWidget {
  final Future<Machines> Function()? loadAll;
  const MachinesScreen({super.key, this.loadAll});

  @override
  State<MachinesScreen> createState() => _MachinesScreenState();
}

class _MachinesScreenState extends LivingState<MachinesScreen, Machines> {
  String? _open;

  @override
  String get title => 'Machines and services';

  @override
  Future<Machines> load() => widget.loadAll?.call() ?? OfficeApi.instance.machines();

  Future<void> _form([Machine? m]) async {
    final saved =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => MachineFormScreen(machine: m)));
    if (saved == true && mounted) reload();
  }

  Future<void> _service(Machine m) async {
    final done = await showDialog<bool>(context: context, builder: (_) => ServiceDoneDialog(machine: m));
    if (done == true && mounted) reload();
  }

  Future<void> _stop(Machine m) async {
    final done = await askReason(
      context,
      title: 'It is not working?',
      message: m.blockName == null
          ? 'All residents and the maintenance team are told at once, with your reason.'
          : trs('The flats of {0} and the maintenance team are told at once, with your reason.')
              .replaceAll('{0}', m.blockName!),
      action: 'Tell them',
      run: (reason) => OfficeApi.instance.stopMachine(m.machineId, true, reason),
    );
    if (done && mounted) reload();
  }

  Future<void> _remove(Machine m) async {
    final yes = await confirmAction(context,
        title: 'Remove this?', message: 'It leaves the list and no reminder comes any more.', action: 'Remove');
    if (yes && mounted) await run(() => OfficeApi.instance.removeMachine(m.machineId), 'Removed');
  }

  static (String, Color, Color) _state(Machine m) => switch (m.state) {
        Machine.stopped => ('Not working', JanColors.error, JanColors.errorLight),
        Machine.late => ('Late', JanColors.error, JanColors.errorLight),
        Machine.soon => ('Soon', JanColors.amberDark, JanColors.amberLight),
        Machine.fine => ('Fine', JanColors.teal, JanColors.tealLight),
        _ => ('No day', JanColors.muted, JanColors.surfaceAlt),
      };

  Widget _card(Machine m, bool canChange) {
    final (label, color, background) = _state(m);
    final open = _open == m.machineId;
    final paper = MachineKind.isPaper(m.kind);
    void toggle() => setState(() => _open = open ? null : m.machineId);
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            InkWell(
              onTap: toggle,
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(m.blockName == null ? m.name : '${m.name}, ${m.blockName}',
                            style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
                        Text(
                            [
                              trs(MachineKind.label(m.kind)),
                              if (m.nextOn != null)
                                trs(paper ? 'Ends {0}' : 'Service due {0}').replaceAll('{0}', dayLabel(m.nextOn)),
                            ].join('  |  '),
                            style: TextStyle(fontSize: 13, color: JanColors.muted)),
                        if (m.stoppedWhy != null)
                          Text(m.stoppedWhy!, style: TextStyle(fontSize: 13, color: JanColors.error)),
                      ],
                    ),
                  ),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                    decoration: BoxDecoration(color: background, borderRadius: BorderRadius.circular(8)),
                    child: Text(label, style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: color)),
                  ),
                  Icon(open ? Icons.expand_less_rounded : Icons.expand_more_rounded, color: JanColors.muted),
                ],
              ),
            ),
            if (open) ...[
              const Divider(),
              if (m.company != null) AmountLine('Company', m.company!),
              if (m.contractEndsOn != null) AmountLine('Contract ends', dayLabel(m.contractEndsOn)),
              if (m.contractCost != null) AmountLine('Contract for a year', rupees(m.contractCost!)),
              if (m.everyMonths != null)
                AmountLine('Service every', trs('{0} months').replaceAll('{0}', '${m.everyMonths}')),
              if (m.note != null) Text(m.note!, style: TextStyle(color: JanColors.muted)),
              for (final s in m.services)
                AmountLine([dayLabel(s.doneOn), if (s.note != null) s.note!].join(', '),
                    s.cost == null ? trs('Done') : rupees(s.cost!)),
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  if (m.phone != null)
                    OutlinedButton.icon(
                        onPressed: () => openExternal(Uri(scheme: 'tel', path: m.phone)),
                        icon: const Icon(Icons.phone_outlined),
                        label: const Text('Call')),
                  if (canChange) ...[
                    FilledButton(
                        onPressed: busy ? null : () => _service(m),
                        child: Text(paper ? 'Renewed' : 'Service done')),
                    if (!paper)
                      m.isStopped
                          ? OutlinedButton(
                              onPressed: busy
                                  ? null
                                  : () => run(() => OfficeApi.instance.stopMachine(m.machineId, false),
                                      'Saved. The flats are told.'),
                              child: const Text('It works again'))
                          : OutlinedButton(
                              onPressed: busy ? null : () => _stop(m),
                              child: Text('Not working', style: TextStyle(color: JanColors.error))),
                    TextButton(onPressed: busy ? null : () => _form(m), child: const Text('Change')),
                    TextButton(
                        onPressed: busy ? null : () => _remove(m),
                        child: Text('Remove', style: TextStyle(color: JanColors.error))),
                  ],
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }

  @override
  Widget? fab(Machines data) => data.canChange
      ? FloatingActionButton.extended(
          onPressed: _form, icon: const Icon(Icons.add_rounded), label: const Text('Add a machine'))
      : null;

  @override
  List<Widget> rows(Machines data) => [
        if (data.all.isEmpty)
          Text('Nothing here yet. Add the lift, the water tank, fire extinguishers, the insurance: you are reminded in time.',
              style: TextStyle(color: JanColors.muted)),
        for (final m in data.all) _card(m, data.canChange),
        if (data.all.isNotEmpty)
          Text('The Society Admin is reminded 7 days before a service and 30 days before a contract ends.',
              style: TextStyle(fontSize: 13, color: JanColors.muted)),
      ];
}

/// The service was done: day, cost and the next day.
class ServiceDoneDialog extends StatefulWidget {
  final Machine machine;
  const ServiceDoneDialog({super.key, required this.machine});

  @override
  State<ServiceDoneDialog> createState() => _ServiceDoneDialogState();
}

class _ServiceDoneDialogState extends State<ServiceDoneDialog> {
  final _cost = TextEditingController();
  final _note = TextEditingController();
  DateTime _day = todayDate();
  late DateTime _next = _after(_day);
  late bool _hasNext = widget.machine.everyMonths != null || MachineKind.isPaper(widget.machine.kind);
  bool _expense = true;

  /// The same day so many months later, or the last day of a shorter month.
  DateTime _after(DateTime day) {
    final months = widget.machine.everyMonths ?? 12;
    final next = DateTime(day.year, day.month + months, day.day);
    return next.day == day.day ? next : DateTime(day.year, day.month + months + 1, 0);
  }

  @override
  void dispose() {
    _cost.dispose();
    _note.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => FormDialog(
        title: widget.machine.name,
        action: 'Save',
        fields: (context, refresh) => [
          DayField(
            label: 'Done on',
            value: _day,
            first: todayDate().subtract(const Duration(days: 365)),
            last: todayDate(),
            onChanged: (d) => refresh(() {
              _day = d;
              _next = _after(d);
            }),
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: _cost,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            onChanged: (_) => refresh(() {}),
            decoration: InputDecoration(labelText: trs('Cost (optional)'), prefixText: '₹ '),
          ),
          if (_cost.text.isNotEmpty)
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              value: _expense,
              onChanged: (v) => refresh(() => _expense = v == true),
              title: const Text('Add it to the expenses too'),
            ),
          const SizedBox(height: JanSpace.sm),
          TextField(controller: _note, maxLength: 200, decoration: InputDecoration(labelText: trs('Note (optional)'))),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _hasNext,
            onChanged: (v) => refresh(() => _hasNext = v),
            title: const Text('Remind me of the next one'),
          ),
          if (_hasNext)
            DayField(
              label: 'Next on',
              value: _next,
              first: todayDate(),
              last: todayDate().add(const Duration(days: 3650)),
              onChanged: (d) => refresh(() => _next = d),
            ),
        ],
        onDone: () async {
          final cost = int.tryParse(_cost.text);
          await OfficeApi.instance.serviceDone(widget.machine.machineId, _day,
              note: _note.text.trim().isEmpty ? null : _note.text.trim(),
              cost: cost,
              nextOn: _hasNext ? _next : null,
              addExpense: cost != null && _expense);
          return null;
        },
      );
}

/// Add or change a machine, a service or a paper that ends.
class MachineFormScreen extends StatefulWidget {
  final Machine? machine;
  final Future<List<BlockInfo>> Function()? loadBlocks;
  final Future<void> Function(Machine machine)? save;
  const MachineFormScreen({super.key, this.machine, this.loadBlocks, this.save});

  @override
  State<MachineFormScreen> createState() => _MachineFormScreenState();
}

class _MachineFormScreenState extends LivingState<MachineFormScreen, List<BlockInfo>> {
  late final Machine? _old = widget.machine;
  late String _kind = _old?.kind ?? 'LIFT';
  late final _name = TextEditingController(text: _old?.name);
  late final _every = TextEditingController(text: _old?.everyMonths?.toString());
  late final _company = TextEditingController(text: _old?.company);
  late final _phone = TextEditingController(text: _old?.phone);
  late final _cost = TextEditingController(text: _old?.contractCost?.toString());
  late final _note = TextEditingController(text: _old?.note);
  late String? _block = _old?.blockId;
  late DateTime? _next = _old?.nextOn;
  late DateTime? _ends = _old?.contractEndsOn;

  @override
  String get title => _old == null ? 'Add a machine' : 'Change';

  @override
  Future<List<BlockInfo>> load() => widget.loadBlocks?.call() ?? SocietyApi.instance.blocks();

  @override
  void dispose() {
    for (final c in [_name, _every, _company, _phone, _cost, _note]) {
      c.dispose();
    }
    super.dispose();
  }

  static String? _text(TextEditingController c) => c.text.trim().isEmpty ? null : c.text.trim();

  Future<void> _save() async {
    if (_name.text.trim().isEmpty) {
      setState(() => error = trs('Write a name'));
      return;
    }
    final navigator = Navigator.of(context);
    final saved = await run(
        () => (widget.save ?? OfficeApi.instance.saveMachine)(Machine(
              machineId: _old?.machineId ?? '',
              name: _name.text.trim(),
              kind: _kind,
              blockId: _block,
              nextOn: _next,
              everyMonths: int.tryParse(_every.text),
              company: _text(_company),
              phone: _text(_phone),
              contractEndsOn: _ends,
              contractCost: int.tryParse(_cost.text),
              note: _text(_note),
            )),
        'Saved');
    if (saved && navigator.mounted) navigator.pop(true);
  }

  Widget _day(String label, DateTime? value, ValueChanged<DateTime?> onChanged) => Row(
        children: [
          Expanded(
            child: value == null
                ? OutlinedButton.icon(
                    onPressed: () => onChanged(todayDate().add(const Duration(days: 30))),
                    icon: const Icon(Icons.event_rounded),
                    label: Text(label))
                : DayField(
                    label: label,
                    value: value,
                    first: value.isBefore(todayDate()) ? value : todayDate(),
                    last: todayDate().add(const Duration(days: 3650)),
                    onChanged: onChanged),
          ),
          if (value != null)
            IconButton(
                tooltip: trs('Remove the day'), onPressed: () => onChanged(null), icon: const Icon(Icons.close_rounded)),
        ],
      );

  @override
  List<Widget> rows(List<BlockInfo> data) {
    final paper = MachineKind.isPaper(_kind);
    const gap = SizedBox(height: JanSpace.sm);
    return [
      DropdownButtonFormField<String>(
        initialValue: _kind,
        isExpanded: true,
        decoration: InputDecoration(labelText: trs('What is it?')),
        items: [for (final k in MachineKind.all) DropdownMenuItem(value: k, child: Text(MachineKind.label(k)))],
        onChanged: (k) => setState(() => _kind = k ?? _kind),
      ),
      gap,
      TextField(
          controller: _name,
          maxLength: 60,
          decoration: InputDecoration(labelText: trs('Name'), hintText: trs('Example: Lift, left side'))),
      if (!paper && data.isNotEmpty) ...[
        DropdownButtonFormField<String?>(
          initialValue: data.any((b) => b.blockId == _block) ? _block : null,
          isExpanded: true,
          decoration: InputDecoration(labelText: trs('Where?')),
          items: [
            const DropdownMenuItem(value: null, child: Text('Whole society')),
            for (final b in data) DropdownMenuItem(value: b.blockId, child: Text(b.name)),
          ],
          onChanged: (b) => setState(() => _block = b),
        ),
        gap,
      ],
      _day(paper ? 'Ends on' : 'Next service on', _next, (d) => setState(() => _next = d)),
      if (!paper) ...[
        gap,
        TextField(
            controller: _every,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(labelText: trs('Service every how many months? (optional)'))),
      ],
      const JanSectionHeader(title: 'Company'),
      TextField(
          controller: _company, maxLength: 80, decoration: InputDecoration(labelText: trs('Company (optional)'))),
      TextField(
          controller: _phone,
          maxLength: 15,
          keyboardType: TextInputType.phone,
          decoration: InputDecoration(labelText: trs('Phone (optional)'))),
      if (!paper) ...[
        _day('Contract ends on', _ends, (d) => setState(() => _ends = d)),
        gap,
      ],
      TextField(
          controller: _cost,
          keyboardType: TextInputType.number,
          inputFormatters: rupeeInput,
          decoration: InputDecoration(labelText: trs('Cost of a year (optional)'), prefixText: '₹ ')),
      gap,
      TextField(controller: _note, maxLength: 300, decoration: InputDecoration(labelText: trs('Note (optional)'))),
      gap,
      FilledButton(onPressed: busy ? null : _save, child: const Text('Save')),
    ];
  }
}

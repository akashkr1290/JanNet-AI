import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../household/household_api.dart';
import '../society_api.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// Moving in or out. Owner, co-owner and tenant ask for a day; the Society
/// Admin sees every request here and decides.
class MovesScreen extends StatefulWidget {
  final Future<(List<Home>, List<MoveRequest>)> Function()? loadAll;
  const MovesScreen({super.key, this.loadAll});

  @override
  State<MovesScreen> createState() => _MovesScreenState();
}

class _MovesScreenState extends LivingState<MovesScreen, (List<Home>, List<MoveRequest>)> {
  @override
  String get title => 'Moving in or out';

  @override
  Future<(List<Home>, List<MoveRequest>)> load() async {
    final (homes, moves) =
        await (widget.loadAll?.call() ?? (HouseholdApi.instance.mine(), LivingApi.instance.moves()).wait);
    return (homes.where((h) => h.role != SocietyRole.family).toList(), moves);
  }

  Future<void> _ask(List<Home> homes) async {
    final plate = TextEditingController();
    final note = TextEditingController();
    final today = todayDate();
    var unitId = homes.first.unitId;
    var out = homes.first.tenantSide;
    var day = today.add(const Duration(days: 1));
    var part = MoveRequest.parts.first;
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Moving in or out',
        action: 'Send request',
        fields: (context, refresh) => [
          FlatChoice(homes: homes, unitId: unitId, onChanged: (id) => refresh(() => unitId = id)),
          SegmentedButton<bool>(
            showSelectedIcon: false,
            segments: const [
              ButtonSegment(value: false, label: Text('Moving in')),
              ButtonSegment(value: true, label: Text('Moving out')),
            ],
            selected: {out},
            onSelectionChanged: (s) => refresh(() => out = s.first),
          ),
          const SizedBox(height: JanSpace.sm),
          DayField(
            label: 'Day',
            value: day,
            first: today,
            last: today.add(const Duration(days: 60)),
            onChanged: (d) => refresh(() => day = d),
          ),
          const SizedBox(height: JanSpace.sm),
          DropdownButtonFormField<String>(
            initialValue: part,
            isExpanded: true,
            decoration: InputDecoration(labelText: trs('Time of day')),
            items: [
              for (final p in MoveRequest.parts)
                DropdownMenuItem(value: p, child: Text(MoveRequest.partLabel(p))),
            ],
            onChanged: (p) => part = p ?? part,
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: plate,
            textCapitalization: TextCapitalization.characters,
            decoration: InputDecoration(labelText: trs('Vehicle number (optional)'), hintText: 'UP 32 AB 1234'),
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: note,
              maxLength: 200,
              decoration: InputDecoration(labelText: trs('Note (optional)'), counterText: '')),
        ],
        onDone: () async {
          await LivingApi.instance.askMove(
              unitId: unitId, out: out, day: day, dayPart: part, vehiclePlate: plate.text, note: note.text);
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _refuse(MoveRequest m) async {
    final done = await askReason(
      context,
      title: 'Do not approve?',
      message: 'The person sees the reason.',
      action: 'Do not approve',
      run: (reason) => LivingApi.instance.decideMove(m.moveId, false, reason),
    );
    if (done && mounted) reload();
  }

  @override
  Widget? fab((List<Home>, List<MoveRequest>) data) => data.$1.isEmpty
      ? null
      : FloatingActionButton.extended(
          onPressed: () => _ask(data.$1), icon: const Icon(Icons.add_rounded), label: const Text('New request'));

  @override
  List<Widget> rows((List<Home>, List<MoveRequest>) data) => [
        if (data.$2.isEmpty)
          Text('No requests. Ask before you move, so the guard lets the vehicle in.',
              style: TextStyle(color: JanColors.muted)),
        for (final m in data.$2) MoveCard(move: m, actions: [
          if (m.canCancel)
            TextButton(
                onPressed: busy ? null : () => run(() => LivingApi.instance.cancelMove(m.moveId), 'Request cancelled'),
                child: const Text('Cancel request')),
          if (m.canDecide) ...[
            FilledButton(
                onPressed: busy ? null : () => run(() => LivingApi.instance.decideMove(m.moveId, true), 'Request approved'),
                child: const Text('Approve')),
            OutlinedButton(
                style: OutlinedButton.styleFrom(foregroundColor: JanColors.error),
                onPressed: busy ? null : () => _refuse(m),
                child: const Text('Do not approve')),
          ],
        ]),
      ];
}

/// One move, also on the guard's desk.
class MoveCard extends StatelessWidget {
  final MoveRequest move;
  final List<Widget> actions;
  const MoveCard({super.key, required this.move, this.actions = const []});

  @override
  Widget build(BuildContext context) {
    final m = move;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Icon(Icons.local_shipping_outlined, color: JanColors.primary),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Text('${trs(m.title)}  |  ${m.unitLabel}',
                      style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                ),
              ],
            ),
            Text(m.statusLabel,
                style: TextStyle(
                    fontWeight: FontWeight.w700,
                    color: m.status == 'APPROVED'
                        ? JanColors.teal
                        : m.status == 'WAITING'
                            ? JanColors.amberDark
                            : JanColors.muted)),
            Text(
                [
                  dayLabel(m.moveOn),
                  trs(MoveRequest.partLabel(m.dayPart)),
                  if (m.vehiclePlate != null) m.vehiclePlate!,
                  m.createdByName,
                ].join('  |  '),
                style: TextStyle(color: JanColors.muted)),
            if (m.note != null) Text(m.note!, style: TextStyle(color: JanColors.muted)),
            if (m.decisionNote != null)
              Text('${trs('Society Admin')}: ${m.decisionNote}', style: TextStyle(color: JanColors.ink)),
            if (actions.isNotEmpty) ...[
              const SizedBox(height: JanSpace.xs),
              Wrap(spacing: JanSpace.xs, runSpacing: JanSpace.xs, children: actions),
            ],
          ],
        ),
      ),
    );
  }
}

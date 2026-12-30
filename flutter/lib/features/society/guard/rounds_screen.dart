import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'guard_api.dart';
import 'reports_screen.dart';

/// Rounds of the guards: which places were passed and when. The Society Admin
/// also adds the places here and prints their QR codes.
class RoundsScreen extends StatefulWidget {
  final Future<(List<RoundPlace>, List<GuardRound>)> Function()? loadAll;
  const RoundsScreen({super.key, this.loadAll});

  @override
  State<RoundsScreen> createState() => _RoundsScreenState();
}

class _RoundsScreenState extends LivingState<RoundsScreen, (List<RoundPlace>, List<GuardRound>)> {
  bool get _admin => SocietySession.instance.isAdmin;

  @override
  String get title => 'Rounds';

  @override
  Future<(List<RoundPlace>, List<GuardRound>)> load() =>
      widget.loadAll?.call() ?? (GuardApi.instance.places(), GuardApi.instance.rounds()).wait;

  Future<void> _add() async {
    final name = TextEditingController();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Add a place',
        action: 'Add',
        fields: (context, refresh) => [
          TextField(
              controller: name,
              maxLength: 60,
              decoration: InputDecoration(
                  labelText: trs('Name'), hintText: trs('For example back gate or pump room'), counterText: '')),
        ],
        onDone: () async {
          if (name.text.trim().length < 2) return 'Enter the name';
          await GuardApi.instance.addPlace(name.text.trim());
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _remove(RoundPlace p) async {
    final yes = await confirmAction(context,
        title: trs('Remove {0}?').replaceAll('{0}', p.name),
        message: 'Its QR code stops working. Rounds of before stay.',
        action: 'Remove');
    if (yes) await run(() => GuardApi.instance.removePlace(p.pointId), 'Removed');
  }

  Future<void> _print() async {
    final messenger = ScaffoldMessenger.of(context);
    await run(() async {
      if (!await openExternal(Uri.parse(await GuardApi.instance.sheetUrl()))) {
        messenger.showSnackBar(const SnackBar(content: Text('Could not open the page. Try again.')));
      }
    }, 'Print the page from your browser');
  }

  @override
  List<Widget> rows((List<RoundPlace>, List<GuardRound>) data) {
    final (places, rounds) = data;
    return [
      if (_admin) ...[
        const JanSectionHeader(title: 'Places'),
        if (places.isEmpty)
          Text('Add the places a guard should pass, print their QR codes and fix each one at its place.',
              style: TextStyle(color: JanColors.muted)),
        for (final p in places)
          LivingRow(
            icon: Icons.location_on_outlined,
            title: p.name,
            trailing: IconButton(
                tooltip: trs('Remove {0}').replaceAll('{0}', p.name),
                onPressed: busy ? null : () => _remove(p),
                icon: Icon(Icons.close_rounded, color: JanColors.muted)),
          ),
        const SizedBox(height: JanSpace.xs),
        Row(
          children: [
            Expanded(child: OutlinedButton(onPressed: busy ? null : _add, child: const Text('Add a place'))),
            if (places.isNotEmpty) ...[
              const SizedBox(width: JanSpace.sm),
              Expanded(child: FilledButton(onPressed: busy ? null : _print, child: const Text('Print QR codes'))),
            ],
          ],
        ),
      ],
      const JanSectionHeader(title: 'Last rounds'),
      if (rounds.isEmpty) Text('No rounds yet.', style: TextStyle(color: JanColors.muted)),
      for (final r in rounds)
        LivingRow(
          icon: r.complete ? Icons.check_circle_outline_rounded : Icons.error_outline_rounded,
          title: r.guardName ?? '',
          lines: [
            dayAndTime(r.startedAt),
            for (final p in r.places) '${p.name}  ${clockTime(p.scannedAt)}',
          ],
          trailing: Text(trs('{0} of {1}').replaceAll('{0}', '${r.done}').replaceAll('{1}', '${r.total}'),
              style: TextStyle(fontWeight: FontWeight.w700, color: r.complete ? JanColors.teal : JanColors.amberDark)),
        ),
    ];
  }
}

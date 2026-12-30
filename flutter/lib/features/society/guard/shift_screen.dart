import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/guard_device.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart';
import '../living/contacts_screen.dart';
import '../living/living_widgets.dart';
import '../workforce/duty_screen.dart';
import 'guard_api.dart';
import 'reports_screen.dart';
import 'rounds_screen.dart';

/// Guard, tab "My shift": the round with its places, reports to the Society
/// Admin, contacts, and the handover that ends the duty.
class ShiftScreen extends StatefulWidget {
  final Future<GuardRound> Function()? loadRound;
  final Future<String?> Function()? scan;
  final Future<GuardRound> Function(String code)? onScanned;
  const ShiftScreen({super.key, this.loadRound, this.scan, this.onScanned});

  @override
  State<ShiftScreen> createState() => _ShiftScreenState();
}

class _ShiftScreenState extends State<ShiftScreen> {
  GuardRound? _round;
  Object? _loadError;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final round = await (widget.loadRound ?? GuardApi.instance.round)();
      if (mounted) {
        setState(() {
          _round = round;
          _loadError = null;
        });
      }
    } catch (e) {
      if (mounted) setState(() => _loadError = e);
    }
  }

  Future<void> _do(Future<GuardRound?> Function() work) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final round = await work();
      if (mounted && round != null) setState(() => _round = round);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } on PlatformException {
      if (mounted) setState(() => _error = trs('This phone cannot scan.'));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _scan() => _do(() async {
        final messenger = ScaffoldMessenger.of(context);
        final code = await (widget.scan ?? GuardDevice.scan)();
        if (code == null) return null;
        final round = await (widget.onScanned ?? GuardApi.instance.scan)(code);
        if (round.complete) messenger.showSnackBar(const SnackBar(content: Text('The round is complete')));
        return round;
      });

  Future<void> _open(Widget screen) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));

  Future<void> _handOver() async {
    final note = TextEditingController();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Hand over the gate?',
        action: 'Hand over',
        fields: (context, refresh) => [
          Text('The next guard sees who is waiting, who is inside, the parcels and your note. Your duty ends.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: note,
              maxLength: 300,
              minLines: 1,
              maxLines: 4,
              decoration: InputDecoration(labelText: trs('Note for the next guard (optional)'), counterText: '')),
        ],
        onDone: () async {
          await GuardApi.instance.handOver(note.text);
          return null;
        },
      ),
    );
    if (done == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Handed over. Your duty has ended.')));
    }
  }

  Widget _roundCard(GuardRound r) {
    final running = r.roundId != null && r.endedAt == null;
    return JanCard(
      padding: const EdgeInsets.all(16),
      borderRadius: JanRadius.mdAll,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(running || r.complete ? 'My round' : 'Start a round',
                    style: TextStyle(fontSize: 17, fontWeight: FontWeight.w800, color: JanColors.navy)),
              ),
              if (r.total > 0)
                Text(trs('{0} of {1}').replaceAll('{0}', '${r.done}').replaceAll('{1}', '${r.total}'),
                    style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.muted)),
            ],
          ),
          const SizedBox(height: JanSpace.xs),
          if (r.total == 0)
            Text('The Society Admin has not added places for rounds yet.', style: TextStyle(color: JanColors.muted)),
          for (final p in r.places)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 5),
              child: Row(
                children: [
                  Icon(p.scannedAt == null ? Icons.radio_button_unchecked_rounded : Icons.check_circle_rounded,
                      color: p.scannedAt == null ? JanColors.muted : JanColors.teal),
                  const SizedBox(width: JanSpace.sm),
                  Expanded(child: Text(p.name, style: TextStyle(fontSize: 16, color: JanColors.ink))),
                  if (p.scannedAt != null) Text(clockTime(p.scannedAt), style: TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
          if (r.total > 0 && !r.complete) ...[
            const SizedBox(height: JanSpace.sm),
            if (GuardDevice.canScan || widget.scan != null)
              FilledButton.icon(
                onPressed: _busy ? null : _scan,
                icon: const Icon(Icons.qr_code_scanner_rounded),
                label: Text(running ? 'Scan the next place' : 'Scan the first place'),
              )
            else
              Text('Scanning works in the Android app.', style: TextStyle(color: JanColors.muted)),
            if (running)
              TextButton(onPressed: _busy ? null : () => _do(GuardApi.instance.endRound), child: const Text('Stop this round')),
          ],
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final round = _round;
    if (round == null) {
      return _loadError == null ? const JanLoadingView() : JanErrorState(message: _loadError.toString(), onRetry: _load);
    }
    return RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          _roundCard(round),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const SizedBox(height: JanSpace.sm),
          LivingRow(
              icon: Icons.schedule_rounded,
              title: 'My duty',
              lines: const ['Start duty when you reach the society and end it when you leave.'],
              onTap: () => _open(const DutyScreen())),
          LivingRow(
              icon: Icons.report_problem_outlined,
              title: 'Report something',
              lines: const ['A broken lock, a leak, a light: with words and a photo to the Society Admin.'],
              onTap: () => _open(const GuardReportsScreen(add: true))),
          LivingRow(
              icon: Icons.list_alt_outlined,
              title: 'Reports from the gate',
              onTap: () => _open(const GuardReportsScreen())),
          LivingRow(icon: Icons.route_outlined, title: 'Last rounds', onTap: () => _open(const RoundsScreen())),
          LivingRow(icon: Icons.phone_outlined, title: 'Contacts', onTap: () => _open(const ContactsScreen())),
          const SizedBox(height: JanSpace.sm),
          FilledButton.icon(
            onPressed: _busy ? null : _handOver,
            icon: const Icon(Icons.swap_horiz_rounded),
            label: const Text('Hand over and end duty'),
          ),
        ],
      ),
    );
  }
}

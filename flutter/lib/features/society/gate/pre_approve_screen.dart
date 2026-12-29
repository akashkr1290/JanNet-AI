import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../household/household_api.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';

/// Resident: pre-approve a guest (Figma "Resident: Pre-approve a guest").
/// A one-time 6-digit code for a time window; share it on WhatsApp or copy
/// it. The guard enters it and the guest goes in without a call.
class PreApproveScreen extends StatefulWidget {
  const PreApproveScreen({super.key});

  @override
  State<PreApproveScreen> createState() => _PreApproveScreenState();
}

class _PreApproveScreenState extends State<PreApproveScreen> {
  static const _hours = [2, 4, 8, 12, 24, 48];

  final _name = TextEditingController();
  late final Future<List<Home>> _flats = _myFlats();
  String? _unitId;
  String _kind = GateKind.guest;
  int _count = 1;
  DateTime? _from;
  int _validHours = 4;

  /// Null: a code for one entry.
  int? _validDays;
  VisitorPass? _pass;
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<List<Home>> _myFlats() async {
    final flats = await homesWhere((r) => r.makeCodes);
    if (flats.length == 1 && mounted) setState(() => _unitId = flats.single.unitId);
    return flats;
  }

  String _whenLabel() {
    final from = _from;
    if (from == null) return trs('Now');
    final now = DateTime.now();
    final sameDay = from.year == now.year && from.month == now.month && from.day == now.day;
    return '${sameDay ? trs('Today') : '${from.day}/${from.month}'}, ${clockTime(from)}';
  }

  Future<void> _pickWhen() async {
    final now = DateTime.now();
    final day = await showDatePicker(
      context: context,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 30)),
      initialDate: _from ?? now,
    );
    if (day == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(_from ?? now));
    if (time == null || !mounted) return;
    setState(() => _from = DateTime(day.year, day.month, day.day, time.hour, time.minute));
  }

  Future<void> _save() async {
    final unitId = _unitId;
    if (unitId == null) {
      setState(() => _error = trs('Choose your flat'));
      return;
    }
    if (_name.text.trim().length < 2) {
      setState(() => _error = trs('Enter the guest name'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final pass = await GateApi.instance.createPass(
        unitId: unitId,
        guestName: _name.text.trim(),
        kind: _kind,
        guestCount: _count,
        validFrom: _from,
        validHours: _validHours,
        validDays: _validDays,
      );
      if (mounted) setState(() => _pass = pass);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _shareWhatsApp(VisitorPass pass) async {
    final text = pass.shareText ?? pass.code;
    final opened = await openExternal(Uri.parse('https://wa.me/?text=${Uri.encodeComponent(text)}'));
    if (!opened) await _copy(pass);
  }

  Future<void> _copy(VisitorPass pass) async {
    await Clipboard.setData(ClipboardData(text: pass.shareText ?? pass.code));
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(trs('Message copied. Paste it in any chat.'))));
    }
  }

  Future<void> _cancel(VisitorPass pass) async {
    try {
      await GateApi.instance.cancelPass(pass.passId);
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Widget _codeCard(VisitorPass pass) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Container(
            padding: const EdgeInsets.symmetric(vertical: 20, horizontal: 16),
            decoration: BoxDecoration(color: JanColors.contrast, borderRadius: BorderRadius.circular(14)),
            child: Column(
              children: [
                Text('ENTRY CODE',
                    style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.onContrastSoft)),
                const SizedBox(height: 6),
                Semantics(
                  label: trs('Entry code {0}').replaceAll('{0}', pass.code.split('').join(' ')),
                  child: ExcludeSemantics(
                    child: Text(pass.spacedCode,
                        style: const TextStyle(fontSize: 40, fontWeight: FontWeight.w800, color: JanColors.white, letterSpacing: 4)),
                  ),
                ),
                const SizedBox(height: 6),
                Text(
                    [
                      pass.guestName,
                      pass.regular
                          ? trs('Until {0}').replaceAll('{0}', dayLabel(pass.validUntil?.toLocal()))
                          : '${clockTime(pass.validFrom)} - ${clockTime(pass.validUntil)}',
                      trs(pass.regular ? 'works every time' : 'one entry'),
                    ].join('  |  '),
                    textAlign: TextAlign.center,
                    style: TextStyle(fontSize: 12.5, color: JanColors.primaryLight)),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.sm),
          AiNote(
            icon: Icons.check_circle_rounded,
            text: trs('You get a notification when {0} comes in. Cancel the code any time before that.')
                .replaceAll('{0}', pass.guestName),
          ),
          const SizedBox(height: JanSpace.md),
          FilledButton.icon(
            onPressed: () => _shareWhatsApp(pass),
            icon: const Icon(Icons.share_rounded),
            label: const Text('Share code'),
          ),
          const SizedBox(height: JanSpace.xs),
          OutlinedButton.icon(
            onPressed: () => _copy(pass),
            icon: const Icon(Icons.copy_rounded),
            label: const Text('Copy message'),
          ),
          const SizedBox(height: JanSpace.xs),
          TextButton(onPressed: () => _cancel(pass), child: const Text('Cancel code')),
        ],
      );

  @override
  Widget build(BuildContext context) {
    final pass = _pass;
    return JanPage(
      title: 'Pre-approve guest',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          if (pass != null)
            _codeCard(pass)
          else ...[
            FutureBuilder<List<Home>>(
              future: _flats,
              builder: (context, snapshot) {
                final flats = snapshot.data ?? const <Home>[];
                if (flats.length < 2) return const SizedBox.shrink();
                return Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.sm),
                  child: Wrap(
                    spacing: JanSpace.xs,
                    runSpacing: JanSpace.xs,
                    children: [
                      for (final f in flats)
                        HelpdeskFilterChip(
                            label: f.unitLabel, selected: _unitId == f.unitId, onTap: () => setState(() => _unitId = f.unitId)),
                    ],
                  ),
                );
              },
            ),
            TextField(
              controller: _name,
              textCapitalization: TextCapitalization.words,
              maxLength: 80,
              decoration: InputDecoration(labelText: trs('Guest name'), counterText: ''),
            ),
            const SizedBox(height: JanSpace.sm),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                for (final k in GateKind.visitorKinds)
                  HelpdeskFilterChip(label: GateKind.label(k), selected: _kind == k, onTap: () => setState(() => _kind = k)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            Row(
              children: [
                Text('People', style: TextStyle(fontWeight: FontWeight.w600, color: JanColors.ink)),
                const Spacer(),
                IconButton(
                  tooltip: trs('Fewer people'),
                  onPressed: _count > 1 ? () => setState(() => _count--) : null,
                  icon: const Icon(Icons.remove_circle_outline),
                ),
                Text('$_count', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                IconButton(
                  tooltip: trs('More people'),
                  onPressed: _count < 20 ? () => setState(() => _count++) : null,
                  icon: const Icon(Icons.add_circle_outline),
                ),
              ],
            ),
            JanCard(
              onTap: _pickWhen,
              semanticLabel: trs('When'),
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
              borderRadius: JanRadius.mdAll,
              child: Row(
                children: [
                  Icon(Icons.schedule_rounded, color: JanColors.primary),
                  const SizedBox(width: JanSpace.sm),
                  Text('When', style: TextStyle(color: JanColors.muted)),
                  const Spacer(),
                  Text(_whenLabel(), style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                ],
              ),
            ),
            const SizedBox(height: JanSpace.sm),
            SegmentedButton<bool>(
              showSelectedIcon: false,
              segments: const [
                ButtonSegment(value: false, label: Text('One entry')),
                ButtonSegment(value: true, label: Text('Several days')),
              ],
              selected: {_validDays != null},
              onSelectionChanged: (s) => setState(() => _validDays = s.first ? 30 : null),
            ),
            const SizedBox(height: JanSpace.sm),
            Text(
                _validDays == null
                    ? 'For how long'
                    : 'For how long? The same code works every time, for example for parents or a tutor.',
                style: TextStyle(color: JanColors.muted)),
            const SizedBox(height: JanSpace.xs),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                if (_validDays != null)
                  for (final d in const [7, 15, 30, 60, 90])
                    HelpdeskFilterChip(
                        label: '{0} days'.replaceAll('{0}', '$d'), selected: _validDays == d, onTap: () => setState(() => _validDays = d)),
                if (_validDays == null)
                  for (final h in _hours)
                    HelpdeskFilterChip(
                        label: '{0} hours'.replaceAll('{0}', '$h'), selected: _validHours == h, onTap: () => setState(() => _validHours = h)),
              ],
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            const SizedBox(height: JanSpace.lg),
            FilledButton(onPressed: _saving ? null : _save, child: const Text('Make code')),
          ],
        ],
      ),
    );
  }
}

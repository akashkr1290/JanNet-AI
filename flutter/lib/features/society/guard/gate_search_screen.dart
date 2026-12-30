import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_api.dart';
import '../gate/gate_widgets.dart';
import '../living/living_widgets.dart';
import 'guard_api.dart';

/// Guard: find a visitor of the last 30 days or a resident's vehicle by flat,
/// name, company, mobile or vehicle number. Somebody inside can be marked out here.
class GateSearchScreen extends StatefulWidget {
  final Future<GateSearch> Function(String text)? search;
  const GateSearchScreen({super.key, this.search});

  @override
  State<GateSearchScreen> createState() => _GateSearchScreenState();
}

class _GateSearchScreenState extends State<GateSearchScreen> {
  final _text = TextEditingController();
  Timer? _wait;
  GateSearch? _found;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _wait?.cancel();
    _text.dispose();
    super.dispose();
  }

  void _typed(String _) {
    _wait?.cancel();
    _wait = Timer(const Duration(milliseconds: 400), _search);
  }

  Future<void> _search() async {
    final text = _text.text.trim();
    if (text.length < 2) {
      setState(() => _found = null);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final found = await (widget.search ?? GuardApi.instance.search)(text);
      // An answer for words that were changed meanwhile is not shown.
      if (mounted && _text.text.trim() == text) setState(() => _found = found);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _exit(GateEntry e) async {
    setState(() => _busy = true);
    try {
      await GateApi.instance.markExit(e.entryId);
    } on ApiException catch (problem) {
      if (mounted) setState(() => _error = problem.message);
    }
    if (mounted) await _search();
  }

  @override
  Widget build(BuildContext context) {
    final found = _found;
    return JanPage(
      title: 'Search',
      maxWidth: 760,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          TextField(
            controller: _text,
            autofocus: true,
            textInputAction: TextInputAction.search,
            onChanged: _typed,
            onSubmitted: (_) => _search(),
            decoration: InputDecoration(
              labelText: trs('Flat, name, mobile or vehicle'),
              prefixIcon: const Icon(Icons.search_rounded),
            ),
          ),
          const SizedBox(height: JanSpace.xs),
          SizedBox(height: 4, child: _busy ? const LinearProgressIndicator() : null),
          if (_error != null) ErrorText(_error!),
          if (found == null)
            Text('Visitors of the last 30 days and vehicles of residents.', style: TextStyle(color: JanColors.muted))
          else if (found.entries.isEmpty && found.vehicles.isEmpty)
            Text('Nothing found.', style: TextStyle(color: JanColors.muted))
          else ...[
            if (found.vehicles.isNotEmpty) const GateLabel('VEHICLES OF RESIDENTS'),
            for (final v in found.vehicles)
              LivingRow(
                icon: Icons.directions_car_outlined,
                title: v.display,
                lines: [[v.unitLabel ?? '', trs(ResidentVehicle.typeLabel(v.vehicleType)), v.note ?? ''].where((t) => t.isNotEmpty).join('  |  ')],
              ),
            if (found.entries.isNotEmpty) const GateLabel('VISITORS'),
            for (final e in found.entries)
              GateEntryCard(
                entry: e,
                actions: [
                  if (e.actions.canMarkExit) GateButton(label: 'Mark exit', onPressed: _busy ? null : () => _exit(e)),
                ],
              ),
          ],
        ],
      ),
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import 'workforce_api.dart';

/// Resident: one daily help's month (Figma "Resident: Daily help attendance"):
/// days present from the gate register, the last entries, the gate code,
/// notifications for my flat, and removing them from my flat.
class DailyHelpDetailScreen extends StatefulWidget {
  final DailyHelper helper;
  const DailyHelpDetailScreen({super.key, required this.helper});

  @override
  State<DailyHelpDetailScreen> createState() => _DailyHelpDetailScreenState();
}

class _DailyHelpDetailScreenState extends State<DailyHelpDetailScreen> {
  late DailyHelper _helper = widget.helper;
  late DateTime _month = DateTime(DateTime.now().year, DateTime.now().month);
  late Future<HelperAttendance> _future = _load();
  String? _error;

  String get _monthKey => '${_month.year.toString().padLeft(4, '0')}-${_month.month.toString().padLeft(2, '0')}';

  Future<HelperAttendance> _load() => WorkforceApi.instance.attendance(_helper.helperId, month: _monthKey);

  void _shiftMonth(int by) => setState(() {
        _month = DateTime(_month.year, _month.month + by);
        _future = _load();
      });

  Future<void> _toggleNotify(HelperFlat flat, bool on) async {
    try {
      final updated = await WorkforceApi.instance.setNotify(_helper.helperId, flat.unitId, on);
      if (mounted) setState(() => _helper = updated);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _remove(HelperFlat flat) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(trs('Remove {0} from {1}?').replaceAll('{0}', _helper.name).replaceAll('{1}', flat.unitLabel)),
        content: const Text('The gate code stops working when no flat has them.'),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Keep')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Remove')),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await WorkforceApi.instance.removeDailyHelp(_helper.helperId, flat.unitId);
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final h = _helper;
    final daysInMonth = DateTime(_month.year, _month.month + 1, 0).day;
    final now = DateTime.now();
    final isThisMonth = _month.year == now.year && _month.month == now.month;
    return JanPage(
      title: h.name,
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          Text(
            [trs(HelperKind.label(h.kind)), if (h.phone != null) h.phone!, h.flats.map((f) => f.unitLabel).join(', ')]
                .where((p) => p.isNotEmpty)
                .join('  |  '),
            style: const TextStyle(color: JanColors.muted),
          ),
          if (h.gateCode != null) ...[
            const SizedBox(height: JanSpace.xs),
            Semantics(
              label: trs('Gate code {0}').replaceAll('{0}', h.spacedCode),
              child: ExcludeSemantics(
                child: Text('${trs('Gate code')}: ${h.spacedCode}',
                    style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
              ),
            ),
          ],
          const SizedBox(height: JanSpace.sm),
          FutureBuilder<HelperAttendance>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) {
                return const SizedBox(height: 160, child: JanLoadingView());
              }
              if (snapshot.hasError) return ErrorText(snapshot.error.toString());
              final a = snapshot.data!;
              final lastDay = isThisMonth ? now.day : daysInMonth;
              return Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  JanCard(
                    padding: const EdgeInsets.all(14),
                    borderRadius: JanRadius.mdAll,
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Row(
                          children: [
                            IconButton(
                                tooltip: trs('Previous month'),
                                onPressed: () => _shiftMonth(-1),
                                icon: const Icon(Icons.chevron_left_rounded)),
                            Expanded(
                              child: Text(a.month,
                                  textAlign: TextAlign.center,
                                  style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                            ),
                            IconButton(
                                tooltip: trs('Next month'),
                                onPressed: isThisMonth ? null : () => _shiftMonth(1),
                                icon: const Icon(Icons.chevron_right_rounded)),
                          ],
                        ),
                        Text(
                          trs('{0} of {1} days').replaceAll('{0}', '${a.daysPresent}').replaceAll('{1}', '$lastDay'),
                          textAlign: TextAlign.center,
                          style: const TextStyle(fontWeight: FontWeight.w700, color: JanColors.teal),
                        ),
                        const SizedBox(height: JanSpace.sm),
                        Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          children: [
                            for (var d = 1; d <= daysInMonth; d++)
                              Container(
                                width: 40,
                                height: 34,
                                alignment: Alignment.center,
                                decoration: BoxDecoration(
                                  color: d > lastDay
                                      ? JanColors.white
                                      : a.presentOn(d)
                                          ? JanColors.tealLight
                                          : JanColors.errorLight,
                                  borderRadius: BorderRadius.circular(8),
                                ),
                                child: Text('$d',
                                    style: TextStyle(
                                        fontWeight: FontWeight.w600,
                                        color: d > lastDay
                                            ? JanColors.muted
                                            : a.presentOn(d)
                                                ? JanColors.teal
                                                : JanColors.error)),
                              ),
                          ],
                        ),
                      ],
                    ),
                  ),
                  const GateLabel('LAST ENTRIES'),
                  if (a.visits.isEmpty) const Text('No entries this month.', style: TextStyle(color: JanColors.muted)),
                  for (final v in a.visits.take(20))
                    Padding(
                      padding: const EdgeInsets.only(bottom: 6),
                      child: Text(
                        [
                          '${v.inAt?.day}/${v.inAt?.month}',
                          trs('In {0}').replaceAll('{0}', clockTime(v.inAt)),
                          v.outAt == null ? trs('Still inside') : trs('Out {0}').replaceAll('{0}', clockTime(v.outAt)),
                        ].join('  |  '),
                      ),
                    ),
                ],
              );
            },
          ),
          const GateLabel('MY FLATS'),
          for (final f in h.flats) ...[
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              value: f.notify,
              onChanged: (on) => _toggleNotify(f, on),
              title: Text(trs('Notify {0} when they come and go').replaceAll('{0}', f.unitLabel)),
            ),
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                onPressed: () => _remove(f),
                icon: const Icon(Icons.person_remove_outlined),
                label: Text(trs('Remove from {0}').replaceAll('{0}', f.unitLabel)),
              ),
            ),
          ],
          if (_error != null) ErrorText(_error!),
        ],
      ),
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'workforce_api.dart';

/// Guard (and Society Admin): daily help and society staff at the gate
/// (Figma "Guard: Staff and daily help"). Daily help show a 6-digit gate code
/// or are found by name; the flats are told when they come and go. Workers and
/// the maintenance team are marked in and out, which starts and ends their duty.
class StaffGateScreen extends StatefulWidget {
  const StaffGateScreen({super.key});

  @override
  State<StaffGateScreen> createState() => _StaffGateScreenState();
}

class _StaffGateScreenState extends State<StaffGateScreen> {
  final _query = TextEditingController();
  bool _staffTab = false;
  List<GateHelper> _found = const [];
  List<GateHelper> _inside = const [];
  List<StaffAtGate> _staff = const [];
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _reload();
  }

  @override
  void dispose() {
    _query.dispose();
    super.dispose();
  }

  Future<void> _reload() async {
    try {
      final results = await Future.wait([WorkforceApi.instance.dailyHelpInside(), WorkforceApi.instance.staff()]);
      if (!mounted) return;
      setState(() {
        _inside = results[0] as List<GateHelper>;
        _staff = results[1] as List<StaffAtGate>;
      });
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _search() async {
    final q = _query.text.trim();
    if (q.isEmpty) return;
    await _run(() async {
      final found = await WorkforceApi.instance.findDailyHelp(q);
      if (mounted) setState(() => _found = found);
      if (found.isEmpty) _toast(trs('Nobody found. Check the code or the name.'));
    });
  }

  Future<void> _run(Future<void> Function() work) async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _toast(String message) {
    if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _helperIn(GateHelper h) => _run(() async {
        await WorkforceApi.instance.dailyHelpIn(h.helperId);
        _toast(trs('{0} marked in').replaceAll('{0}', h.name));
        _query.clear();
        if (mounted) setState(() => _found = const []);
        await _reload();
      });

  Future<void> _helperOut(GateHelper h) => _run(() async {
        await WorkforceApi.instance.dailyHelpOut(h.helperId);
        _toast(trs('{0} marked out').replaceAll('{0}', h.name));
        await _reload();
      });

  Future<void> _staffInOut(StaffAtGate s) => _run(() async {
        if (s.onDuty) {
          await WorkforceApi.instance.staffOut(s.membershipId);
        } else {
          await WorkforceApi.instance.staffIn(s.membershipId);
        }
        await _reload();
      });

  Widget _helperCard(GateHelper h) {
    final blocked = h.blockedReason != null;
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
                GateTile(
                  icon: Icons.person_outline_rounded,
                  background: blocked ? JanColors.errorLight : JanColors.primaryLight,
                  foreground: blocked ? JanColors.error : JanColors.primary,
                  size: 44,
                ),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('${h.name}  |  ${trs(HelperKind.label(h.kind))}',
                          style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                      Text(
                        [
                          if (h.flats.isNotEmpty) trs('Works in {0}').replaceAll('{0}', h.flats.join(', ')),
                          if (h.inside) trs('In {0}').replaceAll('{0}', clockTime(h.insideSince)),
                        ].join('  |  '),
                        style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                      ),
                      for (final p in h.passes)
                        Text(
                            trs('May take out: {0}').replaceAll('{0}', '${p.items} (${p.unitLabel})'),
                            style: TextStyle(fontSize: 13, color: JanColors.teal, fontWeight: FontWeight.w700)),
                      if (blocked)
                        Text(trs('Blocked by the Society Admin: {0}').replaceAll('{0}', h.blockedReason!),
                            style: TextStyle(fontSize: 12.5, color: JanColors.error, fontWeight: FontWeight.w600)),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            if (h.inside)
              GateButton(label: 'Mark out', onPressed: _busy ? null : () => _helperOut(h))
            else if (!blocked)
              GateButton(label: 'Mark in', kind: GateButtonKind.primary, onPressed: _busy ? null : () => _helperIn(h)),
          ],
        ),
      ),
    );
  }

  List<Widget> _dailyHelp() => [
        TextField(
          controller: _query,
          textInputAction: TextInputAction.search,
          onSubmitted: (_) => _search(),
          decoration: InputDecoration(
            labelText: trs('Gate code or name'),
            hintText: '527318',
            suffixIcon: IconButton(tooltip: trs('Find'), onPressed: _busy ? null : _search, icon: const Icon(Icons.search_rounded)),
          ),
        ),
        const SizedBox(height: JanSpace.sm),
        for (final h in _found) _helperCard(h),
        GateLabel('${trs('DAILY HELP INSIDE')} (${_inside.length})'),
        if (_inside.isEmpty) Text('Nobody is inside.', style: TextStyle(color: JanColors.muted)),
        for (final h in _inside) _helperCard(h),
      ];

  List<Widget> _staffList() => [
        if (_staff.isEmpty) Text('No workers or maintenance team yet.', style: TextStyle(color: JanColors.muted)),
        for (final s in _staff)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: JanCard(
              padding: const EdgeInsets.all(14),
              borderRadius: JanRadius.mdAll,
              child: Row(
                children: [
                  GateTile(
                    icon: Icons.engineering_outlined,
                    background: s.onDuty ? JanColors.tealLight : JanColors.surfaceAlt,
                    foreground: s.onDuty ? JanColors.teal : JanColors.muted,
                    size: 42,
                  ),
                  const SizedBox(width: JanSpace.sm),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(s.name, style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                        Text(
                          [
                            trs(SocietyRole.label(s.role)),
                            if (s.tradeNames.isNotEmpty) s.tradeNames.map(trs).join(', '),
                            if (s.onDuty) trs('In {0}').replaceAll('{0}', clockTime(s.since)),
                          ].join('  |  '),
                          style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                        ),
                      ],
                    ),
                  ),
                  GateButton(
                    label: s.onDuty ? 'Mark out' : 'Mark in',
                    kind: s.onDuty ? GateButtonKind.outline : GateButtonKind.primary,
                    onPressed: _busy ? null : () => _staffInOut(s),
                  ),
                ],
              ),
            ),
          ),
      ];

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Staff and daily help',
      maxWidth: 760,
      body: RefreshIndicator(
        onRefresh: _reload,
        child: ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            Wrap(
              spacing: JanSpace.xs,
              children: [
                HelpdeskFilterChip(label: 'Daily help', selected: !_staffTab, onTap: () => setState(() => _staffTab = false)),
                HelpdeskFilterChip(label: 'Staff', selected: _staffTab, onTap: () => setState(() => _staffTab = true)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            if (_busy) const LinearProgressIndicator(),
            if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.xs)],
            ...(_staffTab ? _staffList() : _dailyHelp()),
          ],
        ),
      ),
    );
  }
}

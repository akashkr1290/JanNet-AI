import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../household/household_api.dart';
import '../living/expected_delivery_screen.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';
import 'my_vehicles_screen.dart';
import 'pre_approve_screen.dart';

/// Resident: visitors of my flats (Figma "Resident: Visitor at the gate").
/// Visitors waiting at the gate come first (Let in, Leave at gate, Deny),
/// then my waiting visitor codes and everyone who came in the last 7 days.
/// Checks for new visitors every few seconds while open.
class ResidentVisitorsScreen extends StatefulWidget {
  final bool embedded;
  const ResidentVisitorsScreen({super.key, this.embedded = false});

  @override
  State<ResidentVisitorsScreen> createState() => _ResidentVisitorsScreenState();
}

class _ResidentVisitorsScreenState extends State<ResidentVisitorsScreen> {
  List<GateEntry>? _visitors;
  List<VisitorPass> _passes = const [];
  Object? _error;
  Timer? _timer;
  bool _makesCodes = false;

  @override
  void initState() {
    super.initState();
    _load();
    homesWhere((r) => r.makeCodes).then((homes) {
      if (mounted) setState(() => _makesCodes = homes.isNotEmpty);
    }, onError: (_) {});
    _timer = Timer.periodic(const Duration(seconds: 5), (_) => _load(quiet: true));
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load({bool quiet = false}) async {
    try {
      final results = await Future.wait([GateApi.instance.myVisitors(), GateApi.instance.myPasses()]);
      if (!mounted) return;
      setState(() {
        _visitors = results[0] as List<GateEntry>;
        _passes = (results[1] as List<VisitorPass>).where((p) => p.isActive).toList();
        _error = null;
      });
    } catch (e) {
      if (mounted && (!quiet || _visitors == null)) setState(() => _error = e);
    }
  }

  Future<void> _preApprove() async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => const PreApproveScreen()));
    _load(quiet: true);
  }

  Future<void> _cancelPass(VisitorPass pass) async {
    try {
      await GateApi.instance.cancelPass(pass.passId);
      _load(quiet: true);
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final visitors = _visitors;
    Widget body;
    if (visitors == null && _error != null) {
      body = JanErrorState(message: _error.toString(), onRetry: _load);
    } else if (visitors == null) {
      body = const JanLoadingView();
    } else {
      final waiting = visitors.where((e) => e.isWaiting).toList();
      final history = visitors.where((e) => !e.isWaiting).toList();
      body = RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
          children: [
            for (final e in waiting) VisitorAtGateCard(entry: e, onAnswered: () => _load(quiet: true)),
            Row(
              children: [
                if (_makesCodes) ...[
                  Expanded(
                    child: GateQuickAction(
                      icon: Icons.vpn_key_outlined,
                      label: 'Pre-approve guest',
                      background: JanColors.tealLight,
                      foreground: JanColors.teal,
                      onTap: _preApprove,
                    ),
                  ),
                  const SizedBox(width: JanSpace.xs),
                  Expanded(
                    child: GateQuickAction(
                      icon: Icons.inventory_2_outlined,
                      label: 'Expected delivery',
                      onTap: () =>
                          Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ExpectedDeliveryScreen())),
                    ),
                  ),
                  const SizedBox(width: JanSpace.xs),
                ],
                Expanded(
                  child: GateQuickAction(
                    icon: Icons.directions_car_outlined,
                    label: 'My vehicles',
                    background: JanColors.amberLight,
                    foreground: JanColors.amberDark,
                    onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const MyVehiclesScreen())),
                  ),
                ),
              ],
            ),
            if (_passes.isNotEmpty) ...[
              const GateLabel('MY CODES'),
              for (final p in _passes)
                Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.xs),
                  child: JanCard(
                    padding: const EdgeInsets.all(14),
                    borderRadius: JanRadius.mdAll,
                    child: Row(
                      children: [
                        GateTile(icon: Icons.vpn_key_outlined, background: JanColors.tealLight, foreground: JanColors.teal),
                        const SizedBox(width: JanSpace.sm),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text('${p.guestName}  |  ${p.spacedCode}',
                                  style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                              Text(
                                  [
                                    if (p.unitLabel != null) p.unitLabel!,
                                    trs('Until {0}').replaceAll(
                                        '{0}', p.regular ? dayLabel(p.validUntil?.toLocal()) : clockTime(p.validUntil)),
                                    if (p.regular) trs('works every time'),
                                  ].join('  |  '),
                                  style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                            ],
                          ),
                        ),
                        IconButton(
                          tooltip: trs('Cancel code'),
                          onPressed: () => _cancelPass(p),
                          icon: Icon(Icons.close_rounded, color: JanColors.muted),
                        ),
                      ],
                    ),
                  ),
                ),
            ],
            const GateLabel('LAST 7 DAYS'),
            if (history.isEmpty)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: JanSpace.sm),
                child: Text('No visitors yet. When the guard logs someone for your flat, you can let them in from here.',
                    style: TextStyle(color: JanColors.muted)),
              ),
            for (final e in history) GateEntryCard(entry: e, showFlat: true),
          ],
        ),
      );
    }
    if (widget.embedded) return body;
    return JanPage(title: 'Visitors', body: body, maxWidth: 760);
  }
}

/// A visitor waiting at the gate for my flat: photo, name, type, vehicle and
/// the buttons Let in, Leave at gate (deliveries) and Deny.
class VisitorAtGateCard extends StatefulWidget {
  final GateEntry entry;
  final VoidCallback onAnswered;
  const VisitorAtGateCard({super.key, required this.entry, required this.onAnswered});

  @override
  State<VisitorAtGateCard> createState() => _VisitorAtGateCardState();
}

class _VisitorAtGateCardState extends State<VisitorAtGateCard> {
  bool _busy = false;

  Future<void> _answer(String decision) async {
    setState(() => _busy = true);
    try {
      await GateApi.instance.decide(widget.entry.entryId, decision);
      widget.onAnswered();
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
      widget.onAnswered();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final e = widget.entry;
    final photo = e.photoUrl;
    return Container(
      margin: const EdgeInsets.only(bottom: JanSpace.sm),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: JanColors.card,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: JanColors.amber, width: 2),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Icon(Icons.notifications_active_rounded, color: JanColors.amberDark, size: 20),
              const SizedBox(width: JanSpace.xs),
              Expanded(
                child: Text('AT THE GATE NOW',
                    style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.amberDark)),
              ),
              GateStatusChip(status: e.status, waitingSeconds: e.waitingSeconds),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          Row(
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(12),
                child: SizedBox(
                  width: 88,
                  height: 88,
                  child: photo == null
                      ? Container(
                          color: JanColors.primaryLight,
                          child: Icon(gateKindIcon(e.kind), color: JanColors.primary, size: 36),
                        )
                      : Image.network(photo, fit: BoxFit.cover, semanticLabel: trs('Visitor photo'),
                          errorBuilder: (_, __, ___) => Container(
                                color: JanColors.primaryLight,
                                child: Icon(gateKindIcon(e.kind), color: JanColors.primary, size: 36),
                              )),
                ),
              ),
              const SizedBox(width: JanSpace.sm),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(e.displayName, style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800, color: JanColors.navy)),
                    Text([trs(GateKind.label(e.kind)), if (e.company != null) e.company!].join('  |  '),
                        style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600, color: JanColors.ink)),
                    if (e.vehiclePlate != null)
                      Text(displayPlate(e.vehiclePlate), style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                    Text(
                        [
                          if (e.unitLabel != null) e.unitLabel!,
                          if (e.guardName != null) trs('Logged by {0}').replaceAll('{0}', e.guardName!),
                        ].join('  |  '),
                        style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          if (!e.actions.canApprove)
            Text('You are not allowed to answer the gate for this flat. Somebody else at home decides.',
                style: TextStyle(color: JanColors.muted))
          else ...[
            FilledButton(onPressed: _busy ? null : () => _answer('APPROVE'), child: const Text('Let in')),
            const SizedBox(height: JanSpace.xs),
            Row(
              children: [
                if (e.actions.canLeaveAtGate) ...[
                  Expanded(
                    child: GateButton(label: 'Leave at gate', onPressed: _busy ? null : () => _answer('LEAVE_AT_GATE')),
                  ),
                  const SizedBox(width: JanSpace.xs),
                ],
                Expanded(
                  child: GateButton(
                    label: 'Deny',
                    kind: GateButtonKind.danger,
                    onPressed: _busy ? null : () => _answer('DENY'),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

/// Home: visitors waiting at the gate for my flats, checked every 8 seconds,
/// so a resident on any tab of Home can answer. Shows nothing when nobody waits.
class GateWaitingBanner extends StatefulWidget {
  const GateWaitingBanner({super.key});

  @override
  State<GateWaitingBanner> createState() => _GateWaitingBannerState();
}

class _GateWaitingBannerState extends State<GateWaitingBanner> {
  List<GateEntry> _waiting = const [];
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _check();
    _timer = Timer.periodic(const Duration(seconds: 8), (_) => _check());
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _check() async {
    try {
      final waiting = await GateApi.instance.waitingForMe();
      if (mounted) setState(() => _waiting = waiting);
    } catch (_) {
      // A failed check is retried on the next tick; the guard calls after 2 minutes anyway.
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_waiting.isEmpty) return const SizedBox.shrink();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [for (final e in _waiting) VisitorAtGateCard(entry: e, onAnswered: _check)],
    );
  }
}

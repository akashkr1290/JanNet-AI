import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/guard_device.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../living/living_api.dart';
import '../living/moves_screen.dart';
import '../workforce/staff_gate_screen.dart';
import 'blocklist_screen.dart';
import '../guard/gate_search_screen.dart';
import '../guard/guard_api.dart';
import 'gate_api.dart';
import 'gate_sheets.dart';
import 'gate_widgets.dart';
import 'log_visitor_screen.dart';
import 'vehicle_check_screen.dart';

/// Guard (and Society Admin): the gate desk (Figma "Guard: Gate desk").
/// Open SOS alerts, the note of the guard before, search, six big buttons,
/// visitors waiting for the flat (call after 2 minutes), parcels, who is inside
/// (too long first) and today. Refreshes itself every few seconds while open.
class GuardDeskScreen extends StatefulWidget {
  final bool embedded;
  const GuardDeskScreen({super.key, this.embedded = false});

  @override
  State<GuardDeskScreen> createState() => _GuardDeskScreenState();
}

class _GuardDeskScreenState extends State<GuardDeskScreen> {
  static const _refreshEvery = Duration(seconds: 5);

  GateDesk? _desk;
  List<SosAlert> _sos = const [];
  List<MoveRequest> _moves = const [];
  ShiftInfo _shift = const ShiftInfo();
  int _round = 0;
  Object? _loadError;
  bool _busy = false;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
    // Approved the day before at the latest in most cases: once is enough.
    LivingApi.instance.movesToday().then((moves) {
      if (mounted) setState(() => _moves = moves);
    }, onError: (_) {});
    _timer = Timer.periodic(_refreshEvery, (_) => _load(quiet: true));
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load({bool quiet = false}) async {
    try {
      final results = await Future.wait([GateApi.instance.desk(), GateApi.instance.sosAlerts()]);
      if (!mounted) return;
      setState(() {
        _desk = results[0] as GateDesk;
        _sos = (results[1] as List<SosAlert>).where((a) => a.isOpen).toList();
        _loadError = null;
      });
      // The numbers of today: at the start, after an action, and once a minute.
      if (!quiet || _round++ % 12 == 0) _loadShift();
    } catch (e) {
      if (mounted && (!quiet || _desk == null)) setState(() => _loadError = e);
    }
  }

  Future<void> _loadShift() async {
    try {
      final shift = await GuardApi.instance.shift();
      if (mounted) setState(() => _shift = shift);
    } catch (_) {
      // The desk itself still works.
    }
  }

  void _toast(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _act(Future<void> Function() work) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await work();
      await _load(quiet: true);
    } on ApiException catch (e) {
      _toast(e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _logVisitor() async {
    final entries = await Navigator.of(context)
        .push<List<GateEntry>>(MaterialPageRoute(builder: (_) => const LogVisitorScreen()));
    if (entries == null || entries.isEmpty) return;
    _load(quiet: true);
    if (entries.length > 1) {
      _toast(trs('{0} asked. Waiting for their answer.').replaceAll('{0}', entries.map((e) => e.unitLabel ?? '').join(', ')));
      return;
    }
    final entry = entries.first;
    _toast(!entry.isWaiting
        ? trs('{0} answered this delivery before: {1}')
            .replaceAll('{0}', entry.unitLabel ?? '')
            .replaceAll('{1}', trs(GateStatus.label(entry.status)))
        : entry.noResidentInApp
        ? trs('Nobody from {0} uses MyNivjan yet. Call the flat.').replaceAll('{0}', entry.unitLabel ?? '')
        : trs('{0} asked. Waiting for their answer.').replaceAll('{0}', entry.unitLabel ?? ''));
    _load(quiet: true);
  }

  Future<void> _enterCode() async {
    final entry = await showEnterCode(context, scan: GuardDevice.canScan);
    if (entry == null) return;
    _toast(trs('{0} let in with a code').replaceAll('{0}', entry.displayName));
    _load(quiet: true);
  }

  Future<void> _vehicle() async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => const VehicleCheckScreen()));
    _load(quiet: true);
  }

  Future<void> _callFlat(GateEntry entry) async {
    final updated = await showCallFlat(context, entry);
    if (updated != null) _load(quiet: true);
  }

  /// Opens the register as a page in the browser; the PDF is behind its
  /// Download button.
  Future<void> _todayRegister() => _act(() async {
        final url = await GateApi.instance.registerPdfUrl(DateTime.now());
        final opened = await openExternal(Uri.parse(url));
        if (!opened) _toast(trs('Could not open the register. Try again.'));
      });

  Future<void> _resolveSos(SosAlert alert) async {
    final note = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Close this SOS?'),
        content: TextField(
          controller: note,
          maxLength: 200,
          decoration: InputDecoration(labelText: trs('What was done? (optional)')),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Resolve')),
        ],
      ),
    );
    final text = note.text;
    note.dispose();
    if (ok == true) await _act(() => GateApi.instance.resolveSos(alert.alertId, note: text));
  }

  List<Widget> _sosBanners() => [
        for (final a in _sos)
          Container(
            margin: const EdgeInsets.only(bottom: JanSpace.xs),
            padding: const EdgeInsets.fromLTRB(12, 10, 8, 10),
            decoration: BoxDecoration(color: JanColors.error, borderRadius: BorderRadius.circular(12)),
            child: Row(
              children: [
                Icon(Icons.warning_rounded, color: JanColors.onPrimary),
                const SizedBox(width: JanSpace.xs),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        [
                          trs('SOS from {0}').replaceAll('{0}', a.raisedByName),
                          if (a.unitLabel != null) a.unitLabel!,
                        ].join(', ') + (a.message == null ? '' : ': ${a.message}'),
                        style: TextStyle(color: JanColors.onPrimary, fontWeight: FontWeight.w700),
                      ),
                      if (a.acknowledgedByName != null)
                        Text('{0} is on the way'.replaceAll('{0}', a.acknowledgedByName!),
                            style: TextStyle(color: JanColors.onPrimary, fontSize: 12.5)),
                    ],
                  ),
                ),
                const SizedBox(width: JanSpace.xs),
                if (a.canAcknowledge)
                  FilledButton(
                    style: FilledButton.styleFrom(backgroundColor: JanColors.card, foregroundColor: JanColors.error),
                    onPressed: _busy ? null : () => _act(() => GateApi.instance.acknowledgeSos(a.alertId)),
                    child: const Text('On my way'),
                  )
                else if (a.canResolve)
                  FilledButton(
                    style: FilledButton.styleFrom(backgroundColor: JanColors.card, foregroundColor: JanColors.error),
                    onPressed: _busy ? null : () => _resolveSos(a),
                    child: const Text('Resolve'),
                  ),
              ],
            ),
          ),
      ];

  /// Those who are inside too long first, under their own heading.
  List<(String, List<GateEntry>)> _inside(GateDesk desk) {
    final now = DateTime.now();
    final late = desk.inside.where((e) => e.tooLong(now)).toList();
    return [
      if (late.isNotEmpty) (trs('INSIDE TOO LONG'), late),
      (trs('INSIDE NOW'), desk.inside.where((e) => !late.contains(e)).toList()),
    ];
  }

  Future<void> _go(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    _load(quiet: true);
  }

  /// Six big buttons, three in a row.
  List<List<Widget>> _tiles(GateDesk desk) => [
        [
          GateQuickAction(icon: Icons.person_add_alt_1_outlined, label: 'Visitor', onTap: _logVisitor),
          GateQuickAction(
              icon: Icons.qr_code_scanner_rounded,
              label: 'Code',
              background: JanColors.tealLight,
              foreground: JanColors.teal,
              onTap: _enterCode),
          GateQuickAction(
              icon: Icons.directions_car_outlined,
              label: 'Vehicle',
              background: JanColors.amberLight,
              foreground: JanColors.amberDark,
              onTap: _vehicle),
        ],
        [
          GateQuickAction(icon: Icons.badge_outlined, label: 'Daily help', onTap: () => _go(const StaffGateScreen())),
          GateQuickAction(
              icon: Icons.menu_book_outlined, label: 'Register', onTap: () => _busy ? null : _todayRegister()),
          GateQuickAction(icon: Icons.block_rounded, label: 'Block list', onTap: () => _go(const BlocklistScreen())),
        ],
      ];

  Widget _handoverCard(Handover h) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          padding: const EdgeInsets.all(14),
          borderRadius: JanRadius.mdAll,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(trs('{0} handed over at {1}').replaceAll('{0}', h.createdByName).replaceAll('{1}', clockTime(h.createdAt)),
                  style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text(
                  trs('{0} waiting, {1} inside, {2} parcels')
                      .replaceAll('{0}', '${h.waiting}')
                      .replaceAll('{1}', '${h.inside}')
                      .replaceAll('{2}', '${h.parcels}'),
                  style: TextStyle(color: JanColors.muted)),
              if (h.note != null) Text(h.note!, style: TextStyle(fontSize: 16, color: JanColors.ink)),
              const SizedBox(height: JanSpace.xs),
              FilledButton(
                onPressed: _busy
                    ? null
                    : () => _act(() async {
                          final shift = await GuardApi.instance.handoverSeen(h.handoverId);
                          if (mounted) setState(() => _shift = shift);
                        }),
                child: const Text('I have read it'),
              ),
            ],
          ),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final desk = _desk;
    Widget body;
    if (desk == null && _loadError != null) {
      body = JanErrorState(message: _loadError.toString(), onRetry: _load);
    } else if (desk == null) {
      body = const JanLoadingView();
    } else {
      body = RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
          children: [
            ..._sosBanners(),
            if (_shift.handover != null) _handoverCard(_shift.handover!),
            JanCard(
              onTap: () => _go(const GateSearchScreen()),
              semanticLabel: trs('Search'),
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
              borderRadius: JanRadius.mdAll,
              child: Row(
                children: [
                  Icon(Icons.search_rounded, color: JanColors.primary),
                  const SizedBox(width: JanSpace.sm),
                  Expanded(child: Text('Flat, name, mobile or vehicle', style: TextStyle(color: JanColors.muted))),
                ],
              ),
            ),
            const SizedBox(height: JanSpace.xs),
            for (final row in _tiles(desk)) ...[
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  for (var i = 0; i < row.length; i++) ...[
                    if (i > 0) const SizedBox(width: JanSpace.xs),
                    Expanded(child: row[i]),
                  ],
                ],
              ),
              const SizedBox(height: JanSpace.xs),
            ],
            if (_busy) const LinearProgressIndicator(),
            if (_moves.isNotEmpty) ...[
              const GateLabel('MOVING TODAY'),
              for (final m in _moves) MoveCard(move: m),
            ],
            GateLabel('${trs('WAITING FOR THE FLAT')} (${desk.waiting.length})'),
            if (desk.waiting.isEmpty)
              Text('Nobody is waiting.', style: TextStyle(color: JanColors.muted)),
            for (final e in desk.waiting)
              GateEntryCard(
                entry: e,
                actions: [
                  GateButton(
                    label: 'Call flat',
                    kind: GateButtonKind.primary,
                    onPressed: e.actions.canCallFlat || e.noResidentInApp ? () => _callFlat(e) : null,
                  ),
                  if (e.actions.canKeepParcel)
                    GateButton(
                      label: 'Keep parcel',
                      onPressed: _busy ? null : () => _act(() => GateApi.instance.guardDecision(e.entryId, 'KEEP_PARCEL')),
                    ),
                ],
              ),
            if (desk.parcels.isNotEmpty) ...[
              GateLabel('${trs('PARCELS AT THE GATE')} (${desk.parcels.length})'),
              for (final e in desk.parcels)
                GateEntryCard(
                  entry: e,
                  actions: [
                    GateButton(
                      label: 'Collected',
                      onPressed: _busy ? null : () => _act(() => GateApi.instance.markCollected(e.entryId)),
                    ),
                  ],
                ),
            ],
            for (final (label, list) in _inside(desk)) ...[
              GateLabel('$label (${list.length})'),
              if (list.isEmpty) Text('Nobody is inside.', style: TextStyle(color: JanColors.muted)),
              for (final e in list)
              GateEntryCard(
                entry: e,
                actions: [
                  GateButton(
                    label: 'Mark exit',
                    onPressed: _busy ? null : () => _act(() => GateApi.instance.markExit(e.entryId)),
                  ),
                ],
              ),
            ],
            GateLabel([
              trs('TODAY'),
              trs('{0} in, {1} out').replaceAll('{0}', '${_shift.inToday}').replaceAll('{1}', '${_shift.outToday}'),
            ].join('  |  ')),
            if (desk.today.isEmpty) Text('No entries yet today.', style: TextStyle(color: JanColors.muted)),
            for (final e in desk.today) GateEntryCard(entry: e),
          ],
        ),
      );
    }
    if (widget.embedded) return body;
    return JanPage(title: 'Gate', body: body, maxWidth: 760);
  }
}

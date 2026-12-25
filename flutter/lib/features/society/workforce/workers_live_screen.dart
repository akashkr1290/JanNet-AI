import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/location/device_position.dart';
import '../gate/gate_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'workforce_api.dart';

/// Maintenance team and Society Admin: workers on duty (Figma "Maintenance:
/// Workers now"). A to-scale drawing of the society boundary with each worker
/// on duty, then the list with trade, open jobs and when they were last seen.
/// Refreshes every 30 seconds while open. The Society Admin sets the boundary.
class WorkersLiveScreen extends StatefulWidget {
  const WorkersLiveScreen({super.key});

  @override
  State<WorkersLiveScreen> createState() => _WorkersLiveScreenState();
}

class _WorkersLiveScreenState extends State<WorkersLiveScreen> {
  WorkersLive? _live;
  Object? _loadError;
  String? _trade;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
    _timer = Timer.periodic(const Duration(seconds: 30), (_) => _load());
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final live = await WorkforceApi.instance.workersLive();
      if (mounted) {
        setState(() {
          _live = live;
          _loadError = null;
        });
      }
    } catch (e) {
      if (mounted && _live == null) setState(() => _loadError = e);
    }
  }

  Future<void> _setBoundary() async {
    final changed = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      builder: (_) => _BoundarySheet(current: _live?.geofence),
    );
    if (changed == true) _load();
  }

  @override
  Widget build(BuildContext context) {
    final live = _live;
    Widget body;
    if (live == null && _loadError != null) {
      body = JanErrorState(message: _loadError.toString(), onRetry: _load);
    } else if (live == null) {
      body = const JanLoadingView();
    } else {
      final trades = tradesOf(live.workers);
      final shown = live.workers.where((w) => _trade == null || w.trades.contains(_trade)).toList();
      body = RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            Text(
              trs('{0} on duty  |  {1} off duty')
                  .replaceAll('{0}', '${live.onDuty}')
                  .replaceAll('{1}', '${live.workers.length - live.onDuty}'),
              style: TextStyle(color: JanColors.muted),
            ),
            const SizedBox(height: JanSpace.xs),
            if (live.geofence.configured)
              BoundaryView(geofence: live.geofence, workers: live.workers.where((w) => w.live).toList())
            else
              const AiNote(
                icon: Icons.info_outline_rounded,
                text: 'The society boundary is not set, so workers cannot share their location yet.',
              ),
            if (SocietySession.instance.isAdmin) ...[
              const SizedBox(height: JanSpace.xs),
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton.icon(
                  onPressed: _setBoundary,
                  icon: const Icon(Icons.my_location_rounded),
                  label: const Text('Set the society boundary'),
                ),
              ),
            ],
            if (trades.isNotEmpty) ...[
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  HelpdeskFilterChip(label: 'All', selected: _trade == null, onTap: () => setState(() => _trade = null)),
                  for (final t in trades.entries)
                    HelpdeskFilterChip(
                        label: t.value, selected: _trade == t.key, onTap: () => setState(() => _trade = t.key)),
                ],
              ),
            ],
            const SizedBox(height: JanSpace.sm),
            if (shown.isEmpty) Text('No workers yet.', style: TextStyle(color: JanColors.muted)),
            for (final w in shown) _WorkerRow(worker: w),
          ],
        ),
      );
    }
    return JanPage(title: 'Workers now', body: body, maxWidth: 760);
  }
}

/// Every category (code to name) at least one of these workers does.
Map<String, String> tradesOf(List<WorkerLive> workers) => {
      for (final w in workers)
        for (final (i, code) in w.trades.indexed)
          if (i < w.tradeNames.length) code: w.tradeNames[i],
    };

class _WorkerRow extends StatelessWidget {
  final WorkerLive worker;
  const _WorkerRow({required this.worker});

  @override
  Widget build(BuildContext context) {
    final w = worker;
    final seen = w.lastSeenAt == null
        ? null
        : trs('Seen {0} min ago').replaceAll('{0}', '${DateTime.now().difference(w.lastSeenAt!).inMinutes.clamp(0, 999)}');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Row(
          children: [
            GateTile(
              icon: Icons.engineering_outlined,
              background: w.onDuty ? (w.live ? JanColors.tealLight : JanColors.amberLight) : JanColors.surfaceAlt,
              foreground: w.onDuty ? (w.live ? JanColors.teal : JanColors.amberDark) : JanColors.muted,
              size: 42,
            ),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(w.name, style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                  Text(
                    [
                      if (w.tradeNames.isNotEmpty) w.tradeNames.map(trs).join(', '),
                      trs('{0} open jobs').replaceAll('{0}', '${w.openJobs}'),
                      if (w.onDuty && seen != null) seen,
                    ].join('  |  '),
                    style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                  ),
                ],
              ),
            ),
            Text(w.onDuty ? 'On duty' : 'Off duty',
                style: TextStyle(fontWeight: FontWeight.w700, color: w.onDuty ? JanColors.teal : JanColors.muted)),
          ],
        ),
      ),
    );
  }
}

/// The society boundary drawn to scale with a dot per worker on duty. No map
/// tiles are loaded: it shows where workers are inside the society, not streets.
class BoundaryView extends StatelessWidget {
  final Geofence geofence;
  final List<WorkerLive> workers;
  const BoundaryView({super.key, required this.geofence, required this.workers});

  /// Position of a point inside a square of [size] whose edge is 1.25 x the boundary diameter.
  static Offset? place(Geofence fence, double lat, double lng, double size) {
    final m = fence.offsetMeters(lat, lng);
    if (m == null) return null;
    final metresPerPixel = fence.radiusM * 2.5 / size;
    final x = size / 2 + m.x / metresPerPixel;
    final y = size / 2 - m.y / metresPerPixel;
    return Offset(x.clamp(10.0, size - 10).toDouble(), y.clamp(10.0, size - 10).toDouble());
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: trs('{0} workers on the society map').replaceAll('{0}', '${workers.length}'),
      child: LayoutBuilder(builder: (context, constraints) {
        final size = math.min(constraints.maxWidth, 320.0);
        return Center(
          child: Container(
            width: size,
            height: size,
            decoration: BoxDecoration(color: JanColors.surfaceAlt, borderRadius: BorderRadius.circular(14)),
            child: Stack(
              children: [
                Positioned.fill(child: CustomPaint(painter: _BoundaryPainter())),
                for (final w in workers)
                  if (w.latitude != null && w.longitude != null)
                    Builder(builder: (_) {
                      final p = place(geofence, w.latitude!, w.longitude!, size)!;
                      return Positioned(
                        left: p.dx - 16,
                        top: p.dy - 16,
                        child: Tooltip(
                          message: w.name,
                          child: Container(
                            width: 32,
                            height: 32,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: JanColors.teal,
                              shape: BoxShape.circle,
                              border: Border.all(color: JanColors.card, width: 2.5),
                            ),
                            child: Text(w.initials,
                                style: TextStyle(color: JanColors.onPrimary, fontSize: 12, fontWeight: FontWeight.w800)),
                          ),
                        ),
                      );
                    }),
              ],
            ),
          ),
        );
      }),
    );
  }
}

class _BoundaryPainter extends CustomPainter {
  final JanPalette _palette = JanColors.palette;

  @override
  void paint(Canvas canvas, Size size) {
    final centre = Offset(size.width / 2, size.height / 2);
    final radius = size.width / 2.5;
    canvas.drawCircle(centre, radius, Paint()..color = JanColors.primary.withValues(alpha: 0.06));
    canvas.drawCircle(
      centre,
      radius,
      Paint()
        ..color = JanColors.primary
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.5,
    );
    canvas.drawCircle(centre, 3, Paint()..color = JanColors.primary);
  }

  @override
  bool shouldRepaint(covariant _BoundaryPainter oldDelegate) => oldDelegate._palette != _palette;
}

class _BoundarySheet extends StatefulWidget {
  final Geofence? current;
  const _BoundarySheet({this.current});

  @override
  State<_BoundarySheet> createState() => _BoundarySheetState();
}

class _BoundarySheetState extends State<_BoundarySheet> {
  static const _radii = [150, 300, 500, 800, 1200];
  late int _radius = widget.current?.radiusM ?? 300;
  bool _saving = false;
  String? _error;

  Future<void> _save() async {
    setState(() {
      _saving = true;
      _error = null;
    });
    final fix = await DevicePosition.read();
    if (!fix.ok) {
      if (mounted) {
        setState(() {
          _saving = false;
          _error = trs(DevicePosition.explain(fix.failure!));
        });
      }
      return;
    }
    try {
      await WorkforceApi.instance.setGeofence(fix.point!.latitude, fix.point!.longitude, _radius);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, JanSpace.md + MediaQuery.of(context).viewInsets.bottom),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text('Society boundary', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
          const SizedBox(height: JanSpace.xs),
          Text('Stand near the middle of the society and save. Workers share their location only inside this circle.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final r in _radii)
                HelpdeskFilterChip(
                    label: trs('{0} m').replaceAll('{0}', '$r'), selected: _radius == r, onTap: () => setState(() => _radius = r)),
            ],
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const SizedBox(height: JanSpace.md),
          FilledButton.icon(
            onPressed: _saving ? null : _save,
            icon: const Icon(Icons.my_location_rounded),
            label: const Text('Use my location as the centre'),
          ),
        ],
      ),
    );
  }
}

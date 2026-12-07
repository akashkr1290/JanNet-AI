import 'dart:async';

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
import 'workforce_api.dart';

/// Worker, maintenance team or guard: my duty (Figma "Worker: My duty").
/// Start duty inside the society; while on duty and this screen is open the
/// phone shares its location every 2 minutes with the maintenance team only.
class DutyScreen extends StatefulWidget {
  final bool embedded;
  const DutyScreen({super.key, this.embedded = false});

  @override
  State<DutyScreen> createState() => _DutyScreenState();
}

class _DutyScreenState extends State<DutyScreen> {
  static const _shareEvery = Duration(minutes: 2);

  DutyStatus? _status;
  Object? _loadError;
  String? _error;
  String? _shareNote;
  bool _busy = false;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final status = await WorkforceApi.instance.myDuty();
      if (!mounted) return;
      setState(() {
        _status = status;
        _loadError = null;
      });
      _syncSharing(status);
    } catch (e) {
      if (mounted) setState(() => _loadError = e);
    }
  }

  void _syncSharing(DutyStatus status) {
    if (status.locationSharing) {
      _timer ??= Timer.periodic(_shareEvery, (_) => _share());
    } else {
      _timer?.cancel();
      _timer = null;
    }
  }

  Future<void> _share() async {
    final fix = await DevicePosition.ifAlreadyAllowed();
    if (!mounted || !fix.ok) return;
    try {
      final ack = await WorkforceApi.instance.sendLocation(fix.point!.latitude, fix.point!.longitude, fix.accuracyMeters);
      if (mounted) setState(() => _shareNote = ack.message);
    } catch (_) {
      // Tried again in 2 minutes.
    }
  }

  Future<void> _start() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final fix = await DevicePosition.read();
      final status = await WorkforceApi.instance.startDuty(
        latitude: fix.point?.latitude,
        longitude: fix.point?.longitude,
        accuracy: fix.accuracyMeters,
      );
      if (!mounted) return;
      setState(() => _status = status);
      _syncSharing(status);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _end() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final status = await WorkforceApi.instance.endDuty();
      if (!mounted) return;
      setState(() {
        _status = status;
        _shareNote = null;
      });
      _syncSharing(status);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final status = _status;
    Widget body;
    if (status == null && _loadError != null) {
      body = JanErrorState(message: _loadError.toString(), onRetry: _load);
    } else if (status == null) {
      body = const JanLoadingView();
    } else {
      body = RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            JanCard(
              padding: const EdgeInsets.all(16),
              borderRadius: JanRadius.mdAll,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      GateTile(
                        icon: Icons.location_on_rounded,
                        background: status.onDuty ? JanColors.tealLight : JanColors.surfaceAlt,
                        foreground: status.onDuty ? JanColors.teal : JanColors.muted,
                        size: 48,
                      ),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              status.onDuty
                                  ? trs('On duty since {0}').replaceAll('{0}', clockTime(status.startedAt))
                                  : trs('Off duty'),
                              style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800, color: JanColors.navy),
                            ),
                            if (status.onDuty && status.startedVia == 'GUARD' && status.startedByName != null)
                              Text(trs('Marked in at the gate by {0}').replaceAll('{0}', status.startedByName!),
                                  style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                          ],
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: JanSpace.sm),
                  if (status.locationSharing)
                    const AiNote(
                      icon: Icons.shield_outlined,
                      text: 'Location is shared every 2 minutes while this screen is open, only while on duty and '
                          'inside the society. Deleted after 24 hours.',
                    )
                  else if (!status.geofence.configured)
                    const AiNote(
                      icon: Icons.info_outline_rounded,
                      text: 'The Society Admin has not set the society boundary yet, so location is not shared.',
                    ),
                  if (_shareNote != null && _shareNote!.isNotEmpty) ...[
                    const SizedBox(height: JanSpace.xs),
                    Text(_shareNote!, style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                  ],
                ],
              ),
            ),
            const GateLabel('TODAY'),
            _InfoRow(
              icon: Icons.handyman_outlined,
              title: trs('{0} open jobs').replaceAll('{0}', '${status.openJobs}'),
              subtitle: trs('Open My jobs to start the next one'),
            ),
            _InfoRow(
              icon: Icons.schedule_rounded,
              title: trs('{0} on duty').replaceAll('{0}', status.todayLabel),
              subtitle: trs('This month: {0} days').replaceAll('{0}', '${status.daysThisMonth}'),
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            const SizedBox(height: JanSpace.lg),
            if (_busy) const LinearProgressIndicator(),
            if (status.onDuty)
              OutlinedButton(onPressed: _busy ? null : _end, child: const Text('End duty'))
            else
              FilledButton.icon(
                onPressed: _busy ? null : _start,
                icon: const Icon(Icons.login_rounded),
                label: const Text('Start duty'),
              ),
          ],
        ),
      );
    }
    if (widget.embedded) return body;
    return JanPage(title: 'Duty', body: body, maxWidth: 640);
  }
}

class _InfoRow extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  const _InfoRow({required this.icon, required this.title, required this.subtitle});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Row(
          children: [
            GateTile(icon: icon, background: JanColors.amberLight, foreground: JanColors.amberDark, size: 42),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                  Text(subtitle, style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

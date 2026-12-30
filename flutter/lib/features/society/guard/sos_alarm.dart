import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/guard_device.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../gate/gate_api.dart';
import '../gate/gate_widgets.dart';

/// Looks for a new SOS every few seconds while a guard has the society open,
/// on every tab, and opens [SosAlarmScreen] once for each alert.
class SosWatch {
  static const every = Duration(seconds: 6);

  final NavigatorState Function() navigator;
  final Future<List<SosAlert>> Function() load;
  final Set<String> _shown = {};
  Timer? _timer;
  bool _asking = false;
  bool _open = false;

  SosWatch({required this.navigator, Future<List<SosAlert>> Function()? load}) : load = load ?? GateApi.instance.sosAlerts;

  void start() {
    check();
    _timer ??= Timer.periodic(every, (_) => check());
  }

  void stop() {
    _timer?.cancel();
    _timer = null;
  }

  Future<void> check() async {
    if (_asking || _open) return;
    _asking = true;
    try {
      final alert = (await load()).where((a) => a.canAcknowledge && !a.mine && !_shown.contains(a.alertId)).firstOrNull;
      if (alert == null || _timer == null) return;
      _shown.add(alert.alertId);
      _open = true;
      navigator()
          .push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => SosAlarmScreen(alert: alert, load: load)))
          .whenComplete(() => _open = false);
    } catch (_) {
      // Asked again in a few seconds; the gate desk shows a lost connection.
    } finally {
      _asking = false;
    }
  }
}

/// Red page with the alarm sound: who needs help and where. It rings until a
/// guard answers (this one or another).
class SosAlarmScreen extends StatefulWidget {
  final SosAlert alert;
  final Future<List<SosAlert>> Function()? load;
  final Future<void> Function(String alertId)? acknowledge;
  const SosAlarmScreen({super.key, required this.alert, this.load, this.acknowledge});

  @override
  State<SosAlarmScreen> createState() => _SosAlarmScreenState();
}

class _SosAlarmScreenState extends State<SosAlarmScreen> {
  Timer? _timer;
  bool _busy = false;
  bool _silent = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    GuardDevice.alarmOn();
    _timer = Timer.periodic(SosWatch.every, (_) => _look());
  }

  @override
  void dispose() {
    _timer?.cancel();
    GuardDevice.alarmOff();
    super.dispose();
  }

  /// Another guard answered: stop ringing here.
  Future<void> _look() async {
    try {
      final alerts = await (widget.load ?? GateApi.instance.sosAlerts)();
      final now = alerts.where((a) => a.alertId == widget.alert.alertId).firstOrNull;
      if (!mounted || (now != null && now.canAcknowledge)) return;
      final name = now?.acknowledgedByName;
      final messenger = ScaffoldMessenger.of(context);
      Navigator.of(context).pop();
      if (name != null) messenger.showSnackBar(SnackBar(content: Text(trs('{0} is on the way').replaceAll('{0}', name))));
    } catch (_) {
      // Keeps ringing.
    }
  }

  Future<void> _going() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await (widget.acknowledge ?? GateApi.instance.acknowledgeSos)(widget.alert.alertId);
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (e) {
      // 409: another guard was faster.
      if (e.status == 409 && mounted) return Navigator.of(context).pop();
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _mute() {
    GuardDevice.alarmOff();
    setState(() => _silent = true);
  }

  Widget _button(String label, VoidCallback? onPressed) => FilledButton(
        style: FilledButton.styleFrom(
            backgroundColor: JanColors.errorLight, foregroundColor: JanColors.error, minimumSize: const Size.fromHeight(54)),
        onPressed: onPressed,
        child: Text(label, textAlign: TextAlign.center),
      );

  @override
  Widget build(BuildContext context) {
    final a = widget.alert;
    final on = JanColors.onPrimary;
    TextStyle style(double size, [FontWeight weight = FontWeight.w600]) =>
        TextStyle(color: on, fontSize: size, fontWeight: weight, height: 1.25);
    return Scaffold(
      backgroundColor: JanColors.error,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 520),
            child: CustomScrollView(
              slivers: [
                SliverFillRemaining(
                  hasScrollBody: false,
                  child: Padding(
                    padding: const EdgeInsets.all(JanSpace.lg),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        const SizedBox(height: JanSpace.lg),
                        Icon(Icons.warning_rounded, color: on, size: 64),
                        Text('SOS', textAlign: TextAlign.center, style: style(40, FontWeight.w800)),
                        const SizedBox(height: JanSpace.lg),
                        if (a.unitLabel != null)
                          Text(a.unitLabel!, textAlign: TextAlign.center, style: style(34, FontWeight.w800)),
                        Text(a.raisedByName, textAlign: TextAlign.center, style: style(22)),
                        if (a.message != null) ...[
                          const SizedBox(height: JanSpace.sm),
                          Text('"${a.message}"', textAlign: TextAlign.center, style: style(20)),
                        ],
                        const SizedBox(height: JanSpace.sm),
                        Text(trs('Pressed at {0}').replaceAll('{0}', clockTime(a.createdAt)),
                            textAlign: TextAlign.center, style: style(15)),
                        const Spacer(),
                        const SizedBox(height: JanSpace.lg),
                        if (_error != null) ...[
                          Container(
                            padding: const EdgeInsets.all(JanSpace.sm),
                            decoration: BoxDecoration(color: JanColors.errorLight, borderRadius: BorderRadius.circular(12)),
                            child: ErrorText(_error!),
                          ),
                          const SizedBox(height: JanSpace.xs),
                        ],
                        FilledButton(
                          style: FilledButton.styleFrom(
                            backgroundColor: JanColors.card,
                            foregroundColor: JanColors.error,
                            minimumSize: const Size.fromHeight(64),
                            textStyle: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800),
                          ),
                          onPressed: _busy ? null : _going,
                          child: const Text('I am going'),
                        ),
                        const SizedBox(height: JanSpace.sm),
                        Row(
                          children: [
                            if (a.raisedByPhone != null) ...[
                              Expanded(
                                child: _button(trs('Call {0}').replaceAll('{0}', a.raisedByName.split(' ').first),
                                    () => openExternal(Uri(scheme: 'tel', path: a.raisedByPhone))),
                              ),
                              const SizedBox(width: JanSpace.sm),
                            ],
                            Expanded(child: _button('Call 112', () => openExternal(Uri(scheme: 'tel', path: '112')))),
                          ],
                        ),
                        TextButton(
                          style: TextButton.styleFrom(foregroundColor: on),
                          onPressed: _silent ? null : _mute,
                          child: Text(_silent ? 'Sound is off' : 'Switch off the sound', style: TextStyle(color: on)),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

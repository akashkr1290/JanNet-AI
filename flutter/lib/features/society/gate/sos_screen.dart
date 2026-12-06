import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';

/// SOS for any member (Figma "Resident: SOS"). Hold the big button to alert
/// every guard and the Society Admin at once; the screen then shows when a
/// guard is on the way and when the alert is closed.
class SosScreen extends StatefulWidget {
  const SosScreen({super.key});

  @override
  State<SosScreen> createState() => _SosScreenState();
}

class _SosScreenState extends State<SosScreen> {
  final _message = TextEditingController();
  List<SosAlert> _mine = const [];
  bool _sending = false;
  String? _error;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
    _timer = Timer.periodic(const Duration(seconds: 8), (_) => _load());
  }

  @override
  void dispose() {
    _timer?.cancel();
    _message.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final alerts = await GateApi.instance.sosAlerts();
      if (mounted) setState(() => _mine = alerts.where((a) => a.mine).toList());
    } catch (_) {
      // Shown again on the next check.
    }
  }

  Future<void> _send() async {
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await GateApi.instance.raiseSos(message: _message.text);
      await _load();
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(trs('SOS sent. Guards and the Society Admin are alerted.'))));
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  String _statusLine(SosAlert a) {
    if (a.status == 'RESOLVED') {
      return trs('Closed by {0}').replaceAll('{0}', a.resolvedByName ?? '') +
          (a.resolutionNote == null ? '' : ': ${a.resolutionNote}');
    }
    if (a.acknowledgedByName != null) return trs('{0} is on the way').replaceAll('{0}', a.acknowledgedByName!);
    return trs('Sent. Waiting for a guard to respond.');
  }

  @override
  Widget build(BuildContext context) {
    final open = _mine.where((a) => a.isOpen).toList();
    return JanPage(
      title: 'SOS',
      maxWidth: 560,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          const SizedBox(height: JanSpace.md),
          Center(
            child: Semantics(
              button: true,
              label: trs('SOS. Hold to send'),
              child: GestureDetector(
                onLongPress: _sending ? null : _send,
                onTap: () => ScaffoldMessenger.of(context)
                    .showSnackBar(SnackBar(content: Text(trs('Hold the button for a moment to send SOS.')))),
                child: Container(
                  width: 220,
                  height: 220,
                  alignment: Alignment.center,
                  decoration: const BoxDecoration(color: JanColors.errorLight, shape: BoxShape.circle),
                  child: Container(
                    width: 170,
                    height: 170,
                    alignment: Alignment.center,
                    decoration: const BoxDecoration(color: JanColors.error, shape: BoxShape.circle),
                    child: _sending
                        ? const CircularProgressIndicator(color: JanColors.white)
                        : const ExcludeSemantics(
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Text('SOS', style: TextStyle(fontSize: 40, fontWeight: FontWeight.w900, color: JanColors.white)),
                                Text('Hold to send', style: TextStyle(fontSize: 13, color: JanColors.white)),
                              ],
                            ),
                          ),
                  ),
                ),
              ),
            ),
          ),
          const SizedBox(height: JanSpace.lg),
          TextField(
            controller: _message,
            maxLength: 200,
            decoration: InputDecoration(
              labelText: trs('What is happening? (optional)'),
              hintText: trs('For example: Smoke in the corridor'),
            ),
          ),
          if (_error != null) ErrorText(_error!),
          if (open.isEmpty)
            const Text('Guards and the Society Admin get your name and flat at once.',
                style: TextStyle(color: JanColors.muted)),
          for (final a in _mine)
            Padding(
              padding: const EdgeInsets.only(top: JanSpace.xs),
              child: JanCard(
                padding: const EdgeInsets.all(14),
                borderRadius: JanRadius.mdAll,
                child: Row(
                  children: [
                    GateTile(
                      icon: a.isOpen ? Icons.shield_rounded : Icons.check_circle_rounded,
                      background: a.isOpen ? JanColors.tealLight : JanColors.surfaceAlt,
                      foreground: a.isOpen ? JanColors.teal : JanColors.muted,
                      size: 44,
                    ),
                    const SizedBox(width: JanSpace.sm),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(_statusLine(a), style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                          Text(
                              [
                                trs('Sent {0}').replaceAll('{0}', clockTime(a.createdAt)),
                                if (a.message != null) a.message!,
                              ].join('  |  '),
                              style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}

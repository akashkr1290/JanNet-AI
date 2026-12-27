import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../l10n/tr_text.dart';
import '../theme/jan_tokens.dart';
import '../widgets/jan_surfaces.dart';
import 'app_update.dart';

/// Shows "A new version is ready" with an Update button on Android when the
/// server has a newer app, and nothing otherwise. One tap downloads and
/// installs it; nobody has to send an APK.
class UpdateBanner extends StatefulWidget {
  final Future<AppUpdate?> Function() check;
  final Future<String> Function(AppUpdate update, ValueChanged<double> onProgress)? install;
  const UpdateBanner({super.key, this.check = AppUpdate.check, this.install});

  @override
  State<UpdateBanner> createState() => _UpdateBannerState();
}

class _UpdateBannerState extends State<UpdateBanner> {
  AppUpdate? _update;
  double? _progress;
  String? _note;

  @override
  void initState() {
    super.initState();
    _look();
  }

  Future<void> _look() async {
    final update = await widget.check();
    if (mounted && update != null) setState(() => _update = update);
  }

  Future<void> _install(AppUpdate update) async {
    setState(() {
      _progress = 0;
      _note = null;
    });
    String? note;
    try {
      final answer = await (widget.install ?? (u, p) => u.install(p))(update, (p) {
        if (mounted) setState(() => _progress = p);
      });
      note = switch (answer) {
        'PERMISSION' => 'Allow NagrikConnect to install its update, come back here and press Update again.',
        'CANCELLED' => 'The update was not installed. Press Update to try again.',
        _ => 'Android installs the update. Open NagrikConnect again after that.',
      };
    } on PlatformException {
      note = 'The update did not work. Check your internet and try again.';
    }
    if (mounted) {
      setState(() {
        _progress = null;
        _note = note;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final update = _update;
    if (update == null) return const SizedBox.shrink();
    final progress = _progress;
    final note = _note;
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.md),
      child: JanCard(
        borderColor: JanColors.primary,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Icon(Icons.system_update_rounded, color: JanColors.primary),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Text('A new version is ready', style: TextStyle(fontWeight: FontWeight.w800)),
                      Text(trs('Version {0}').replaceAll('{0}', update.version),
                          style: TextStyle(color: JanColors.muted)),
                    ],
                  ),
                ),
                if (progress == null)
                  FilledButton(onPressed: () => _install(update), child: const Text('Update')),
              ],
            ),
            if (progress != null) ...[
              const SizedBox(height: JanSpace.sm),
              LinearProgressIndicator(value: progress <= 0 ? null : progress),
              const SizedBox(height: 4),
              Text(trs('Downloading {0}%').replaceAll('{0}', '${(progress * 100).round()}'),
                  style: TextStyle(color: JanColors.muted)),
            ],
            if (note != null) ...[const SizedBox(height: JanSpace.xs), Text(note)],
          ],
        ),
      ),
    );
  }
}

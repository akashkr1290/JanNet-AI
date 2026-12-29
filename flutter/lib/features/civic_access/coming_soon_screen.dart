import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_surfaces.dart';
import '../landing/landing_screen.dart';
import 'civic_access.dart';
import 'civic_preview_screen.dart';

/// In front of the Civic side while it is not open for everyone. "About Civic"
/// shows the first page of the app, "Preview" the screens of every role. Pressing and holding the icon shows the
/// passcode box; the page does not mention it on purpose.
class ComingSoonScreen extends StatefulWidget {
  /// Sends the passcode; replaced in tests.
  final Future<void> Function(String passcode)? unlock;

  /// After a right passcode; replaced in tests.
  final Future<void> Function(NavigatorState navigator)? onOpened;

  const ComingSoonScreen({super.key, this.unlock, this.onOpened});

  @override
  State<ComingSoonScreen> createState() => _ComingSoonScreenState();
}

class _ComingSoonScreenState extends State<ComingSoonScreen> {
  final _passcode = TextEditingController();
  bool _asking = false;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _passcode.dispose();
    super.dispose();
  }

  Future<void> _open() async {
    final passcode = _passcode.text.trim();
    if (_busy || passcode.isEmpty) return;
    final navigator = Navigator.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await (widget.unlock ?? CivicAccess.instance.unlock)(passcode);
      if (navigator.mounted) await (widget.onOpened ?? openCivic)(navigator);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _show(Widget page) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Civic',
      maxWidth: 480,
      body: Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(JanSpace.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Center(
                child: ExcludeSemantics(
                  child: GestureDetector(
                    key: const Key('civic-icon'),
                    onLongPress: () => setState(() => _asking = true),
                    child: Container(
                      width: 88,
                      height: 88,
                      decoration: BoxDecoration(
                          color: JanColors.primary.withValues(alpha: 0.12), borderRadius: JanRadius.xlAll),
                      child: Icon(Icons.account_balance_rounded, color: JanColors.primary, size: 44),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: JanSpace.lg),
              Text('Coming soon',
                  textAlign: TextAlign.center,
                  style: Theme.of(context)
                      .textTheme
                      .headlineMedium
                      ?.copyWith(color: JanColors.navy, fontWeight: FontWeight.w800)),
              const SizedBox(height: JanSpace.xs),
              Text('Soon you can report public problems here, such as roads, water and street lights.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: JanColors.slate, fontSize: 16, height: 1.5)),
              const SizedBox(height: JanSpace.xl),
              FilledButton.icon(
                onPressed: () => _show(const CivicPreviewScreen()),
                icon: const Icon(Icons.play_arrow_rounded),
                label: const Text('Preview'),
              ),
              const SizedBox(height: JanSpace.sm),
              OutlinedButton.icon(
                onPressed: () => _show(const LandingScreen(about: true)),
                icon: const Icon(Icons.info_outline_rounded),
                label: const Text('About Civic'),
              ),
              if (_asking) ...[
                const SizedBox(height: JanSpace.xl),
                TextField(
                  controller: _passcode,
                  autofocus: true,
                  obscureText: true,
                  autocorrect: false,
                  enableSuggestions: false,
                  textInputAction: TextInputAction.done,
                  onSubmitted: (_) => _open(),
                  decoration: InputDecoration(
                    labelText: trs('Passcode'),
                    prefixIcon: const Icon(Icons.lock_outline_rounded),
                  ),
                ),
                if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(trs(_error!))],
                const SizedBox(height: JanSpace.md),
                FilledButton(
                  onPressed: _busy ? null : _open,
                  child: Text(_busy ? 'Checking...' : 'Open Civic'),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

import 'package:flutter/material.dart' hide Text;

import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'civic_preview_steps.dart';

/// "Preview" on the Coming soon page: every function of the Civic side, role
/// by role, from the first photo to the audit log. The screens are drawn with
/// sample data (civic_preview_steps.dart), so no real complaint is shown.
class CivicPreviewScreen extends StatefulWidget {
  const CivicPreviewScreen({super.key});

  @override
  State<CivicPreviewScreen> createState() => _CivicPreviewScreenState();
}

class _CivicPreviewScreenState extends State<CivicPreviewScreen> {
  final _scroll = ScrollController();
  int _role = 0;
  int _step = 0;

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  void _go(int role, int step) {
    setState(() {
      _role = role;
      _step = step;
    });
    if (_scroll.hasClients) _scroll.jumpTo(0);
  }

  /// After the last screen of a role comes the first one of the next role.
  void _next() {
    if (_step < previewRoles[_role].steps.length - 1) return _go(_role, _step + 1);
    if (_role < previewRoles.length - 1) return _go(_role + 1, 0);
    Navigator.of(context).pop();
  }

  void _back() {
    if (_step > 0) return _go(_role, _step - 1);
    if (_role > 0) return _go(_role - 1, previewRoles[_role - 1].steps.length - 1);
    Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    final role = previewRoles[_role];
    final step = role.steps[_step];
    final last = _role == previewRoles.length - 1 && _step == role.steps.length - 1;
    return JanPage(
      title: 'Preview',
      maxWidth: 640,
      bottomBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.sm),
          child: Center(
            heightFactor: 1,
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Row(
                children: [
                  Expanded(child: OutlinedButton(onPressed: _back, child: const Text('Back'))),
                  const SizedBox(width: JanSpace.sm),
                  Expanded(child: FilledButton(onPressed: _next, child: Text(last ? 'Finish' : 'Next'))),
                ],
              ),
            ),
          ),
        ),
      ),
      body: ListView(
        controller: _scroll,
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          Wrap(
            alignment: WrapAlignment.center,
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (var i = 0; i < previewRoles.length; i++)
                ChoiceChip(
                  avatar: Icon(previewRoles[i].icon, size: 18, color: JanColors.primary),
                  showCheckmark: false,
                  label: Text(previewRoles[i].name),
                  selected: i == _role,
                  onSelected: (_) => _go(i, 0),
                ),
            ],
          ),
          const SizedBox(height: JanSpace.lg),
          Semantics(
            liveRegion: true,
            container: true,
            child: Column(
              children: [
                Text('Step {0} of {1}'.replaceAll('{0}', '${_step + 1}').replaceAll('{1}', '${role.steps.length}'),
                    style: TextStyle(color: JanColors.muted)),
                const SizedBox(height: JanSpace.xxs),
                Text(step.title,
                    textAlign: TextAlign.center,
                    style: TextStyle(color: JanColors.navy, fontSize: 21, fontWeight: FontWeight.w800)),
                const SizedBox(height: JanSpace.xxs),
                Text(step.text,
                    textAlign: TextAlign.center, style: TextStyle(color: JanColors.slate, fontSize: 15, height: 1.4)),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.md),
          ExcludeSemantics(
            child: Center(
              child: SizedBox(width: 300, height: 540, child: _Phone(key: ValueKey((_role, _step)), role: role, step: step)),
            ),
          ),
          const SizedBox(height: JanSpace.sm),
          Text('Sample data', textAlign: TextAlign.center, style: TextStyle(color: JanColors.muted, fontSize: 13)),
        ],
      ),
    );
  }
}

/// A phone with one drawn screen: the page name, the content and the tabs of the role.
class _Phone extends StatelessWidget {
  final PreviewRole role;
  final PreviewStep step;
  const _Phone({super.key, required this.role, required this.step});

  @override
  Widget build(BuildContext context) {
    return Container(
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        color: JanColors.background,
        borderRadius: JanRadius.xlAll,
        border: Border.all(color: JanColors.contrast, width: 6),
        boxShadow: JanShadows.raised,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Container(
            color: JanColors.surface,
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            child: Row(
              children: [
                Icon(role.tabs[step.tab].icon, color: JanColors.primary, size: 18),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(role.tabs[step.tab].name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(color: JanColors.navy, fontWeight: FontWeight.w800, fontSize: 15)),
                ),
              ],
            ),
          ),
          // A long translation or a large text size is cut at the end, like on a real phone.
          Expanded(
            child: SingleChildScrollView(
              physics: const NeverScrollableScrollPhysics(),
              padding: const EdgeInsets.all(12),
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: step.draw()),
            ),
          ),
          Container(
            color: JanColors.surface,
            padding: const EdgeInsets.symmetric(vertical: 8),
            child: Row(
              children: [
                for (var i = 0; i < role.tabs.length; i++)
                  Expanded(
                    child: Center(
                      child: Container(
                        padding: const EdgeInsets.all(7),
                        decoration: BoxDecoration(
                          color: i == step.tab ? JanColors.primaryLight : null,
                          borderRadius: JanRadius.smAll,
                        ),
                        child: Icon(role.tabs[i].icon,
                            size: 20, color: i == step.tab ? JanColors.primary : JanColors.muted),
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

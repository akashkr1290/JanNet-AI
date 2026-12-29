import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../household/household_api.dart';

/// Chips to choose one of my flats; nothing when there is only one.
class FlatChoice extends StatelessWidget {
  final List<Home> homes;
  final String? unitId;
  final ValueChanged<String> onChanged;
  const FlatChoice({super.key, required this.homes, required this.unitId, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    if (homes.length < 2) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.sm),
      child: Wrap(
        spacing: JanSpace.xs,
        runSpacing: JanSpace.xs,
        children: [
          for (final h in homes)
            HelpdeskFilterChip(label: h.unitLabel, selected: unitId == h.unitId, onTap: () => onChanged(h.unitId)),
        ],
      ),
    );
  }
}

/// A row with an icon, a title, small lines below and something at the end.
class LivingRow extends StatelessWidget {
  final IconData icon;
  final String title;
  final List<String> lines;
  final Widget? trailing;
  final VoidCallback? onTap;
  const LivingRow({super.key, required this.icon, required this.title, this.lines = const [], this.trailing, this.onTap});

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          padding: const EdgeInsets.all(14),
          borderRadius: JanRadius.mdAll,
          onTap: onTap,
          child: Row(
            children: [
              Icon(icon, color: JanColors.primary),
              const SizedBox(width: JanSpace.sm),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title, style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                    for (final line in lines)
                      if (line.isNotEmpty) Text(line, style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  ],
                ),
              ),
              if (trailing != null) trailing!,
            ],
          ),
        ),
      );
}

/// A page that loads a list, can be pulled down, and shows what went wrong
/// when an action on it failed.
abstract class LivingState<W extends StatefulWidget, T> extends State<W> {
  late Future<T> future = load();
  bool busy = false;
  String? error;

  Future<T> load();
  List<Widget> rows(T data);
  String get title;
  Widget? fab(T data) => null;

  void reload() => setState(() {
        future = load();
      });

  /// Runs [action], says [done] and loads the page again. True when it worked.
  Future<bool> run(Future<void> Function() action, String done) async {
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await action();
      if (!mounted) return true;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
      reload();
      return true;
    } on ApiException catch (e) {
      if (mounted) setState(() => error = e.message);
      return false;
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<T>(
        future: future,
        builder: (context, snapshot) {
          final loading = snapshot.connectionState != ConnectionState.done;
          final data = snapshot.data;
          return JanPage(
            title: title,
            maxWidth: 640,
            floatingActionButton: loading || data == null ? null : fab(data),
            body: loading
                ? const JanLoadingView()
                : snapshot.hasError || data == null
                    ? JanErrorState(message: snapshot.error.toString(), onRetry: reload)
                    : RefreshIndicator(
                        onRefresh: () async => reload(),
                        child: ListView(
                          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, 96),
                          children: [
                            if (error != null) ...[ErrorText(error!), const SizedBox(height: JanSpace.sm)],
                            ...rows(data),
                          ],
                        ),
                      ),
          );
        },
      );
}

/// "Are you sure?" with a red button. True when yes.
Future<bool> confirmAction(BuildContext context,
    {required String title, required String message, required String action}) async {
  final yes = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(title),
      content: Text(message),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
        FilledButton(
          style: FilledButton.styleFrom(backgroundColor: JanColors.error, foregroundColor: JanColors.white),
          onPressed: () => Navigator.of(context).pop(true),
          child: Text(action),
        ),
      ],
    ),
  );
  return yes == true;
}

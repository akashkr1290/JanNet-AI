import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';

/// Maintenance team: pick the category (Figma "Maintenance: Pick category").
/// Returns the chosen category code.
Future<String?> showCategoryPicker(BuildContext context, {String? current, String? aiGuess}) {
  return showModalBottomSheet<String>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => _CategorySheet(current: current, aiGuess: aiGuess),
  );
}

class _CategorySheet extends StatefulWidget {
  final String? current;
  final String? aiGuess;
  const _CategorySheet({this.current, this.aiGuess});

  @override
  State<_CategorySheet> createState() => _CategorySheetState();
}

class _CategorySheetState extends State<_CategorySheet> {
  late final Future<List<HelpdeskCategory>> _future = HelpdeskApi.instance.categories();
  String? _picked;

  @override
  void initState() {
    super.initState();
    _picked = widget.current ?? widget.aiGuess;
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md),
        child: FutureBuilder<List<HelpdeskCategory>>(
          future: _future,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) {
              return const SizedBox(height: 200, child: JanLoadingView());
            }
            if (snapshot.hasError) return ErrorText(snapshot.error.toString());
            final categories = snapshot.data!;
            return Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                const Text('Category', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
                const SizedBox(height: JanSpace.sm),
                GridView.count(
                  crossAxisCount: 2,
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  mainAxisSpacing: 8,
                  crossAxisSpacing: 8,
                  childAspectRatio: 3.4,
                  children: [
                    for (final c in categories)
                      _CategoryOption(
                        category: c,
                        selected: _picked == c.code,
                        onTap: () => setState(() => _picked = c.code),
                      ),
                  ],
                ),
                const SizedBox(height: JanSpace.md),
                FilledButton(
                  onPressed: _picked == null ? null : () => Navigator.of(context).pop(_picked),
                  child: const Text('Save category'),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _CategoryOption extends StatelessWidget {
  final HelpdeskCategory category;
  final bool selected;
  final VoidCallback onTap;
  const _CategoryOption({required this.category, required this.selected, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final (icon, _, _) = CategoryTile.styleFor(category.code);
    return Semantics(
      button: true,
      selected: selected,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(12),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          decoration: BoxDecoration(
            color: selected ? JanColors.primaryLight : JanColors.white,
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: selected ? JanColors.primary : JanColors.border, width: selected ? 1.5 : 1),
          ),
          child: Row(
            children: [
              Icon(icon, size: 20, color: selected ? JanColors.primary : JanColors.muted),
              const SizedBox(width: 8),
              Expanded(
                child: Text(category.name,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600,
                        color: selected ? JanColors.primary : JanColors.ink)),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Maintenance team: give the job to a worker (Figma "Maintenance: Assign
/// worker"). Workers of the right trade first; one is suggested. Returns the
/// chosen worker.
Future<WorkerOption?> showAssignWorker(BuildContext context, ComplaintDetail complaint) {
  return showModalBottomSheet<WorkerOption>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => _AssignSheet(complaint: complaint),
  );
}

class _AssignSheet extends StatefulWidget {
  final ComplaintDetail complaint;
  const _AssignSheet({required this.complaint});

  @override
  State<_AssignSheet> createState() => _AssignSheetState();
}

class _AssignSheetState extends State<_AssignSheet> {
  late final Future<List<WorkerOption>> _future = HelpdeskApi.instance.workersFor(widget.complaint.complaintId);
  WorkerOption? _picked;
  bool _showAll = false;

  @override
  Widget build(BuildContext context) {
    final category = widget.complaint.categoryName;
    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * 0.8),
        child: FutureBuilder<List<WorkerOption>>(
          future: _future,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) {
              return const SizedBox(height: 200, child: JanLoadingView());
            }
            if (snapshot.hasError) {
              return Padding(padding: const EdgeInsets.all(JanSpace.md), child: ErrorText(snapshot.error.toString()));
            }
            final all = snapshot.data!;
            _picked ??= all.where((w) => w.suggested).firstOrNull;
            final matching = all.where((w) => w.matchesCategory).toList();
            final shown = _showAll || matching.isEmpty ? all : matching;
            return Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: JanSpace.md),
                  child: Text(
                    category == null ? 'Assign a worker' : 'Assign: {0}'.replaceAll('{0}', trs(category)),
                    style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy),
                  ),
                ),
                if (all.isEmpty)
                  const Padding(
                    padding: EdgeInsets.all(JanSpace.md),
                    child: Text('No workers yet. The Society Admin adds them from Members.',
                        style: TextStyle(color: JanColors.muted)),
                  ),
                if (matching.isEmpty && all.isNotEmpty)
                  const Padding(
                    padding: EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, 0),
                    child: Text('Nobody has this trade yet. Pick any worker.', style: TextStyle(color: JanColors.amberDark)),
                  ),
                Flexible(
                  child: ListView(
                    shrinkWrap: true,
                    padding: const EdgeInsets.all(JanSpace.md),
                    children: [
                      for (final w in shown)
                        _WorkerRow(worker: w, selected: _picked?.membershipId == w.membershipId,
                            onTap: () => setState(() => _picked = w)),
                      if (!_showAll && matching.isNotEmpty && matching.length < all.length)
                        TextButton(onPressed: () => setState(() => _showAll = true), child: const Text('Show all workers')),
                    ],
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md),
                  child: FilledButton(
                    onPressed: _picked == null ? null : () => Navigator.of(context).pop(_picked),
                    child: Text(_picked == null ? 'Assign' : 'Assign to {0}'.replaceAll('{0}', _picked!.name)),
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _WorkerRow extends StatelessWidget {
  final WorkerOption worker;
  final bool selected;
  final VoidCallback onTap;
  const _WorkerRow({required this.worker, required this.selected, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final jobs = worker.openJobs == 1 ? trs('1 open job') : trs('{0} open jobs').replaceAll('{0}', '${worker.openJobs}');
    final trades = worker.trades.isEmpty ? trs('No trade set') : worker.trades.map(tradeLabel).map(trs).join(', ');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: Semantics(
        button: true,
        selected: selected,
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(12),
          child: Container(
            padding: const EdgeInsets.all(12),
            decoration: BoxDecoration(
              color: selected ? JanColors.primaryLight : JanColors.white,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: selected ? JanColors.primary : JanColors.divider, width: selected ? 1.5 : 1),
            ),
            child: Row(
              children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
                  child: const Icon(Icons.person_rounded, color: JanColors.teal),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Flexible(
                            child: Text(worker.name, overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                          ),
                          if (worker.suggested) ...[
                            const SizedBox(width: 8),
                            Container(
                              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                              decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(6)),
                              child: const Text('Suggested',
                                  style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: JanColors.teal)),
                            ),
                          ],
                        ],
                      ),
                      Text('$trades  |  $jobs', style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                    ],
                  ),
                ),
                Icon(selected ? Icons.radio_button_checked : Icons.radio_button_off,
                    color: selected ? JanColors.primary : JanColors.border),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// English name of a category code (the Text widget or trs translates it).
String tradeLabel(String code) => switch (code) {
      'PLUMBING' => 'Plumbing',
      'ELECTRICAL' => 'Electrical',
      'LIFT' => 'Lift',
      'CLEANING' => 'Cleaning',
      'SECURITY' => 'Security',
      'PARKING' => 'Parking',
      'WATER' => 'Water supply',
      'OTHER' => 'Other',
      _ => code,
    };

import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../society_api.dart';
import 'helpdesk_api.dart';
import 'helpdesk_staff_sheets.dart';

/// Maintenance team and Society Admin: the society's workers, their trades and
/// open jobs. The Society Admin sets each worker's trades, which decide who is
/// suggested for a complaint. Workers are added from Members (Add staff).
class HelpdeskWorkersScreen extends StatefulWidget {
  final bool embedded;
  const HelpdeskWorkersScreen({super.key, this.embedded = false});

  @override
  State<HelpdeskWorkersScreen> createState() => _HelpdeskWorkersScreenState();
}

class _HelpdeskWorkersScreenState extends State<HelpdeskWorkersScreen> {
  late Future<List<WorkerOption>> _future = HelpdeskApi.instance.workers();

  void _reload() => setState(() => _future = HelpdeskApi.instance.workers());

  Future<void> _editTrades(WorkerOption worker) async {
    final saved = await showDialog<bool>(context: context, builder: (_) => _TradesDialog(worker: worker));
    if (saved == true) _reload();
  }

  @override
  Widget build(BuildContext context) {
    final admin = SocietySession.instance.isAdmin;
    final body = FutureBuilder<List<WorkerOption>>(
      future: _future,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
        if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
        final workers = snapshot.data!;
        if (workers.isEmpty) {
          return const JanEmptyState(
            icon: Icons.engineering_outlined,
            title: 'No workers yet',
            message: 'The Society Admin adds workers by mobile number from Members.',
          );
        }
        return ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            for (final w in workers)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: JanCard(
                  borderRadius: JanRadius.mdAll,
                  onTap: admin ? () => _editTrades(w) : null,
                  semanticLabel: w.name,
                  child: Row(
                    children: [
                      Container(
                        width: 40,
                        height: 40,
                        decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
                        child: const Icon(Icons.engineering_rounded, color: JanColors.teal),
                      ),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(w.name, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                            Text(
                              w.trades.isEmpty ? trs('No trade set') : w.trades.map(tradeLabel).map(trs).join(', '),
                              style: const TextStyle(fontSize: 12.5, color: JanColors.muted),
                            ),
                            Text(
                              w.openJobs == 1 ? trs('1 open job') : trs('{0} open jobs').replaceAll('{0}', '${w.openJobs}'),
                              style: const TextStyle(fontSize: 12.5, color: JanColors.muted),
                            ),
                          ],
                        ),
                      ),
                      if (admin) const Icon(Icons.edit_outlined, color: JanColors.muted),
                    ],
                  ),
                ),
              ),
            if (admin)
              const Padding(
                padding: EdgeInsets.only(top: JanSpace.xs),
                child: Text('Tap a worker to set the work they do. The right trade decides who is suggested.',
                    style: TextStyle(color: JanColors.muted)),
              ),
          ],
        );
      },
    );
    if (widget.embedded) return body;
    return JanPage(title: 'Workers', body: body, maxWidth: 760);
  }
}

class _TradesDialog extends StatefulWidget {
  final WorkerOption worker;
  const _TradesDialog({required this.worker});

  @override
  State<_TradesDialog> createState() => _TradesDialogState();
}

class _TradesDialogState extends State<_TradesDialog> {
  late final Future<List<HelpdeskCategory>> _categories = HelpdeskApi.instance.categories();
  late final Set<String> _picked = {...widget.worker.trades};
  bool _saving = false;
  String? _error;

  Future<void> _save() async {
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await HelpdeskApi.instance.setTrades(widget.worker.membershipId, _picked.toList());
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text('Work done by {0}'.replaceAll('{0}', widget.worker.name)),
      content: FutureBuilder<List<HelpdeskCategory>>(
        future: _categories,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const SizedBox(height: 120, child: JanLoadingView());
          }
          if (snapshot.hasError) return ErrorText(snapshot.error.toString());
          return Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  for (final c in snapshot.data!)
                    FilterChip(
                      label: Text(c.name),
                      selected: _picked.contains(c.code),
                      onSelected: (on) => setState(() => on ? _picked.add(c.code) : _picked.remove(c.code)),
                    ),
                ],
              ),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            ],
          );
        },
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Save')),
      ],
    );
  }
}

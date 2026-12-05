import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'complaint_detail_screen.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';
import 'resolve_job_screen.dart';

/// Worker: only the jobs given to me (Figma "Worker: My jobs"), nearest time
/// limit first. Start a job here, or open it and mark it fixed.
class WorkerJobsScreen extends StatefulWidget {
  final bool embedded;
  const WorkerJobsScreen({super.key, this.embedded = false});

  @override
  State<WorkerJobsScreen> createState() => _WorkerJobsScreenState();
}

class _WorkerJobsScreenState extends State<WorkerJobsScreen> {
  String _group = 'TODO';
  late Future<List<ComplaintSummary>> _future = HelpdeskApi.instance.jobs(_group);
  String? _busyId;

  Future<void> _reload() async {
    final next = HelpdeskApi.instance.jobs(_group);
    setState(() => _future = next);
    await next.catchError((_) => <ComplaintSummary>[]);
  }

  void _pick(String group) {
    setState(() {
      _group = group;
      _future = HelpdeskApi.instance.jobs(group);
    });
  }

  Future<void> _start(ComplaintSummary c) async {
    setState(() => _busyId = c.complaintId);
    try {
      await HelpdeskApi.instance.start(c.complaintId);
      if (mounted) await _reload();
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busyId = null);
    }
  }

  Future<void> _fixed(ComplaintSummary c) async {
    final done = await Navigator.of(context).push<bool>(
        MaterialPageRoute(builder: (_) => ResolveJobScreen(complaintId: c.complaintId, number: c.number)));
    if (done == true && mounted) _reload();
  }

  Future<void> _open(ComplaintSummary c) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => ComplaintDetailScreen(complaintId: c.complaintId)));
    if (mounted) _reload();
  }

  static String _due(DateTime? due) {
    if (due == null) return '';
    final left = due.difference(DateTime.now());
    if (left.isNegative) return trs('Time limit passed');
    if (left.inHours < 1) return trs('Due in {0} min').replaceAll('{0}', '${left.inMinutes}');
    return trs('Due in {0} h').replaceAll('{0}', '${left.inHours}');
  }

  Widget _jobCard(ComplaintSummary c) {
    final busy = _busyId == c.complaintId;
    final due = _due(c.dueAt);
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.sm),
      child: JanCard(
        borderRadius: JanRadius.mdAll,
        onTap: () => _open(c),
        semanticLabel: '${c.number}, ${c.title}',
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                CategoryTile(code: c.categoryCode),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(c.title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                      Text([c.number, c.unitLabel, trs(locationLabel(c.commonArea))].join('  |  '),
                          style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            Wrap(
              spacing: JanSpace.xs,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                HelpdeskStatusChip(status: c.status),
                if (due.isNotEmpty)
                  Row(mainAxisSize: MainAxisSize.min, children: [
                    const Icon(Icons.schedule_rounded, size: 16, color: JanColors.muted),
                    const SizedBox(width: 4),
                    Text(due, style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600,
                        color: c.escalated ? JanColors.error : JanColors.muted)),
                  ]),
              ],
            ),
            if (c.status == HelpdeskStatus.assigned || c.status == HelpdeskStatus.inProgress) ...[
              const SizedBox(height: JanSpace.sm),
              if (busy)
                const LinearProgressIndicator()
              else if (c.status == HelpdeskStatus.assigned)
                FilledButton.icon(
                  onPressed: () => _start(c),
                  icon: const Icon(Icons.play_arrow_rounded),
                  label: const Text('Start work'),
                )
              else
                OutlinedButton.icon(
                  onPressed: () => _fixed(c),
                  icon: const Icon(Icons.check_rounded),
                  label: const Text('Mark as fixed'),
                ),
            ],
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final body = RefreshIndicator(
      onRefresh: _reload,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.lg),
        children: [
          Wrap(spacing: JanSpace.xs, children: [
            HelpdeskFilterChip(label: 'To do', selected: _group == 'TODO', onTap: () => _pick('TODO')),
            HelpdeskFilterChip(label: 'Done', selected: _group == 'DONE', onTap: () => _pick('DONE')),
          ]),
          const SizedBox(height: JanSpace.sm),
          FutureBuilder<List<ComplaintSummary>>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
              if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
              final jobs = snapshot.data!;
              if (jobs.isEmpty) {
                return JanEmptyState(
                  icon: Icons.engineering_outlined,
                  title: _group == 'TODO' ? 'No jobs right now' : 'No finished jobs yet',
                  message: _group == 'TODO'
                      ? 'The maintenance team gives you jobs; they appear here.'
                      : 'Jobs you mark as fixed appear here.',
                );
              }
              return Column(children: [for (final c in jobs) _jobCard(c)]);
            },
          ),
        ],
      ),
    );
    if (widget.embedded) return body;
    return JanPage(title: 'My jobs', body: body, maxWidth: 760);
  }
}

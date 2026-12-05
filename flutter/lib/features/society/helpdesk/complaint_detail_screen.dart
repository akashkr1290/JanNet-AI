import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'helpdesk_api.dart';
import 'helpdesk_staff_sheets.dart';
import 'helpdesk_widgets.dart';
import 'resolve_job_screen.dart';

/// One helpdesk complaint for whoever may see it (Figma "Resident: Complaint
/// detail"): progress steps, category (and whether AI set it), description,
/// worker, before and after photos, history, and only the buttons the server
/// says this person may use.
class ComplaintDetailScreen extends StatefulWidget {
  final String complaintId;
  const ComplaintDetailScreen({super.key, required this.complaintId});

  @override
  State<ComplaintDetailScreen> createState() => _ComplaintDetailScreenState();
}

class _ComplaintDetailScreenState extends State<ComplaintDetailScreen> {
  ComplaintDetail? _complaint;
  Object? _loadError;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loadError = null);
    try {
      final c = await HelpdeskApi.instance.detail(widget.complaintId);
      if (mounted) setState(() => _complaint = c);
    } catch (e) {
      if (mounted) setState(() => _loadError = e);
    }
  }

  /// Runs an action that returns the updated complaint.
  Future<void> _run(Future<ComplaintDetail> Function() action, String done) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final updated = await action();
      if (!mounted) return;
      setState(() => _complaint = updated);
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _close(ComplaintDetail c) async {
    final result = await showDialog<(int?, String)>(context: context, builder: (_) => const _CloseDialog());
    if (result == null) return;
    await _run(() => HelpdeskApi.instance.close(c.complaintId, rating: result.$1, comment: result.$2),
        trs('Complaint closed. Thank you.'));
  }

  Future<void> _reopen(ComplaintDetail c) async {
    final reason = await showDialog<String>(context: context, builder: (_) => const _ReopenDialog());
    if (reason == null) return;
    await _run(() => HelpdeskApi.instance.reopen(c.complaintId, reason), trs('Complaint reopened'));
  }

  Future<void> _cancel(ComplaintDetail c) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Cancel this complaint?'),
        content: const Text('The maintenance team will not work on it.'),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Keep it')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Cancel complaint')),
        ],
      ),
    );
    if (ok == true) await _run(() => HelpdeskApi.instance.cancel(c.complaintId), trs('Complaint cancelled'));
  }


  Future<void> _setCategory(ComplaintDetail c) async {
    final code = await showCategoryPicker(context, current: c.categoryCode);
    if (code == null) return;
    await _run(() => HelpdeskApi.instance.setCategory(c.complaintId, code), trs('Category saved'));
  }

  Future<void> _assign(ComplaintDetail c) async {
    final worker = await showAssignWorker(context, c);
    if (worker == null) return;
    await _run(() => HelpdeskApi.instance.assign(c.complaintId, worker.membershipId),
        trs('Assigned to {0}').replaceAll('{0}', worker.name));
  }

  Future<void> _start(ComplaintDetail c) =>
      _run(() => HelpdeskApi.instance.start(c.complaintId), trs('Work started'));

  Future<void> _resolve(ComplaintDetail c) async {
    final done = await Navigator.of(context)
        .push<bool>(MaterialPageRoute(builder: (_) => ResolveJobScreen(complaintId: c.complaintId, number: c.number)));
    if (done == true && mounted) await _load();
  }

  List<Widget> _actionButtons(ComplaintDetail c) {
    final a = c.actions;
    return [
      if (a.canStart)
        FilledButton.icon(
          onPressed: _busy ? null : () => _start(c),
          icon: const Icon(Icons.play_arrow_rounded),
          label: const Text('Start work'),
        ),
      if (a.canResolve && a.canStart)
        OutlinedButton.icon(
          onPressed: _busy ? null : () => _resolve(c),
          icon: const Icon(Icons.check_rounded),
          label: const Text('Mark as fixed'),
        )
      else if (a.canResolve)
        FilledButton.icon(
          onPressed: _busy ? null : () => _resolve(c),
          icon: const Icon(Icons.check_rounded),
          label: const Text('Mark as fixed'),
        ),
      if (a.canSetCategory && c.status == HelpdeskStatus.needsCategory)
        FilledButton.icon(
          onPressed: _busy ? null : () => _setCategory(c),
          icon: const Icon(Icons.category_outlined),
          label: const Text('Pick category'),
        ),
      if (a.canAssign)
        FilledButton.icon(
          onPressed: _busy ? null : () => _assign(c),
          icon: const Icon(Icons.engineering_outlined),
          label: Text(c.workerName == null ? 'Assign worker' : 'Change worker'),
        ),
      if (a.canSetCategory && c.status != HelpdeskStatus.needsCategory)
        OutlinedButton.icon(
          onPressed: _busy ? null : () => _setCategory(c),
          icon: const Icon(Icons.category_outlined),
          label: const Text('Change category'),
        ),
      if (a.canClose)
        FilledButton.icon(
          onPressed: _busy ? null : () => _close(c),
          icon: const Icon(Icons.check_circle_outline),
          label: const Text('Fixed, close complaint'),
        ),
      if (a.canReopen)
        OutlinedButton.icon(
          onPressed: _busy ? null : () => _reopen(c),
          icon: const Icon(Icons.replay_rounded),
          label: const Text('Not fixed, reopen'),
        ),
      if (a.canCancel)
        OutlinedButton.icon(
          onPressed: _busy ? null : () => _cancel(c),
          icon: const Icon(Icons.close_rounded),
          label: const Text('Cancel complaint'),
        ),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final c = _complaint;
    if (c == null) {
      return JanPage(
        title: 'Complaint',
        body: _loadError != null
            ? JanErrorState(message: _loadError.toString(), onRetry: _load)
            : const JanLoadingView(),
      );
    }
    final buttons = _actionButtons(c);
    return JanPage(
      title: c.number,
      maxWidth: 760,
      bottomBar: buttons.isEmpty
          ? null
          : SafeArea(
              top: false,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.sm, JanSpace.md, JanSpace.md),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (_busy) const LinearProgressIndicator(),
                    if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.xs)],
                    for (final b in buttons) Padding(padding: const EdgeInsets.only(top: JanSpace.xs), child: b),
                  ],
                ),
              ),
            ),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.lg),
          children: [
            _ProgressCard(complaint: c),
            if (c.aiSummary != null || (c.raisedByName != null)) ...[
              const SizedBox(height: JanSpace.sm),
              _StaffNote(complaint: c),
            ],
            if (c.workerName != null) ...[
              const SizedBox(height: JanSpace.sm),
              _WorkerCard(complaint: c),
            ],
            if (c.photos.isNotEmpty) ...[
              const SizedBox(height: JanSpace.sm),
              JanCard(
                borderRadius: JanRadius.mdAll,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text('Before and after', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
                    const SizedBox(height: JanSpace.xs),
                    PhotoStrip(photos: c.beforePhotos, label: 'Photo from the resident'),
                    if (c.afterPhotos.isNotEmpty) ...[
                      const SizedBox(height: JanSpace.xs),
                      const Text('After the work', style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                      const SizedBox(height: 4),
                      PhotoStrip(photos: c.afterPhotos, label: 'Photo from the worker'),
                    ],
                  ],
                ),
              ),
            ],
            if (c.rating != null) ...[
              const SizedBox(height: JanSpace.sm),
              Row(
                children: [
                  const Text('Rating', style: TextStyle(fontWeight: FontWeight.w600)),
                  const SizedBox(width: JanSpace.xs),
                  for (var i = 1; i <= 5; i++)
                    Icon(i <= c.rating! ? Icons.star_rounded : Icons.star_border_rounded,
                        color: JanColors.amberDark, size: 22),
                ],
              ),
            ],
            const JanSectionHeader(title: 'History'),
            for (final e in c.history.reversed) _HistoryRow(event: e),
          ],
        ),
      ),
    );
  }
}

class _ProgressCard extends StatelessWidget {
  final ComplaintDetail complaint;
  const _ProgressCard({required this.complaint});

  static const _steps = ['Filed', 'Assigned', 'Working', 'Resolved', 'Closed'];

  int get _reached => switch (complaint.status) {
        HelpdeskStatus.assigned => 1,
        HelpdeskStatus.inProgress => 2,
        HelpdeskStatus.resolved => 3,
        HelpdeskStatus.closed => 4,
        _ => 0,
      };

  @override
  Widget build(BuildContext context) {
    final c = complaint;
    final cancelled = c.status == HelpdeskStatus.cancelled;
    return JanCard(
      borderRadius: JanRadius.mdAll,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              HelpdeskStatusChip(status: c.status),
              if (c.escalated) ...[const SizedBox(width: 6), HelpdeskStatusChip(status: c.status, pastLimit: true)],
              const Spacer(),
              if (c.categoryName != null) ...[
                if (c.categoryByAi) const Icon(Icons.auto_awesome, size: 16, color: JanColors.primary),
                const SizedBox(width: 4),
                Flexible(
                  child: Text(
                    c.categoryByAi
                        ? '{0}, set by AI'.replaceAll('{0}', trs(c.categoryName!))
                        : c.categoryName!,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600, color: JanColors.primary),
                  ),
                ),
              ],
            ],
          ),
          if (!cancelled) ...[
            const SizedBox(height: JanSpace.sm),
            Row(
              children: [
                for (var i = 0; i < _steps.length; i++)
                  Expanded(
                    child: Column(
                      children: [
                        Icon(i <= _reached ? Icons.circle : Icons.circle_outlined,
                            size: 14, color: i <= _reached ? JanColors.teal : JanColors.border),
                        const SizedBox(height: 6),
                        Text(_steps[i],
                            textAlign: TextAlign.center,
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: i <= _reached ? FontWeight.w700 : FontWeight.w400,
                              color: i <= _reached ? JanColors.teal : JanColors.muted,
                            )),
                      ],
                    ),
                  ),
              ],
            ),
          ],
          const SizedBox(height: JanSpace.sm),
          Text(c.description, style: const TextStyle(fontSize: 15, height: 1.4)),
          const SizedBox(height: JanSpace.xs),
          Text('${c.unitLabel}  |  ${trs(locationLabel(c.commonArea))}',
              style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
          if (c.createdAt != null)
            Text('Filed {0}'.replaceAll('{0}', timeAgo(c.createdAt)),
                style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
          if (c.reopenCount > 0)
            Text('Reopened {0} times'.replaceAll('{0}', '${c.reopenCount}'),
                style: const TextStyle(fontSize: 12.5, color: JanColors.amberDark)),
        ],
      ),
    );
  }
}

/// For the maintenance team and Society Admin: who filed it and AI's summary.
class _StaffNote extends StatelessWidget {
  final ComplaintDetail complaint;
  const _StaffNote({required this.complaint});

  @override
  Widget build(BuildContext context) {
    final c = complaint;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (c.raisedByName != null)
          Text('Filed by {0}'.replaceAll('{0}', c.raisedByName!),
              style: const TextStyle(fontSize: 13, color: JanColors.muted)),
        if (c.aiSummary != null) ...[
          const SizedBox(height: 6),
          AiNote(
            text: c.aiConfidence == null
                ? c.aiSummary!
                : '${c.aiSummary!} (${(c.aiConfidence! * 100).round()}%)',
            background: c.status == HelpdeskStatus.needsCategory ? JanColors.amberLight : JanColors.primaryLight,
            foreground: c.status == HelpdeskStatus.needsCategory ? JanColors.amberDark : JanColors.navy,
          ),
        ],
      ],
    );
  }
}

class _WorkerCard extends StatelessWidget {
  final ComplaintDetail complaint;
  const _WorkerCard({required this.complaint});

  @override
  Widget build(BuildContext context) {
    final c = complaint;
    return JanCard(
      borderRadius: JanRadius.mdAll,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
            child: const Icon(Icons.person_rounded, color: JanColors.teal),
          ),
          const SizedBox(width: JanSpace.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(c.workerName!, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                if (c.resolutionNote != null)
                  Text('"${c.resolutionNote!}"', style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                if (c.dueAt != null && c.status != HelpdeskStatus.resolved && c.status != HelpdeskStatus.closed)
                  Text('Due {0}'.replaceAll('{0}', _due(c.dueAt!)),
                      style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
              ],
            ),
          ),
        ],
      ),
    );
  }

  static String _due(DateTime due) {
    final left = due.difference(DateTime.now());
    if (left.isNegative) return trs('time limit passed');
    if (left.inHours < 1) return trs('in {0} min').replaceAll('{0}', '${left.inMinutes}');
    return trs('in {0} h').replaceAll('{0}', '${left.inHours}');
  }
}

class _HistoryRow extends StatelessWidget {
  final ComplaintEvent event;
  const _HistoryRow({required this.event});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.sm),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Padding(
            padding: EdgeInsets.only(top: 4),
            child: Icon(Icons.circle, size: 10, color: JanColors.primary),
          ),
          const SizedBox(width: JanSpace.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(event.label, style: const TextStyle(fontWeight: FontWeight.w600)),
                if (event.note != null) Text(event.note!, style: const TextStyle(color: JanColors.muted)),
                Text(timeAgo(event.at), style: const TextStyle(fontSize: 12, color: JanColors.muted)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Close: optional 1-5 stars and comment. Returns (rating, comment).
class _CloseDialog extends StatefulWidget {
  const _CloseDialog();

  @override
  State<_CloseDialog> createState() => _CloseDialogState();
}

class _CloseDialogState extends State<_CloseDialog> {
  int? _rating;
  final _comment = TextEditingController();

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Is it fixed?'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('Rate the work (optional)'),
          const SizedBox(height: JanSpace.xs),
          Row(
            children: [
              for (var i = 1; i <= 5; i++)
                IconButton(
                  tooltip: trs('{0} stars').replaceAll('{0}', '$i'),
                  onPressed: () => setState(() => _rating = i),
                  icon: Icon(
                    _rating != null && i <= _rating! ? Icons.star_rounded : Icons.star_border_rounded,
                    color: JanColors.amberDark,
                  ),
                ),
            ],
          ),
          TextField(
            controller: _comment,
            maxLength: 500,
            decoration: InputDecoration(labelText: trs('Comment (optional)')),
          ),
        ],
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Not now')),
        FilledButton(
          onPressed: () => Navigator.of(context).pop((_rating, _comment.text)),
          child: const Text('Close complaint'),
        ),
      ],
    );
  }
}

/// Reopen: the reason is required. Returns the reason.
class _ReopenDialog extends StatefulWidget {
  const _ReopenDialog();

  @override
  State<_ReopenDialog> createState() => _ReopenDialogState();
}

class _ReopenDialogState extends State<_ReopenDialog> {
  final _reason = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('What is still wrong?'),
      content: TextField(
        controller: _reason,
        autofocus: true,
        maxLength: 500,
        minLines: 2,
        maxLines: 4,
        decoration: InputDecoration(errorText: _error == null ? null : trs(_error!)),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Back')),
        FilledButton(
          onPressed: () {
            if (_reason.text.trim().isEmpty) {
              setState(() => _error = 'Tell the team what is still wrong');
              return;
            }
            Navigator.of(context).pop(_reason.text.trim());
          },
          child: const Text('Reopen'),
        ),
      ],
    );
  }
}

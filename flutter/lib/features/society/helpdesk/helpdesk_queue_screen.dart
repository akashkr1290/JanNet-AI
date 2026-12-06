import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'complaint_detail_screen.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';

/// Maintenance team and Society Admin: every complaint of the society
/// (Figma "Maintenance: Queue"). Needs category first, then the oldest; a
/// filter shows only complaints past their time limit.
class HelpdeskQueueScreen extends StatefulWidget {
  final bool embedded;
  const HelpdeskQueueScreen({super.key, this.embedded = false});

  @override
  State<HelpdeskQueueScreen> createState() => _HelpdeskQueueScreenState();
}

class _HelpdeskQueueScreenState extends State<HelpdeskQueueScreen> {
  static const _filters = <(String, String, bool)>[
    ('ACTIVE', 'All open', false),
    ('NEEDS_CATEGORY', 'Needs category', false),
    ('OPEN', 'Open', false),
    ('ASSIGNED', 'Assigned', false),
    ('IN_PROGRESS', 'In progress', false),
    ('ACTIVE', 'Past time limit', true),
    ('RESOLVED', 'Resolved', false),
    ('ALL', 'All', false),
  ];

  int _filter = 0;
  late Future<List<ComplaintSummary>> _future;
  List<ComplaintSummary> _active = const [];

  @override
  void initState() {
    super.initState();
    _future = _load();
  }

  Future<List<ComplaintSummary>> _load() async {
    final (status, _, escalated) = _filters[_filter];
    final list = await HelpdeskApi.instance.queue(status: status, escalated: escalated);
    if (status == 'ACTIVE' && !escalated && mounted) setState(() => _active = list);
    return list;
  }

  Future<void> _reload() async {
    final next = _load();
    setState(() => _future = next);
    await next.catchError((_) => <ComplaintSummary>[]);
  }

  void _pick(int index) {
    setState(() {
      _filter = index;
      _future = _load();
    });
  }

  int? _count(int index) {
    final (status, _, escalated) = _filters[index];
    if (_active.isEmpty) return null;
    if (escalated) return _active.where((c) => c.escalated).length;
    if (status == 'NEEDS_CATEGORY' || status == 'OPEN') return _active.where((c) => c.status == status).length;
    return null;
  }

  Future<void> _open(ComplaintSummary c) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => ComplaintDetailScreen(complaintId: c.complaintId)));
    if (mounted) _reload();
  }

  @override
  Widget build(BuildContext context) {
    final body = RefreshIndicator(
      onRefresh: _reload,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.lg),
        children: [
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (var i = 0; i < _filters.length; i++)
                HelpdeskFilterChip(label: _filters[i].$2, selected: _filter == i, count: _count(i), onTap: () => _pick(i)),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          FutureBuilder<List<ComplaintSummary>>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
              if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
              final items = snapshot.data!;
              if (items.isEmpty) {
                return const JanEmptyState(
                  icon: Icons.task_alt_rounded,
                  title: 'Nothing waiting',
                  message: 'New complaints from residents appear here.',
                );
              }
              return Column(children: [for (final c in items) ComplaintCard(complaint: c, onTap: () => _open(c))]);
            },
          ),
        ],
      ),
    );
    if (widget.embedded) return body;
    return JanPage(title: trs('Helpdesk queue'), body: body, maxWidth: 900);
  }
}

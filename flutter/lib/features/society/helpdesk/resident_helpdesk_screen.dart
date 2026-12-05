import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'complaint_detail_screen.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';
import 'new_complaint_screen.dart';

/// Resident: my helpdesk complaints in this society (Figma "Resident: Helpdesk").
/// Filters Active / Resolved / Closed, a tip about writing in any language and
/// a "New complaint" button.
class ResidentHelpdeskScreen extends StatefulWidget {
  final bool embedded;
  const ResidentHelpdeskScreen({super.key, this.embedded = false});

  @override
  State<ResidentHelpdeskScreen> createState() => _ResidentHelpdeskScreenState();
}

class _ResidentHelpdeskScreenState extends State<ResidentHelpdeskScreen> {
  static const _groups = {'ACTIVE': 'Active', 'RESOLVED': 'Resolved', 'CLOSED': 'Closed'};
  String _group = 'ACTIVE';
  late Future<List<ComplaintSummary>> _future;

  @override
  void initState() {
    super.initState();
    _future = HelpdeskApi.instance.mine(_group);
  }

  Future<void> _reload() async {
    final next = HelpdeskApi.instance.mine(_group);
    setState(() => _future = next);
    await next.catchError((_) => <ComplaintSummary>[]);
  }

  void _pick(String group) {
    setState(() {
      _group = group;
      _future = HelpdeskApi.instance.mine(group);
    });
  }

  Future<void> _open(ComplaintSummary c) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => ComplaintDetailScreen(complaintId: c.complaintId)));
    if (mounted) _reload();
  }

  Future<void> _new() async {
    final filed = await Navigator.of(context).push<ComplaintDetail>(
        MaterialPageRoute(builder: (_) => const NewComplaintScreen()));
    if (filed == null || !mounted) return;
    _pick('ACTIVE');
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(filed.categoryName == null
          ? '{0} sent. The maintenance team will pick the category.'.replaceAll('{0}', filed.number)
          : '{0} sent to the {1} team.'
              .replaceAll('{0}', filed.number)
              .replaceAll('{1}', trs(filed.categoryName!))),
    ));
  }

  @override
  Widget build(BuildContext context) {
    final list = RefreshIndicator(
      onRefresh: _reload,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, 96),
        children: [
          Wrap(
            spacing: JanSpace.xs,
            children: [
              for (final e in _groups.entries)
                HelpdeskFilterChip(label: e.value, selected: _group == e.key, onTap: () => _pick(e.key)),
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
                return JanEmptyState(
                  icon: Icons.handyman_outlined,
                  title: _group == 'ACTIVE' ? 'No open complaints' : 'Nothing here yet',
                  message: _group == 'ACTIVE'
                      ? 'Something broken at home or in the society? File a complaint and track it here.'
                      : 'Complaints move here when they are fixed or closed.',
                );
              }
              return Column(children: [for (final c in items) ComplaintCard(complaint: c, onTap: () => _open(c))]);
            },
          ),
          const SizedBox(height: JanSpace.xs),
          const AiNote(
            text: 'Write in your own language. JanNet AI reads your words and photo and sends it to the right team.',
            background: JanColors.primaryLight,
            foreground: JanColors.navy,
          ),
        ],
      ),
    );
    final button = FloatingActionButton.extended(
      heroTag: 'new-helpdesk-complaint',
      onPressed: _new,
      icon: const Icon(Icons.add_rounded),
      label: const Text('New complaint'),
    );
    if (!widget.embedded) {
      return JanPage(title: 'Helpdesk', body: list, floatingActionButton: button, maxWidth: 760);
    }
    return Stack(
      children: [
        Positioned.fill(child: list),
        Positioned(right: JanSpace.md, bottom: JanSpace.md, child: button),
      ],
    );
  }
}

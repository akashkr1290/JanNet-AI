import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'helpdesk_api.dart';

/// Maintenance team, a tab of the society home: the society's workers, their
/// trades and open jobs. The Society Admin sets the trades on
/// StaffCategoriesScreen.
class HelpdeskWorkersScreen extends StatefulWidget {
  const HelpdeskWorkersScreen({super.key});

  @override
  State<HelpdeskWorkersScreen> createState() => _HelpdeskWorkersScreenState();
}

class _HelpdeskWorkersScreenState extends State<HelpdeskWorkersScreen> {
  late Future<List<WorkerOption>> _future = HelpdeskApi.instance.workers();

  void _reload() => setState(() {
        _future = HelpdeskApi.instance.workers();
      });

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<WorkerOption>>(
      future: _future,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
        if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
        final workers = snapshot.data!;
        if (workers.isEmpty) {
          return const JanEmptyState(
            icon: Icons.engineering_outlined,
            title: 'No workers yet',
            message: 'The Society Admin invites workers under Manage Facility Staff.',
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
                  semanticLabel: w.name,
                  child: Row(
                    children: [
                      Container(
                        width: 40,
                        height: 40,
                        decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
                        child: Icon(Icons.engineering_rounded, color: JanColors.teal),
                      ),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(w.name, style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                            Text(
                              w.tradeNames.isEmpty ? trs('No trade set') : w.tradeNames.map(trs).join(', '),
                              style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                            ),
                            Text(
                              w.openJobs == 1 ? trs('1 open job') : trs('{0} open jobs').replaceAll('{0}', '${w.openJobs}'),
                              style: TextStyle(fontSize: 12.5, color: JanColors.muted),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
          ],
        );
      },
    );
  }
}

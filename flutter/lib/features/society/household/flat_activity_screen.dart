import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../gate/gate_api.dart';
import '../gate/gate_widgets.dart';
import '../gate/resident_visitors_screen.dart';
import '../helpdesk/complaint_detail_screen.dart';
import '../helpdesk/helpdesk_api.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../workforce/workforce_api.dart';
import 'household_api.dart';
import 'household_widgets.dart';

/// Visitors tab: my visitors, or for the owner of a rented flat the activity
/// to look at, or a note who decides.
class VisitorsTab extends StatefulWidget {
  const VisitorsTab({super.key});

  @override
  State<VisitorsTab> createState() => _VisitorsTabState();
}

class _VisitorsTabState extends State<VisitorsTab> {
  late Future<List<Home>> _future = HouseholdApi.instance.mine();

  @override
  Widget build(BuildContext context) => FutureBuilder<List<Home>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) {
            return JanErrorState(
              message: snapshot.error.toString(),
              onRetry: () => setState(() {
                _future = HouseholdApi.instance.mine();
              }),
            );
          }
          final homes = snapshot.data!;
          final watched = homes.where((h) => h.mayWatch).toList();
          if (homes.isEmpty || homes.any((h) => h.atHome)) return const ResidentVisitorsScreen(embedded: true);
          if (watched.isNotEmpty) return FlatActivityScreen(home: watched.first, embedded: true);
          return Padding(
            padding: const EdgeInsets.all(JanSpace.md),
            child: JanBanner(
                message: homes.first.rentedOut
                    ? 'The flat is rented out. The tenant decides about visitors.'
                    : 'The owner lives in this flat and decides about visitors.'),
          );
        },
      );
}

/// Repairs inside a rented flat, for its owner to look at.
class FlatRepairs extends StatefulWidget {
  final String unitId;
  final Future<List<ComplaintSummary>> Function(String unitId)? load;
  const FlatRepairs({super.key, required this.unitId, this.load});

  @override
  State<FlatRepairs> createState() => _FlatRepairsState();
}

class _FlatRepairsState extends State<FlatRepairs> {
  late final Future<List<ComplaintSummary>> _future = (widget.load ?? HelpdeskApi.instance.ofFlat)(widget.unitId);

  @override
  Widget build(BuildContext context) => FutureBuilder<List<ComplaintSummary>>(
        future: _future,
        builder: (context, snapshot) => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const JanSectionHeader(title: 'Repairs in the flat'),
            if (snapshot.hasError)
              Text('Could not load the repairs.', style: TextStyle(color: JanColors.muted))
            else if (snapshot.data?.isEmpty ?? false)
              Text('No repairs in the last 12 months.', style: TextStyle(color: JanColors.muted)),
            for (final c in snapshot.data ?? const <ComplaintSummary>[])
              ComplaintCard(
                complaint: c,
                onTap: () => Navigator.of(context)
                    .push(MaterialPageRoute(builder: (_) => ComplaintDetailScreen(complaintId: c.complaintId))),
              ),
          ],
        ),
      );
}

/// Owner or co-owner of a rented flat: who came and left, daily help and
/// vehicles. There is nothing to press here on purpose.
class FlatActivityScreen extends StatefulWidget {
  final Home home;
  final bool embedded;
  final Future<FlatActivity> Function(String unitId, int days)? load;
  const FlatActivityScreen({super.key, required this.home, this.embedded = false, this.load});

  @override
  State<FlatActivityScreen> createState() => _FlatActivityScreenState();
}

class _FlatActivityScreenState extends State<FlatActivityScreen> {
  int _days = 7;
  late Future<FlatActivity> _future = _load();

  Future<FlatActivity> _load() => (widget.load ?? HouseholdApi.instance.activity)(widget.home.unitId, _days);

  void _reload() => setState(() {
        _future = _load();
      });

  static String _when(DateTime? t) => t == null ? '' : '${dayLabel(t.toLocal())}, ${clockTime(t)}';

  Widget _row(IconData icon, String title, List<String> lines, {String? state}) => JanCard(
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            GateTile(icon: icon, size: 44),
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
            if (state != null)
              Text(state, style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: JanColors.teal)),
          ],
        ),
      );

  Widget _visitor(GateEntry e) => _row(
        gateKindIcon(e.kind),
        e.displayName,
        [
          [trs(GateKind.label(e.kind)), if (e.company != null) e.company!, if (e.vehiclePlate != null) e.vehiclePlate!]
              .join('  |  '),
          e.enteredAt == null
              ? trs('Came {0}').replaceAll('{0}', _when(e.createdAt))
              : trs('In {0}').replaceAll('{0}', _when(e.enteredAt)),
          if (e.exitedAt != null) trs('Out {0}').replaceAll('{0}', _when(e.exitedAt)),
          if (e.decidedByName != null) trs('Decided by {0}').replaceAll('{0}', e.decidedByName!),
        ],
        state: GateStatus.label(e.status),
      );

  List<Widget> _sections(FlatActivity a) => [
        if (widget.load == null) FlatRepairs(unitId: widget.home.unitId),
        const JanSectionHeader(title: 'Visitors'),
        if (a.visitors.isEmpty) Text('Nobody came in these days.', style: TextStyle(color: JanColors.muted)),
        for (final e in a.visitors) Padding(padding: const EdgeInsets.only(bottom: JanSpace.xs), child: _visitor(e)),
        const JanSectionHeader(title: 'Daily help'),
        if (a.helpers.isEmpty) Text('No daily help.', style: TextStyle(color: JanColors.muted)),
        for (final h in a.helpers)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: _row(
              Icons.person_outline_rounded,
              h.name,
              [
                trs(HelperKind.label(h.kind)),
                if (h.lastInAt != null) trs('In {0}').replaceAll('{0}', _when(h.lastInAt)),
                if (!h.inside && h.lastOutAt != null) trs('Out {0}').replaceAll('{0}', _when(h.lastOutAt)),
              ],
              state: h.inside ? 'Inside' : null,
            ),
          ),
        const JanSectionHeader(title: 'Vehicles'),
        if (a.vehicles.isEmpty) Text('No vehicles.', style: TextStyle(color: JanColors.muted)),
        for (final v in a.vehicles)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: _row(
              v.vehicleType == 'BIKE' ? Icons.two_wheeler_rounded : Icons.directions_car_outlined,
              v.display,
              [
                [trs(ResidentVehicle.typeLabel(v.vehicleType)), if (v.note != null) v.note!].join('  |  '),
              ],
            ),
          ),
      ];

  @override
  Widget build(BuildContext context) {
    final body = FutureBuilder<FlatActivity>(
      future: _future,
      builder: (context, snapshot) {
        final data = snapshot.data;
        return RefreshIndicator(
          onRefresh: () async => _reload(),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(widget.home.unitLabel,
                        style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
                  ),
                  const RoleChip.text('View only'),
                ],
              ),
              const SizedBox(height: JanSpace.xs),
              Text('Your tenant decides about all of this. If something looks illegal, tell the Society Admin or the police.',
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.sm),
              Wrap(
                spacing: JanSpace.xs,
                children: [
                  for (final (days, label) in const [(1, 'Last 24 hours'), (7, '7 days'), (30, '30 days')])
                    ChoiceChip(
                      label: Text(label),
                      selected: _days == days,
                      onSelected: (_) {
                        _days = days;
                        _reload();
                      },
                    ),
                ],
              ),
              if (snapshot.connectionState != ConnectionState.done)
                const SizedBox(height: 160, child: JanLoadingView())
              else if (snapshot.hasError || data == null)
                JanErrorState(message: snapshot.error.toString(), onRetry: _reload)
              else
                ..._sections(data),
            ],
          ),
        );
      },
    );
    return widget.embedded ? body : JanPage(title: 'Flat activity', maxWidth: 760, body: body);
  }
}

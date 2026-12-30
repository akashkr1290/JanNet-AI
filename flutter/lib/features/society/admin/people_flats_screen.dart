import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../gate/gate_widgets.dart' show openExternal;
import '../helpdesk/complaint_detail_screen.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import '../society_members_screen.dart';
import '../society_units_screen.dart';
import 'admin_api.dart';

/// "Owner lives here | 4 people | 1 vehicle".
String flatLine(FlatInfo f) => [
      if (f.empty)
        trs('Nobody has joined yet')
      else if (f.rentedOut)
        f.rentedUntil == null
            ? trs('Rented out')
            : trs('Rented out until {0}').replaceAll('{0}', dayLabel(f.rentedUntil))
      else
        trs('Owner lives here'),
      if (!f.empty) trs(f.people.length == 1 ? '1 person' : '{0} people').replaceAll('{0}', '${f.people.length}'),
      if (f.vehicles.isNotEmpty)
        trs(f.vehicles.length == 1 ? '1 vehicle' : '{0} vehicles').replaceAll('{0}', '${f.vehicles.length}'),
    ].join('  |  ');

/// Society Admin, tab People: every flat, searched by number, name or vehicle.
class PeopleFlatsScreen extends StatefulWidget {
  final Future<List<FlatInfo>> Function()? load;
  const PeopleFlatsScreen({super.key, this.load});

  @override
  State<PeopleFlatsScreen> createState() => _PeopleFlatsScreenState();
}

class _PeopleFlatsScreenState extends State<PeopleFlatsScreen> {
  static final _filters = <(String, bool Function(FlatInfo))>[
    ('All', (_) => true),
    ('Rented out', (f) => f.rentedOut),
    ('Unpaid bills', (f) => f.due > 0),
    ('Nobody joined', (f) => f.empty),
  ];

  final _words = TextEditingController();
  int _filter = 0;
  late Future<List<FlatInfo>> _future = _load();

  Future<List<FlatInfo>> _load() => (widget.load ?? AdminApi.instance.flats)();

  void _reload() => setState(() {
        _future = _load();
      });

  @override
  void dispose() {
    _words.dispose();
    super.dispose();
  }

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload();
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<List<FlatInfo>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          final all = snapshot.data!;
          final shown = all.where((f) => _filters[_filter].$2(f) && f.matches(_words.text)).toList();
          final head = [
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                OutlinedButton.icon(
                    onPressed: () => _open(const SocietyMembersScreen()),
                    icon: const Icon(Icons.how_to_reg_outlined),
                    label: const Text('Requests')),
                OutlinedButton.icon(
                    onPressed: () => _open(const SocietyMembersScreen(requests: false)),
                    icon: const Icon(Icons.groups_outlined),
                    label: const Text('Members')),
                OutlinedButton.icon(
                    onPressed: () => _open(const SocietyUnitsScreen()),
                    icon: const Icon(Icons.apartment_outlined),
                    label: const Text('Blocks and units')),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _words,
              onChanged: (_) => setState(() {}),
              decoration: InputDecoration(
                  labelText: trs('Flat, name or vehicle number'), prefixIcon: const Icon(Icons.search_rounded)),
            ),
            const SizedBox(height: JanSpace.sm),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                for (final (i, (label, test)) in _filters.indexed)
                  HelpdeskFilterChip(
                      label: label,
                      count: i == 0 ? null : all.where(test).length,
                      selected: _filter == i,
                      onTap: () => setState(() => _filter = i)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            if (all.isEmpty)
              Text('Add your blocks and flats first.', style: TextStyle(color: JanColors.muted))
            else if (shown.isEmpty)
              Text('Nothing found.', style: TextStyle(color: JanColors.muted)),
          ];
          return RefreshIndicator(
            onRefresh: () async => _reload(),
            child: ListView.builder(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
              itemCount: head.length + shown.length,
              itemBuilder: (_, i) {
                if (i < head.length) return head[i];
                final f = shown[i - head.length];
                return LivingRow(
                  icon: Icons.apartment_outlined,
                  title: f.label,
                  lines: [flatLine(f)],
                  onTap: () => _open(FlatDetailScreen(unitId: f.unitId, label: f.label)),
                  trailing: f.due == 0
                      ? Icon(Icons.chevron_right_rounded, color: JanColors.muted)
                      : Text(trs('{0} due').replaceAll('{0}', rupees(f.due)),
                          style: TextStyle(
                              fontWeight: FontWeight.w700, color: f.lateBills > 0 ? JanColors.error : JanColors.amberDark)),
                );
              },
            ),
          );
        },
      );
}

/// Society Admin: one flat with mobile numbers, vehicles, dues and open repairs.
class FlatDetailScreen extends StatefulWidget {
  final String unitId;
  final String label;
  final Future<FlatPage> Function()? loadPage;
  const FlatDetailScreen({super.key, required this.unitId, required this.label, this.loadPage});

  @override
  State<FlatDetailScreen> createState() => _FlatDetailScreenState();
}

class _FlatDetailScreenState extends LivingState<FlatDetailScreen, FlatPage> {
  @override
  String get title => widget.label;

  @override
  Future<FlatPage> load() => widget.loadPage?.call() ?? AdminApi.instance.flat(widget.unitId);

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) reload();
  }

  Future<void> _call(String phone) async {
    if (!await openExternal(Uri(scheme: 'tel', path: phone)) && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(phone)));
    }
  }

  @override
  List<Widget> rows(FlatPage data) {
    final f = data.flat;
    return [
      Text(flatLine(f), style: TextStyle(color: JanColors.muted)),
      const SizedBox(height: JanSpace.sm),
      if (data.waitingRequests > 0)
        LivingRow(
          icon: Icons.how_to_reg_outlined,
          title: trs('{0} requests to join').replaceAll('{0}', '${data.waitingRequests}'),
          trailing: Icon(Icons.chevron_right_rounded, color: JanColors.muted),
          onTap: () => _open(const SocietyMembersScreen()),
        ),
      if (f.due > 0)
        LivingRow(
          icon: Icons.currency_rupee_rounded,
          title: trs('{0} due').replaceAll('{0}', rupees(f.due)),
          lines: [if (f.lateBills > 0) trs('{0} late bills').replaceAll('{0}', '${f.lateBills}')],
        ),
      const JanSectionHeader(title: 'People'),
      if (f.empty) Text('Nobody has joined yet', style: TextStyle(color: JanColors.muted)),
      for (final p in f.people)
        LivingRow(
          icon: Icons.person_outline_rounded,
          title: p.name,
          lines: [
            [
              trs(SocietyRole.label(p.role)),
              if (p.stayUntil != null) trs('until {0}').replaceAll('{0}', dayLabel(p.stayUntil)),
            ].join('  |  '),
          ],
          trailing: p.phone == null
              ? null
              : TextButton.icon(
                  onPressed: () => _call(p.phone!),
                  icon: const Icon(Icons.phone_outlined),
                  label: const Text('Call')),
        ),
      if (f.vehicles.isNotEmpty) const JanSectionHeader(title: 'Vehicles'),
      for (final v in f.vehicles) LivingRow(icon: Icons.directions_car_outlined, title: v),
      if (data.repairs.isNotEmpty) const JanSectionHeader(title: 'Open repairs'),
      for (final r in data.repairs)
        LivingRow(
          icon: Icons.handyman_outlined,
          title: r.text,
          lines: [timeAgo(r.createdAt)],
          trailing: Icon(Icons.chevron_right_rounded, color: JanColors.muted),
          onTap: () => _open(ComplaintDetailScreen(complaintId: r.complaintId)),
        ),
    ];
  }
}

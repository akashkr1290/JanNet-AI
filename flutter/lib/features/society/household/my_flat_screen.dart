import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../gate/my_vehicles_screen.dart';
import '../society_api.dart';
import 'add_person_screen.dart';
import 'household_api.dart';
import 'household_widgets.dart';
import 'person_screen.dart';

/// My flat: the people living there, requests that wait for me, open
/// invitations, and (owners) whether the flat is rented out.
class MyFlatScreen extends StatefulWidget {
  final bool embedded;
  const MyFlatScreen({super.key, this.embedded = false});

  @override
  State<MyFlatScreen> createState() => _MyFlatScreenState();
}

class _MyFlatScreenState extends State<MyFlatScreen> {
  late Future<(List<Home>, List<MemberInfo>)> _future = _load();
  bool _busy = false;
  String? _error;

  Future<(List<Home>, List<MemberInfo>)> _load() async {
    final homes = await HouseholdApi.instance.mine();
    // The Society Admin decides on the Members tab, with the proof.
    final decides = homes.any((h) => h.mayInvite.isNotEmpty) && !SocietySession.instance.isAdmin;
    return (homes, decides ? await SocietyApi.instance.members('PENDING') : const <MemberInfo>[]);
  }

  void _reload() => setState(() {
        _future = _load();
      });

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload();
  }

  Widget _person(Home home, HomePerson p) => PersonRow(
        name: p.me ? trs('You') : p.fullName,
        detail: [
          if (p.familyOf == 'TENANT') trs('Family of the tenant'),
          if (p.stayUntil != null) trs('Until {0}').replaceAll('{0}', dayLabel(p.stayUntil)),
          if (p.rights != null && !p.rights!.pay) trs('Cannot pay bills'),
          if (p.mobileLast4 != null && !p.me) '******${p.mobileLast4}',
        ].join('  |  '),
        role: p.role,
        onTap: p.mayChange ? () => _open(PersonScreen(home: home, person: p)) : null,
      );

  Widget _request(MemberInfo m) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              PersonRow(
                name: m.fullName,
                detail: [m.unitLabel ?? '', if (m.mobileLast4 != null) '******${m.mobileLast4}'].join('  |  '),
                role: m.role,
              ),
              const SizedBox(height: JanSpace.xs),
              Row(
                children: [
                  Expanded(
                    child: FilledButton(
                      onPressed: _busy
                          ? null
                          : () => _run(() => SocietyApi.instance.approve(m.membershipId), 'Request approved'),
                      child: const Text('Approve'),
                    ),
                  ),
                  const SizedBox(width: JanSpace.xs),
                  Expanded(
                    child: OutlinedButton(
                      style: OutlinedButton.styleFrom(foregroundColor: JanColors.error),
                      onPressed: _busy
                          ? null
                          : () => _run(() => SocietyApi.instance.reject(m.membershipId), 'Request rejected'),
                      child: const Text('Reject'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      );

  Widget _rented(Home home) => JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            SegmentedButton<bool>(
              segments: const [
                ButtonSegment(value: false, label: Text('I live here')),
                ButtonSegment(value: true, label: Text('Rented out')),
              ],
              selected: {home.rentedOut},
              onSelectionChanged: _busy
                  ? null
                  : (s) => _run(() => HouseholdApi.instance.setRentedOut(home.unitId, s.first), 'Saved'),
            ),
            const SizedBox(height: JanSpace.xs),
            Text(
                home.rentedOut
                    ? 'The gate asks your tenant, and you do not see their visitors. You keep the bills, the ledger and the notices.'
                    : 'The gate asks you and your tenant about visitors.',
                style: TextStyle(color: JanColors.muted)),
          ],
        ),
      );

  List<Widget> _home(Home home, bool several) => [
        if (several) JanPageHeading(title: home.unitLabel),
        JanSectionHeader(title: several ? 'People' : home.unitLabel),
        JanCard(
          child: Column(
            children: [
              for (final (i, p) in home.people.indexed) ...[if (i > 0) const Divider(height: 1), _person(home, p)],
            ],
          ),
        ),
        const SizedBox(height: JanSpace.sm),
        if (home.mayInvite.isNotEmpty)
          FilledButton.icon(
            onPressed: () => _open(AddPersonScreen(home: home)),
            icon: const Icon(Icons.add_rounded),
            label: const Text('Add a person'),
          )
        else
          MyRightsCard(rights: home.rights),
        if (home.invitations.isNotEmpty) ...[
          const JanSectionHeader(title: 'Invited, not joined yet'),
          JanCard(
            child: Column(
              children: [
                for (final i in home.invitations)
                  Row(
                    children: [
                      Expanded(
                        child: PersonRow(name: '******${i.mobileLast4 ?? ''}', detail: '', role: i.role),
                      ),
                      TextButton(
                        onPressed: _busy
                            ? null
                            : () => _run(() => HouseholdApi.instance.cancelInvitation(i.invitationId),
                                'Invitation cancelled'),
                        child: const Text('Cancel'),
                      ),
                    ],
                  ),
              ],
            ),
          ),
        ],
        if (home.mayRentOut) ...[const JanSectionHeader(title: 'Is the flat rented out?'), _rented(home)],
        if (home.stayUntil != null) ...[
          const JanSectionHeader(title: 'My stay'),
          JanCard(
            child: Text(trs('Rent agreement until {0}. Your access ends after this day.')
                .replaceAll('{0}', dayLabel(home.stayUntil))),
          ),
        ],
      ];

  @override
  Widget build(BuildContext context) {
    final body = FutureBuilder<(List<Home>, List<MemberInfo>)>(
      future: _future,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
        if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
        final (homes, requests) = snapshot.data!;
        return RefreshIndicator(
          onRefresh: () async => _reload(),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.xxl),
            children: [
              if (_error != null) ErrorText(_error!),
              if (requests.isNotEmpty) ...[
                const JanSectionHeader(title: 'Waiting for you'),
                for (final m in requests) _request(m),
              ],
              for (final h in homes) ..._home(h, homes.length > 1),
              const JanSectionHeader(title: 'Vehicles'),
              JanCard(
                onTap: () => _open(const MyVehiclesScreen()),
                child: Row(
                  children: [
                    Icon(Icons.directions_car_outlined, color: JanColors.primary),
                    const SizedBox(width: JanSpace.sm),
                    const Expanded(child: Text('My vehicles', style: TextStyle(fontWeight: FontWeight.w700))),
                    Icon(Icons.chevron_right_rounded, color: JanColors.muted),
                  ],
                ),
              ),
            ],
          ),
        );
      },
    );
    return widget.embedded ? body : JanPage(title: 'My flat', maxWidth: 760, body: body);
  }
}

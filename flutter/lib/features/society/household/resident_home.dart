import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/ledger_view.dart';
import '../billing/my_bills_screen.dart';
import '../community/community_api.dart';
import '../community/post_detail_screen.dart';
import '../gate/gate_api.dart';
import '../gate/gate_widgets.dart';
import '../gate/my_vehicles_screen.dart';
import '../gate/pre_approve_screen.dart';
import '../gate/resident_visitors_screen.dart';
import '../gate/sos_screen.dart';
import '../living/amenities_screen.dart';
import '../living/contacts_screen.dart';
import '../living/expected_delivery_screen.dart';
import '../office/documents_screen.dart';
import '../office/meetings_screen.dart';
import '../society_api.dart';
import '../workforce/gate_pass_sheet.dart';
import '../workforce/my_daily_help_screen.dart';
import '../workforce/workforce_api.dart';
import 'flat_activity_screen.dart';
import 'household_api.dart';
import 'household_widgets.dart';

/// Everything on the home of a resident. A part that could not be loaded is
/// null and its section is left out; only the flats themselves are required.
class ResidentHomeData {
  final List<Home> homes;
  final List<DailyHelper>? helpers;
  final List<GateEntry>? entries;
  final List<MyBill>? bills;
  final List<CommunityPost>? posts;
  final int requests;

  const ResidentHomeData(
      {required this.homes, this.helpers, this.entries, this.bills, this.posts, this.requests = 0});

  static Future<T?> _orNull<T>(Future<T> call) async {
    try {
      return await call;
    } catch (_) {
      return null;
    }
  }

  static Future<ResidentHomeData> load() async {
    final homes = await HouseholdApi.instance.mine();
    final decides = homes.any((h) => h.mayInvite.isNotEmpty);
    final (helpers, entries, bills, posts, requests) = await (
      _orNull(WorkforceApi.instance.myDailyHelp()),
      _orNull(GateApi.instance.myVisitors(days: 1)),
      _orNull(BillingApi.instance.mine()),
      _orNull(CommunityApi.instance.feed()),
      _orNull(decides ? SocietyApi.instance.members('PENDING') : Future.value(const <MemberInfo>[])),
    ).wait;
    return ResidentHomeData(
      homes: homes,
      helpers: helpers,
      entries: entries,
      bills: bills,
      posts: posts,
      requests: requests?.length ?? 0,
    );
  }
}

/// Home of an owner, co-owner, tenant or family member.
class ResidentHome extends StatefulWidget {
  /// Opens a tab by its label ('Visitors', 'Helpdesk', 'Community', 'My flat').
  final ValueChanged<String> onOpenTab;
  final Future<ResidentHomeData> Function() load;
  const ResidentHome({super.key, required this.onOpenTab, this.load = ResidentHomeData.load});

  @override
  State<ResidentHome> createState() => _ResidentHomeState();
}

class _ResidentHomeState extends State<ResidentHome> {
  late Future<ResidentHomeData> _future = widget.load();

  void _reload() => setState(() {
        _future = widget.load();
      });

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload();
  }

  Future<void> _gatePass(List<DailyHelper> helpers) async {
    if (helpers.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Add your daily help first. A gate pass is for one of them.')));
      return;
    }
    if (await GatePassSheet.open(context, helpers) && mounted) _reload();
  }

  @override
  Widget build(BuildContext context) => FutureBuilder<ResidentHomeData>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          final data = snapshot.data!;
          return RefreshIndicator(
            onRefresh: () async => _reload(),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxl),
              children: _sections(data),
            ),
          );
        },
      );

  Widget _seeAll(String label, VoidCallback onPressed) => TextButton(onPressed: onPressed, child: Text(label));

  List<Widget> _sections(ResidentHomeData data) {
    final homes = data.homes;
    final atHome = homes.any((h) => h.atHome);
    bool may(bool Function(HomeRights r) right) => homes.any((h) => right(h.rights));
    final mayPay = may((r) => r.pay);
    final helpers = data.helpers ?? const <DailyHelper>[];
    final posts = data.posts;
    final watched = homes.where((h) => h.mayWatch).toList();
    return [
      _FlatHeader(homes: homes),
      const SizedBox(height: JanSpace.sm),
      if (homes.any((h) => h.askedAtGate)) const GateWaitingBanner(),
      if (!atHome && watched.isEmpty) ...[
        JanBanner(
            message: homes.any((h) => h.rentedOut)
                ? 'The flat is rented out. The tenant decides about visitors.'
                : 'The owner lives in this flat and decides about visitors.'),
        const SizedBox(height: JanSpace.sm),
      ],
      HomeActions([
        if (atHome && may((r) => r.makeCodes))
          (Icons.vpn_key_outlined, 'Let in a guest', () => _open(const PreApproveScreen())),
        if (atHome && may((r) => r.makeCodes))
          (Icons.inventory_2_outlined, 'Expected delivery', () => _open(const ExpectedDeliveryScreen())),
        if (atHome) (Icons.cleaning_services_outlined, 'Daily help', () => _open(const MyDailyHelpScreen())),
        (Icons.handyman_outlined, 'Helpdesk', () => widget.onOpenTab('Helpdesk')),
        (Icons.currency_rupee_rounded, mayPay ? 'Pay bill' : 'See bills', () => _open(const MyBillsScreen())),
        (Icons.group_outlined, 'My people', () => widget.onOpenTab('My flat')),
        if (atHome) (Icons.directions_car_outlined, 'Vehicles', () => _open(const MyVehiclesScreen())),
        if (watched.isNotEmpty)
          (Icons.visibility_outlined, 'Flat activity', () => _open(FlatActivityScreen(home: watched.first))),
        if (atHome && may((r) => r.manageHelp))
          (Icons.shopping_bag_outlined, 'Gate pass', () => _gatePass(helpers)),
        if (atHome) (Icons.event_available_outlined, 'Facilities', () => _open(const AmenitiesScreen())),
        (Icons.phone_outlined, 'Contacts', () => _open(const ContactsScreen())),
        (Icons.menu_book_outlined, 'Ledger', () => _open(const LedgerScreen())),
        (Icons.groups_2_outlined, 'Meetings', () => _open(const MeetingsScreen())),
        (Icons.folder_outlined, 'Documents', () => _open(const DocumentsScreen())),
      ]),
      const SizedBox(height: JanSpace.sm),
      FilledButton.icon(
        style: FilledButton.styleFrom(backgroundColor: JanColors.error, foregroundColor: JanColors.white),
        onPressed: () => _open(const SosScreen()),
        icon: const Icon(Icons.warning_amber_rounded),
        label: const Text('SOS'),
      ),
      if (atHome && (data.helpers != null || data.entries != null)) ...[
        JanSectionHeader(title: 'At the gate today', trailing: _seeAll('See all', () => widget.onOpenTab('Visitors'))),
        _GateToday(helpers: helpers, entries: data.entries ?? const []),
      ],
      for (final h in watched) ...[
        const JanSectionHeader(title: 'Rented flat'),
        _Line(
          icon: Icons.visibility_outlined,
          title: homes.length > 1
              ? '${h.unitLabel}: ${trs('See the activity')}'
              : trs('See the activity'),
          detail: 'Visitors, daily help and vehicles. Your tenant decides about them.',
          onTap: () => _open(FlatActivityScreen(home: h)),
        ),
      ],
      if (data.bills != null) ...[
        JanSectionHeader(title: 'Bills', trailing: _seeAll('All bills', () => _open(const MyBillsScreen()))),
        _BillCard(bills: data.bills!, onOpen: () => _open(const MyBillsScreen())),
      ],
      for (final h in homes) ...[
        JanSectionHeader(
            title: homes.length > 1 ? h.unitLabel : 'My flat',
            trailing: _seeAll('Open', () => widget.onOpenTab('My flat'))),
        _FlatCard(home: h, onOpen: () => widget.onOpenTab('My flat')),
      ],
      if (data.requests > 0) ...[
        const SizedBox(height: JanSpace.xs),
        _Line(
          icon: Icons.how_to_reg_outlined,
          title: trs(data.requests == 1 ? '1 person wants to join' : '{0} people want to join')
              .replaceAll('{0}', '${data.requests}'),
          detail: 'Check who it is before you approve.',
          onTap: () => widget.onOpenTab('My flat'),
        ),
      ],
      if (posts != null && posts.isNotEmpty) ...[
        JanSectionHeader(
            title: 'Community Board', trailing: _seeAll('Open', () => widget.onOpenTab('Community'))),
        _Line(
          icon: Icons.campaign_outlined,
          title: posts.first.title ?? posts.first.body,
          detail: posts.first.authorName,
          onTap: () => _open(PostDetailScreen(postId: posts.first.postId)),
        ),
      ],
    ];
  }
}

class _FlatHeader extends StatelessWidget {
  final List<Home> homes;
  const _FlatHeader({required this.homes});

  @override
  Widget build(BuildContext context) => Row(
        children: [
          Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(color: JanColors.primaryLight, borderRadius: BorderRadius.circular(14)),
            child: Icon(Icons.apartment_rounded, color: JanColors.primary),
          ),
          const SizedBox(width: JanSpace.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text({for (final h in homes) h.unitLabel}.join(', '),
                    style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800, color: JanColors.navy)),
                Text(SocietySession.instance.societyName ?? 'My society', style: TextStyle(color: JanColors.muted)),
              ],
            ),
          ),
          for (final role in {for (final h in homes) h.role})
            Padding(padding: const EdgeInsets.only(left: 6), child: RoleChip(role)),
        ],
      );
}

/// Shortcuts, four in a row on a phone and more on a wide screen.
/// Round buttons, four in a row on a phone.
class HomeActions extends StatelessWidget {
  final List<(IconData, String, VoidCallback)> actions;
  const HomeActions(this.actions, {super.key});

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) {
          final perRow = box.maxWidth >= JanBreakpoints.medium ? actions.length : 4;
          final width = (box.maxWidth / perRow).floorToDouble();
          return Wrap(
            runSpacing: JanSpace.xs,
            children: [
              for (final (icon, label, onTap) in actions)
                SizedBox(
                  width: width,
                  child: Semantics(
                    button: true,
                    label: trs(label),
                    excludeSemantics: true,
                    child: InkWell(
                      onTap: onTap,
                      borderRadius: JanRadius.mdAll,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 6, horizontal: 2),
                        child: Column(
                          children: [
                            Container(
                              width: 52,
                              height: 52,
                              decoration:
                                  BoxDecoration(color: JanColors.primaryLight, borderRadius: JanRadius.mdAll),
                              child: Icon(icon, color: JanColors.primary),
                            ),
                            const SizedBox(height: 6),
                            Text(label,
                                textAlign: TextAlign.center,
                                maxLines: 2,
                                style: TextStyle(
                                    fontSize: 12.5, fontWeight: FontWeight.w600, color: JanColors.navy)),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
            ],
          );
        },
      );
}

/// Daily help with where they are, and today's visitors.
class _GateToday extends StatelessWidget {
  final List<DailyHelper> helpers;
  final List<GateEntry> entries;
  const _GateToday({required this.helpers, required this.entries});

  static bool _isToday(DateTime? time) {
    final now = DateTime.now();
    final t = time?.toLocal();
    return t != null && t.year == now.year && t.month == now.month && t.day == now.day;
  }

  Widget _tile(Widget picture, String title, String state, {bool good = false}) => SizedBox(
        width: 78,
        child: Column(
          children: [
            picture,
            const SizedBox(height: 6),
            Text(title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.navy)),
            Text(state,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(fontSize: 12, color: good ? JanColors.teal : JanColors.muted)),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) {
    final today = entries.where((e) => _isToday(e.createdAt) && !e.isWaiting).take(8).toList();
    if (helpers.isEmpty && today.isEmpty) {
      return JanCard(child: Text('Nobody came today.', style: TextStyle(color: JanColors.muted)));
    }
    return JanCard(
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            for (final h in helpers)
              _tile(
                InitialsTile(h.name, size: 48),
                h.name,
                h.inside ? 'Inside' : (_isToday(h.lastOutAt) ? 'Left' : 'Not yet'),
                good: h.inside,
              ),
            for (final e in today)
              _tile(
                GateTile(icon: gateKindIcon(e.kind), size: 48),
                e.visitorName,
                GateStatus.label(e.status),
                good: e.status == GateStatus.inside,
              ),
          ],
        ),
      ),
    );
  }
}

class _BillCard extends StatelessWidget {
  final List<MyBill> bills;
  final VoidCallback onOpen;
  const _BillCard({required this.bills, required this.onOpen});

  @override
  Widget build(BuildContext context) {
    final open = bills.where((b) => b.bill.status == BillStatus.due || b.bill.status == BillStatus.check).toList();
    if (open.isEmpty) {
      return _Line(
          icon: Icons.check_circle_outline_rounded, title: 'You have no open bills.', detail: '', onTap: onOpen);
    }
    final mine = open.first;
    final b = mine.bill;
    return JanCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text('${b.name}, ${rupees(b.total)}',
              style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
          Text(
              b.status == BillStatus.check
                  ? trs('The Society Admin checks your payment.')
                  : [b.unitLabel, trs('Pay by {0}').replaceAll('{0}', dayLabel(b.dueOn))].join('  |  '),
              style: TextStyle(color: b.late ? JanColors.error : JanColors.muted)),
          if (open.length > 1)
            Text(trs('{0} bills are open').replaceAll('{0}', '${open.length}'),
                style: TextStyle(color: JanColors.muted)),
          if (b.status == BillStatus.due) ...[
            const SizedBox(height: JanSpace.sm),
            if (mine.mayPay)
              FilledButton(onPressed: onOpen, child: const Text('Pay now'))
            else
              Text('You can see the bills. The owner or tenant has not allowed you to pay them.',
                  style: TextStyle(color: JanColors.amberDark, fontWeight: FontWeight.w600)),
          ],
        ],
      ),
    );
  }
}

class _FlatCard extends StatelessWidget {
  final Home home;
  final VoidCallback onOpen;
  const _FlatCard({required this.home, required this.onOpen});

  @override
  Widget build(BuildContext context) {
    if (home.role == SocietyRole.family) return MyRightsCard(rights: home.rights);
    final count = home.people.length;
    return Column(
      children: [
        if (home.stayUntil != null)
          Padding(
            padding: const EdgeInsets.only(bottom: JanSpace.xs),
            child: _Line(
              icon: Icons.event_outlined,
              title: trs('Rent agreement until {0}').replaceAll('{0}', dayLabel(home.stayUntil)),
              detail: 'Your access ends after this day.',
              onTap: onOpen,
            ),
          ),
        _Line(
          icon: Icons.group_outlined,
          title: trs(count == 1 ? '1 person in this flat' : '{0} people in this flat').replaceAll('{0}', '$count'),
          detail: home.role == SocietyRole.tenant
              ? 'You can add or remove your family.'
              : 'Add or remove people and set what they may do.',
          onTap: onOpen,
        ),
      ],
    );
  }
}

class _Line extends StatelessWidget {
  final IconData icon;
  final String title;
  final String detail;
  final VoidCallback onTap;
  const _Line({required this.icon, required this.title, required this.detail, required this.onTap});

  @override
  Widget build(BuildContext context) => JanCard(
        onTap: onTap,
        child: Row(
          children: [
            Icon(icon, color: JanColors.primary),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title,
                      maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                  if (detail.isNotEmpty) Text(detail, style: TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
            Icon(Icons.chevron_right_rounded, color: JanColors.muted),
          ],
        ),
      );
}

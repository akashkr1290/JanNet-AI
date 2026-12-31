import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart';
import '../household/household_api.dart';
import '../society_api.dart';
import 'booking_money_screen.dart';
import 'facility_form_screen.dart';
import 'facility_kinds.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// The facilities of the society and the coming bookings. A resident opens one
/// to see its rules and to book; the Society Admin also adds, changes and
/// closes facilities and answers bookings that wait.
class AmenitiesScreen extends StatefulWidget {
  final Future<(List<Amenity>, List<AmenityBooking>)> Function()? loadAll;

  /// Is this person the Society Admin? Only for tests.
  final bool? admin;
  const AmenitiesScreen({super.key, this.loadAll, this.admin});

  @override
  State<AmenitiesScreen> createState() => _AmenitiesScreenState();
}

class _AmenitiesScreenState extends LivingState<AmenitiesScreen, (List<Amenity>, List<AmenityBooking>)> {
  bool get _admin => widget.admin ?? SocietySession.instance.isAdmin;

  @override
  String get title => 'Facilities';

  @override
  Future<(List<Amenity>, List<AmenityBooking>)> load() =>
      widget.loadAll?.call() ?? (LivingApi.instance.amenities(), LivingApi.instance.bookings()).wait;

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) reload();
  }

  Future<void> _add() async {
    final kind = await showModalBottomSheet<FacilityKind>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('What do you want to add?', style: Theme.of(context).textTheme.titleMedium),
              Text('Hours and rules are filled in. You can change everything.', style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.sm),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  for (final k in FacilityKind.all)
                    ActionChip(
                      avatar: Icon(k.icon, color: JanColors.primary),
                      label: Text(k.label),
                      onPressed: () => Navigator.of(context).pop(k),
                    ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
    if (kind == null || !mounted) return;
    final s = kind.start;
    await _open(FacilityFormScreen(
      facility: Amenity(
        amenityId: '',
        name: kind.code == 'OTHER' ? '' : trs(kind.label),
        kind: kind.code,
        bookable: s.bookable,
        openHour: s.openHour,
        closeHour: s.closeHour,
        slotHours: s.slotHours,
        places: s.places,
        daysAhead: s.daysAhead,
        needsApproval: s.needsApproval,
        monthLimit: s.monthLimit,
      ),
    ));
  }

  Future<void> _refuse(AmenityBooking b) async {
    final done = await askReason(
      context,
      title: 'Refuse this booking?',
      message: 'The flat is told the reason.',
      action: 'Refuse',
      run: (reason) => LivingApi.instance.decideBooking(b.bookingId, false, reason),
    );
    if (done && mounted) reload();
  }

  @override
  Widget? fab((List<Amenity>, List<AmenityBooking>) data) => !_admin
      ? null
      : FloatingActionButton.extended(
          onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Add a facility'));

  String _when(AmenityBooking b) =>
      [dayLabel(b.day), hoursLabel(b.startHour, b.endHour), b.unitLabel].where((t) => t.isNotEmpty).join('  |  ');

  String _money(AmenityBooking b) => [
        if (b.price > 0) rupees(b.price),
        if (b.deposit > 0) trs('{0} deposit').replaceAll('{0}', rupees(b.deposit)),
        if (b.price + b.deposit > 0 && !b.waiting) trs(b.paid ? 'Paid' : 'Not paid yet'),
        if (b.guests != null) trs('{0} people').replaceAll('{0}', '${b.guests}'),
      ].join('  |  ');

  Widget _toDecide(AmenityBooking b) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.xs),
        child: JanCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(b.amenityName, style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text(_when(b)),
              if (_money(b).isNotEmpty) Text(_money(b), style: TextStyle(color: JanColors.muted)),
              if (b.note != null) Text(b.note!),
              Text(b.createdByName, style: TextStyle(color: JanColors.muted)),
              if (b.lateBills)
                Text('This flat has a late bill.', style: TextStyle(color: JanColors.error, fontWeight: FontWeight.w700)),
              const SizedBox(height: JanSpace.sm),
              Row(
                children: [
                  Expanded(
                    child: FilledButton(
                        onPressed: busy
                            ? null
                            : () => run(() => LivingApi.instance.decideBooking(b.bookingId, true), 'Booking approved'),
                        child: const Text('Approve')),
                  ),
                  const SizedBox(width: JanSpace.xs),
                  Expanded(
                    child: OutlinedButton(
                        style: OutlinedButton.styleFrom(foregroundColor: JanColors.error),
                        onPressed: busy ? null : () => _refuse(b),
                        child: const Text('Refuse')),
                  ),
                ],
              ),
            ],
          ),
        ),
      );

  @override
  List<Widget> rows((List<Amenity>, List<AmenityBooking>) data) {
    final (amenities, bookings) = data;
    final waiting = bookings.where((b) => b.canDecide).toList();
    final others = bookings.where((b) => !b.canDecide).toList();
    return [
      if (_admin && amenities.any((a) => a.price + a.deposit > 0))
        LivingRow(
          icon: Icons.payments_outlined,
          title: 'Booking money',
          lines: [trs('Mark as paid and give deposits back')],
          onTap: () => _open(const BookingMoneyScreen()),
          trailing: Icon(Icons.chevron_right_rounded, color: JanColors.muted),
        ),
      if (waiting.isNotEmpty) ...[const JanSectionHeader(title: 'To approve'), for (final b in waiting) _toDecide(b)],
      if (waiting.isNotEmpty) const JanSectionHeader(title: 'Facilities'),
      if (amenities.isEmpty)
        Text(
            _admin
                ? 'Add the hall, gym, pool, guest room or anything else residents use.'
                : 'Nothing here yet. The Society Admin adds the hall, gym or court.',
            style: TextStyle(color: JanColors.muted)),
      for (final a in amenities)
        LivingRow(
          icon: FacilityKind.of(a.kind).icon,
          title: a.name,
          lines: [facilityLine(a), if (a.closures.isNotEmpty) closureLine(a.closures.first)],
          onTap: () => _open(AmenityDayScreen(amenity: a, admin: widget.admin)),
          trailing: a.closedToday
              ? Text('Closed', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.error))
              : _admin
                  ? IconButton(
                      tooltip: trs('Change {0}').replaceAll('{0}', a.name),
                      onPressed: () => _open(FacilityFormScreen(facility: a)),
                      icon: Icon(Icons.edit_outlined, color: JanColors.muted))
                  : Icon(Icons.chevron_right_rounded, color: JanColors.muted),
        ),
      if (others.isNotEmpty) JanSectionHeader(title: _admin ? 'All bookings' : 'My bookings'),
      for (final b in others)
        LivingRow(
          icon: b.waiting ? Icons.hourglass_empty_rounded : Icons.schedule_rounded,
          title: b.amenityName,
          lines: [_when(b), _money(b), if (b.waiting) trs('Waits for the Society Admin')],
          trailing: b.canCancel
              ? TextButton(
                  onPressed: busy
                      ? null
                      : () => run(() => LivingApi.instance.cancelBooking(b.bookingId), 'Booking cancelled'),
                  child: const Text('Cancel'))
              : null,
        ),
    ];
  }
}

/// One facility: photo, rules, and the times of a day; tap a free one to book it.
class AmenityDayScreen extends StatefulWidget {
  final Amenity amenity;
  final Future<(List<Home>, List<AmenitySlot>)> Function(DateTime day)? loadDay;
  final bool? admin;
  const AmenityDayScreen({super.key, required this.amenity, this.loadDay, this.admin});

  @override
  State<AmenityDayScreen> createState() => _AmenityDayScreenState();
}

class _AmenityDayScreenState extends LivingState<AmenityDayScreen, (List<Home>, List<AmenitySlot>)> {
  DateTime _day = todayDate();
  String? _unitId;
  int? _start;
  final _guests = TextEditingController();
  final _note = TextEditingController();

  Amenity get _a => widget.amenity;

  @override
  void dispose() {
    _guests.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _change() async {
    final navigator = Navigator.of(context);
    final saved =
        await navigator.push<bool>(MaterialPageRoute(builder: (_) => FacilityFormScreen(facility: _a)));
    // The page shows the old values: back to the list, which loads again.
    if (saved == true && navigator.mounted) navigator.pop();
  }

  @override
  String get title => _a.name;

  @override
  Future<(List<Home>, List<AmenitySlot>)> load() async {
    _start = null;
    if (!_a.bookable) return (const <Home>[], const <AmenitySlot>[]);
    final (homes, slots) = await (widget.loadDay?.call(_day) ??
        (HouseholdApi.instance.mine(), LivingApi.instance.slots(_a.amenityId, _day)).wait);
    final mine = homes.where((h) => h.atHome && (_a.price + _a.deposit == 0 || h.rights.pay)).toList();
    if (_unitId == null && mine.isNotEmpty) _unitId = mine.first.unitId;
    return (mine, slots);
  }

  static String _state(AmenitySlot s) => switch (s.state) {
        'FREE' => 'Free',
        'MINE' => 'Booked by your flat',
        'TAKEN' => 'Taken',
        'CLOSED' => 'Closed',
        _ => 'Over',
      };

  @override
  List<Widget> rows((List<Home>, List<AmenitySlot>) data) {
    final (homes, slots) = data;
    final today = todayDate();
    return [
      if (_a.photoUrl != null) ...[
        FacilityPhoto(url: _a.photoUrl!, name: _a.name),
        const SizedBox(height: JanSpace.sm),
      ],
      Row(
        children: [
          GateTile(icon: FacilityKind.of(_a.kind).icon),
          const SizedBox(width: JanSpace.sm),
          Expanded(child: Text(facilityLine(_a), style: const TextStyle(fontWeight: FontWeight.w700))),
          if (widget.admin ?? SocietySession.instance.isAdmin)
            TextButton.icon(onPressed: _change, icon: const Icon(Icons.edit_outlined), label: const Text('Change')),
        ],
      ),
      const SizedBox(height: JanSpace.sm),
      if (_a.details != null) ...[Text(_a.details!), const SizedBox(height: JanSpace.sm)],
      for (final c in _a.closures) ...[
        Text(closureLine(c), style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.error)),
        const SizedBox(height: JanSpace.xs),
      ],
      if (!_a.bookable)
        Text('No booking needed. It is open to everybody in these hours.', style: TextStyle(color: JanColors.muted))
      else ..._booking(homes, slots, today),
    ];
  }

  List<Widget> _booking(List<Home> homes, List<AmenitySlot> slots, DateTime today) {
    final start = _start;
    return [
      DayField(
        label: 'Day',
        value: _day,
        first: today,
        last: today.add(Duration(days: _a.daysAhead)),
        onChanged: (d) {
          _day = d;
          reload();
        },
      ),
      const SizedBox(height: JanSpace.sm),
      FlatChoice(homes: homes, unitId: _unitId, onChanged: (id) => setState(() => _unitId = id)),
      for (final s in slots)
        LivingRow(
          icon: _start == s.startHour ? Icons.check_circle_rounded : Icons.schedule_rounded,
          title: hoursLabel(s.startHour, s.endHour),
          lines: [s.bookedBy ?? ''],
          onTap: s.isFree && homes.isNotEmpty ? () => setState(() => _start = s.startHour) : null,
          trailing: Text(s.isFree && _a.places > 1 ? trs('{0} free').replaceAll('{0}', '${s.free}') : _state(s),
              style: TextStyle(
                  fontWeight: FontWeight.w700,
                  color: s.isFree || s.state == 'MINE' ? JanColors.teal : JanColors.muted)),
        ),
      const SizedBox(height: JanSpace.sm),
      if (start != null && homes.isNotEmpty) ...[
        TextField(
          controller: _guests,
          keyboardType: TextInputType.number,
          inputFormatters: rupeeInput,
          decoration: InputDecoration(
              labelText: trs(_a.maxPeople == null ? 'How many people? (optional)' : 'How many people? At most {0} (optional)')
                  .replaceAll('{0}', '${_a.maxPeople}')),
        ),
        const SizedBox(height: JanSpace.sm),
        TextField(
          controller: _note,
          maxLength: 200,
          decoration: InputDecoration(
              labelText: trs('What is it for? (optional)'), hintText: trs('For example a birthday'), counterText: ''),
        ),
        const SizedBox(height: JanSpace.sm),
      ],
      if (_a.needsApproval) ...[
        Text('The Society Admin has to approve the booking.', style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.xs),
      ],
      if (_a.price + _a.deposit > 0) ...[
        Text(
            trs('One booking costs {0}, deposit {1}. Pay it to the society as the Society Admin tells you.')
                .replaceAll('{0}', rupees(_a.price))
                .replaceAll('{1}', rupees(_a.deposit)),
            style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
      ],
      if (homes.isEmpty)
        const JanBanner(message: 'Only the people who live in the flat can book. Something with a price also needs the right to pay bills.')
      else
        FilledButton(
          onPressed: busy || start == null
              ? null
              : () => run(
                  () => LivingApi.instance.book(_a.amenityId, _unitId!, _day, start,
                      guests: int.tryParse(_guests.text), note: _note.text),
                  _a.needsApproval ? 'Sent to the Society Admin' : 'Booked'),
          child: Text(start == null
              ? trs('Choose a free time')
              : trs(_a.needsApproval ? 'Ask for {0}' : 'Book {0}').replaceAll('{0}', hoursLabel(start, start + _a.slotHours))),
        ),
    ];
  }
}

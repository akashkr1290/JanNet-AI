import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../household/household_api.dart';
import '../society_api.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// What can be booked and the coming bookings. The Society Admin also adds
/// and removes amenities here and sees every booking.
class AmenitiesScreen extends StatefulWidget {
  final Future<(List<Amenity>, List<AmenityBooking>)> Function()? loadAll;
  const AmenitiesScreen({super.key, this.loadAll});

  @override
  State<AmenitiesScreen> createState() => _AmenitiesScreenState();
}

class _AmenitiesScreenState extends LivingState<AmenitiesScreen, (List<Amenity>, List<AmenityBooking>)> {
  bool get _admin => SocietySession.instance.isAdmin;

  @override
  String get title => 'Amenities';

  @override
  Future<(List<Amenity>, List<AmenityBooking>)> load() =>
      widget.loadAll?.call() ?? (LivingApi.instance.amenities(), LivingApi.instance.bookings()).wait;

  Future<void> _open(Amenity a) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => AmenityDayScreen(amenity: a)));
    if (mounted) reload();
  }

  Widget _hour(String label, int value, List<int> choices, String Function(int) text, ValueChanged<int> onChanged) =>
      Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.sm),
        child: DropdownButtonFormField<int>(
          initialValue: value,
          isExpanded: true,
          decoration: InputDecoration(labelText: trs(label)),
          items: [for (final c in choices) DropdownMenuItem(value: c, child: Text(text(c)))],
          onChanged: (v) => onChanged(v ?? value),
        ),
      );

  Future<void> _add() async {
    final name = TextEditingController();
    final details = TextEditingController();
    final price = TextEditingController();
    var open = 6, close = 22, slot = 1, ahead = 30;
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Add an amenity',
        action: 'Add',
        fields: (context, refresh) => [
          TextField(
              controller: name,
              maxLength: 80,
              decoration: InputDecoration(
                  labelText: trs('Name'), hintText: trs('For example Community hall'), counterText: '')),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: details,
              maxLength: 300,
              maxLines: 2,
              decoration: InputDecoration(labelText: trs('Rules or details (optional)'), counterText: '')),
          const SizedBox(height: JanSpace.sm),
          _hour('Opens at', open, [for (var h = 0; h < 24; h++) h], hourLabel, (v) => open = v),
          _hour('Closes at', close, [for (var h = 1; h <= 24; h++) h], hourLabel, (v) => close = v),
          _hour('One booking lasts', slot, const [1, 2, 3, 4, 6, 8, 12, 24],
              (h) => trs(h == 1 ? '1 hour' : '{0} hours').replaceAll('{0}', '$h'), (v) => slot = v),
          _hour('Book at most', ahead, const [7, 14, 30, 60, 90],
              (d) => trs('{0} days ahead').replaceAll('{0}', '$d'), (v) => ahead = v),
          TextField(
            controller: price,
            keyboardType: TextInputType.number,
            inputFormatters: rupeeInput,
            decoration: InputDecoration(
                labelText: trs('Price in rupees (optional)'), helperText: trs('Collected by the society, not in the app')),
          ),
        ],
        onDone: () async {
          if (name.text.trim().length < 2) return 'Enter the name';
          if (open + slot > close) return 'At least one booking must fit between opening and closing';
          await LivingApi.instance.addAmenity(Amenity(
            amenityId: '',
            name: name.text.trim(),
            details: details.text.trim().isEmpty ? null : details.text.trim(),
            openHour: open,
            closeHour: close,
            slotHours: slot,
            price: int.tryParse(price.text) ?? 0,
            daysAhead: ahead,
          ));
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _remove(Amenity a) async {
    final yes = await confirmAction(context,
        title: trs('Remove {0}?').replaceAll('{0}', a.name),
        message: 'Coming bookings are cancelled and the people are told.',
        action: 'Remove');
    if (yes) await run(() => LivingApi.instance.removeAmenity(a.amenityId), 'Removed');
  }

  @override
  Widget? fab((List<Amenity>, List<AmenityBooking>) data) => !_admin
      ? null
      : FloatingActionButton.extended(
          onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Add an amenity'));

  @override
  List<Widget> rows((List<Amenity>, List<AmenityBooking>) data) {
    final (amenities, bookings) = data;
    return [
      if (amenities.isEmpty)
        Text(
            _admin
                ? 'Add the hall, gym, court or anything else residents may book.'
                : 'Nothing can be booked yet. The Society Admin adds the hall, gym or court.',
            style: TextStyle(color: JanColors.muted)),
      for (final a in amenities)
        LivingRow(
          icon: Icons.event_available_outlined,
          title: a.name,
          lines: [
            [hoursLabel(a.openHour, a.closeHour), a.price == 0 ? trs('No charge') : rupees(a.price)].join('  |  '),
            a.details ?? '',
          ],
          onTap: () => _open(a),
          trailing: _admin
              ? IconButton(
                  tooltip: trs('Remove {0}').replaceAll('{0}', a.name),
                  onPressed: busy ? null : () => _remove(a),
                  icon: Icon(Icons.close_rounded, color: JanColors.muted))
              : Icon(Icons.chevron_right_rounded, color: JanColors.muted),
        ),
      if (bookings.isNotEmpty) JanSectionHeader(title: _admin ? 'All bookings' : 'My bookings'),
      for (final b in bookings)
        LivingRow(
          icon: Icons.schedule_rounded,
          title: b.amenityName,
          lines: [
            [
              dayLabel(b.day),
              hoursLabel(b.startHour, b.endHour),
              b.unitLabel,
              if (b.price > 0) rupees(b.price),
            ].join('  |  '),
          ],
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

/// The times of one day; tap a free one to book it.
class AmenityDayScreen extends StatefulWidget {
  final Amenity amenity;
  final Future<(List<Home>, List<AmenitySlot>)> Function(DateTime day)? loadDay;
  const AmenityDayScreen({super.key, required this.amenity, this.loadDay});

  @override
  State<AmenityDayScreen> createState() => _AmenityDayScreenState();
}

class _AmenityDayScreenState extends LivingState<AmenityDayScreen, (List<Home>, List<AmenitySlot>)> {
  DateTime _day = todayDate();
  String? _unitId;
  int? _start;

  Amenity get _a => widget.amenity;

  @override
  String get title => _a.name;

  @override
  Future<(List<Home>, List<AmenitySlot>)> load() async {
    _start = null;
    final (homes, slots) = await (widget.loadDay?.call(_day) ??
        (HouseholdApi.instance.mine(), LivingApi.instance.slots(_a.amenityId, _day)).wait);
    final mine = homes.where((h) => h.atHome && (_a.price == 0 || h.rights.pay)).toList();
    if (_unitId == null && mine.isNotEmpty) _unitId = mine.first.unitId;
    return (mine, slots);
  }

  static String _state(AmenitySlot s) => switch (s.state) {
        'FREE' => 'Free',
        'MINE' => 'Booked by your flat',
        'TAKEN' => 'Taken',
        _ => 'Over',
      };

  @override
  List<Widget> rows((List<Home>, List<AmenitySlot>) data) {
    final (homes, slots) = data;
    final today = todayDate();
    return [
      if (_a.details != null) ...[Text(_a.details!), const SizedBox(height: JanSpace.sm)],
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
          trailing: Text(_state(s),
              style: TextStyle(
                  fontWeight: FontWeight.w700,
                  color: s.isFree || s.state == 'MINE' ? JanColors.teal : JanColors.muted)),
        ),
      const SizedBox(height: JanSpace.sm),
      if (_a.price > 0) ...[
        Text(
            trs('One booking costs {0}. Pay it to the society as the Society Admin tells you.')
                .replaceAll('{0}', rupees(_a.price)),
            style: TextStyle(color: JanColors.muted)),
        const SizedBox(height: JanSpace.sm),
      ],
      if (homes.isEmpty)
        const JanBanner(message: 'Only the people who live in the flat can book. Something with a price also needs the right to pay bills.')
      else
        FilledButton(
          onPressed: busy || _start == null
              ? null
              : () => run(() => LivingApi.instance.book(_a.amenityId, _unitId!, _day, _start!), 'Booked'),
          child: Text(_start == null
              ? trs('Choose a free time')
              : trs('Book {0}').replaceAll('{0}', hoursLabel(_start!, _start! + _a.slotHours))),
        ),
    ];
  }
}

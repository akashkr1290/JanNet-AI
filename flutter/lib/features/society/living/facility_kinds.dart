import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../billing/billing_api.dart';
import 'living_api.dart';

/// A kind of facility with its picture and the values a new one starts with.
class FacilityKind {
  final String code;
  final String label;
  final IconData icon;

  /// Hours, length and rules a new facility of this kind starts with.
  final Amenity start;
  const FacilityKind(this.code, this.label, this.icon, this.start);

  static const all = [
    FacilityKind('HALL', 'Community hall', Icons.celebration_outlined,
        Amenity(amenityId: '', name: '', slotHours: 4, needsApproval: true, monthLimit: 2)),
    FacilityKind('GYM', 'Gym', Icons.fitness_center_rounded,
        Amenity(amenityId: '', name: '', bookable: false, openHour: 5)),
    FacilityKind('POOL', 'Swimming pool', Icons.pool_rounded,
        Amenity(amenityId: '', name: '', bookable: false, closeHour: 20)),
    FacilityKind('COURT', 'Sports court', Icons.sports_tennis_rounded, Amenity(amenityId: '', name: '', daysAhead: 7)),
    FacilityKind('LAWN', 'Party lawn', Icons.park_outlined,
        Amenity(amenityId: '', name: '', slotHours: 4, needsApproval: true, monthLimit: 1)),
    FacilityKind('TERRACE', 'Terrace', Icons.deck_outlined,
        Amenity(amenityId: '', name: '', slotHours: 4, needsApproval: true)),
    FacilityKind('PLAY_AREA', 'Play area', Icons.child_care_rounded, Amenity(amenityId: '', name: '', bookable: false)),
    FacilityKind('LIBRARY', 'Library', Icons.local_library_outlined,
        Amenity(amenityId: '', name: '', bookable: false, openHour: 9, closeHour: 20)),
    FacilityKind('GUEST_ROOM', 'Guest room', Icons.bed_outlined,
        Amenity(amenityId: '', name: '', openHour: 0, closeHour: 24, slotHours: 24, needsApproval: true)),
    FacilityKind('GUEST_PARKING', 'Guest parking', Icons.local_parking_rounded,
        Amenity(amenityId: '', name: '', openHour: 0, closeHour: 24, slotHours: 12, places: 4, daysAhead: 7)),
    FacilityKind('EV_CHARGING', 'EV charging', Icons.ev_station_outlined,
        Amenity(amenityId: '', name: '', openHour: 0, closeHour: 24, slotHours: 2, daysAhead: 7)),
    FacilityKind('COWORKING', 'Coworking room', Icons.laptop_mac_rounded,
        Amenity(amenityId: '', name: '', openHour: 8, slotHours: 2, places: 6, daysAhead: 7)),
    FacilityKind('OTHER', 'Other', Icons.event_available_outlined, Amenity(amenityId: '', name: '')),
  ];

  static FacilityKind of(String code) => all.firstWhere((k) => k.code == code, orElse: () => all.last);
}

/// "6 AM - 10 PM  |  Rs 1,500  |  Rs 2,000 deposit".
String facilityLine(Amenity a) => [
      a.openHour == 0 && a.closeHour == 24 ? trs('Day and night') : hoursLabel(a.openHour, a.closeHour),
      if (!a.bookable)
        trs('No booking needed')
      else ...[
        a.price == 0 ? trs('No charge') : rupees(a.price),
        if (a.deposit > 0) trs('{0} deposit').replaceAll('{0}', rupees(a.deposit)),
        if (a.places > 1) trs('{0} places').replaceAll('{0}', '${a.places}'),
      ],
    ].join('  |  ');

/// "Closed 2/1/2027 - 4/1/2027: Cleaning".
String closureLine(FacilityClosure c) => trs('Closed {0}: {1}')
    .replaceAll('{0}', c.fromDay == c.toDay ? dayLabel(c.fromDay) : '${dayLabel(c.fromDay)} - ${dayLabel(c.toDay)}')
    .replaceAll('{1}', c.reason);

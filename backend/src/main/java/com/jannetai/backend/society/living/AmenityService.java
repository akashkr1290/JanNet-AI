package com.jannetai.backend.society.living;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.living.LivingStore.AmenityRow;
import com.jannetai.backend.society.living.LivingStore.BookingRow;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityDayResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.SlotResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Booking the hall, gym or court. The Society Admin adds what can be booked,
 * with hours, slot length and price. The household that runs the flat books;
 * something with a price needs the right to pay. The price is paid to the
 * society directly; nothing is charged here.
 */
@Service
public class AmenityService {

    static final int MAX_UPCOMING_PER_FLAT = 3;

    private final SocietyJdbc societyJdbc;
    private final LivingStore store;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;

    public AmenityService(SocietyJdbc societyJdbc, LivingStore store, GateAccess access, SocietyAlerts alerts,
                          SocietyAudit audit, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    public List<AmenityResponse> list() {
        SocietyContext.require();
        return store.amenities(societyJdbc.current()).stream().map(AmenityService::response).toList();
    }

    public List<AmenityResponse> add(AmenityRequest r) {
        SocietyPermissions.requireAdmin();
        String name = GateRules.cleanName(r.name(), "Name");
        String details = GateRules.optional(r.details(), 300, "Details");
        int open = number(r.openHour(), 0, 23, "Opening hour");
        int close = number(r.closeHour(), 1, 24, "Closing hour");
        int slot = number(r.slotHours(), 1, 24, "Length of a booking");
        if (open + slot > close) {
            throw new IllegalArgumentException("At least one booking must fit between opening and closing");
        }
        int price = number(r.price() == null ? 0 : r.price(), 0, 1_000_000, "Price");
        int ahead = number(r.daysAhead() == null ? 30 : r.daysAhead(), 1, 90, "Days ahead");
        String id = UUID.randomUUID().toString();
        store.insertAmenity(societyJdbc.current(), new AmenityRow(0, id, name, details, open, close, slot, price, ahead));
        audit.record("AMENITY_ADDED", "AMENITY", id, name);
        return list();
    }

    /** No longer bookable; coming bookings are cancelled and the people told. */
    public List<AmenityResponse> remove(String amenityId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        var db = societyJdbc.current();
        AmenityRow a = find(amenityId);
        List<BookingRow> coming = store.bookingsFrom(db, null, today()).stream()
                .filter(b -> b.amenityId() == a.id() && !started(b.day(), b.startHour())).toList();
        societyJdbc.inTransaction(tx -> {
            store.removeAmenity(tx, a.id());
            coming.forEach(b -> store.cancelBooking(tx, b.id()));
            return null;
        });
        coming.forEach(b -> tellCancelled(society, b));
        audit.record("AMENITY_REMOVED", "AMENITY", amenityId, a.name());
        return list();
    }

    public AmenityDayResponse day(String amenityId, LocalDate day) {
        CurrentSociety society = SocietyContext.require();
        AmenityRow a = find(amenityId);
        LocalDate wanted = day == null ? today() : day;
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        Set<String> mine = access.myUnitIds(society);
        Map<Integer, BookingRow> taken = store.bookingsOn(societyJdbc.current(), a.id(), wanted).stream()
                .collect(Collectors.toMap(BookingRow::startHour, Function.identity()));
        List<SlotResponse> slots = new ArrayList<>();
        for (int start = a.openHour(); start + a.slotHours() <= a.closeHour(); start += a.slotHours()) {
            BookingRow b = taken.get(start);
            String state = b != null ? (mine.contains(b.unitId()) ? "MINE" : "TAKEN")
                    : started(wanted, start) || wanted.isAfter(today().plusDays(a.daysAhead())) ? "OVER" : "FREE";
            slots.add(new SlotResponse(start, start + a.slotHours(), state,
                    b != null && admin ? b.unitLabel() + ", " + b.createdByName() : null));
        }
        return new AmenityDayResponse(response(a), wanted, slots);
    }

    public BookingResponse book(String amenityId, BookRequest request) {
        CurrentSociety society = SocietyContext.require();
        AmenityRow a = find(amenityId);
        SocietyMembership flat = access.requireMyFlat(society, request.unitId());
        if (!access.myHomes(society).containsKey(flat.getUnitPublicId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the people who live in the flat can book");
        }
        if (a.price() > 0) {
            flat = access.requireMyFlat(society, request.unitId(), HomeRight.PAY);
        }
        LocalDate day = request.day();
        int start = request.startHour() == null ? -1 : request.startHour();
        boolean slot = start >= a.openHour() && start + a.slotHours() <= a.closeHour()
                && (start - a.openHour()) % a.slotHours() == 0;
        if (day == null || !slot || started(day, start) || day.isAfter(today().plusDays(a.daysAhead()))) {
            throw new IllegalArgumentException("Pick a free time within the next " + a.daysAhead() + " days");
        }
        rateLimiter.check(SocietyRateLimiter.Action.AMENITY_BOOKING);
        var db = societyJdbc.current();
        long upcoming = store.bookingsFrom(db, Set.of(flat.getUnitPublicId()), today()).stream()
                .filter(b -> b.amenityId() == a.id() && !started(b.day(), b.startHour())).count();
        if (upcoming >= MAX_UPCOMING_PER_FLAT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your flat already has " + MAX_UPCOMING_PER_FLAT + " coming bookings here. Cancel one first");
        }
        BookingRow row = new BookingRow(0, UUID.randomUUID().toString(), a.id(), a.name(), day, start,
                start + a.slotHours(), a.price(), flat.getUnitPublicId(), flat.getUnitLabel(), society.userId(),
                access.personName(society.userId()));
        if (!store.insertBooking(db, row)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Somebody just booked this time. Pick another one");
        }
        alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                society.name() + ": booking", a.name() + " is booked by " + row.unitLabel() + " for " + when(row) + ".");
        return response(society, row);
    }

    /** Coming bookings: the Society Admin sees all, others those of their flats. */
    public List<BookingResponse> bookings() {
        CurrentSociety society = SocietyContext.require();
        Set<String> units = society.hasRole(SocietyRole.SOCIETY_ADMIN) ? null : access.myHomes(society).keySet();
        return store.bookingsFrom(societyJdbc.current(), units, today()).stream()
                .filter(b -> !b.day().isEqual(today()) || !over(b)).map(b -> response(society, b)).toList();
    }

    public void cancel(String bookingId) {
        CurrentSociety society = SocietyContext.require();
        var db = societyJdbc.current();
        BookingRow b = store.booking(db, bookingId).filter(x -> mayCancel(society, x))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        if (started(b.day(), b.startHour()) || !store.cancelBooking(db, b.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking has started or is already cancelled");
        }
        if (b.createdByUserId() != society.userId()) {
            tellCancelled(society, b);
        }
    }

    private boolean mayCancel(CurrentSociety society, BookingRow b) {
        return society.hasRole(SocietyRole.SOCIETY_ADMIN) || b.createdByUserId() == society.userId()
                || access.myHomeIds(society, HomeRight.PAY).contains(b.unitId());
    }

    private void tellCancelled(CurrentSociety society, BookingRow b) {
        alerts.alertUser(b.createdByUserId(), society.name() + ": booking cancelled",
                "Your booking of " + b.amenityName() + " for " + when(b) + " was cancelled.");
    }

    private AmenityRow find(String amenityId) {
        return store.amenity(societyJdbc.current(), amenityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found"));
    }

    private static String when(BookingRow b) {
        return String.format("%s, %02d:00 to %02d:00", b.day(), b.startHour(), b.endHour());
    }

    private static LocalDateTime indianNow() {
        return LocalDateTime.now().atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).toLocalDateTime();
    }

    private static LocalDate today() {
        return GateRules.indianDate(LocalDateTime.now());
    }

    private static boolean started(LocalDate day, int startHour) {
        return !indianNow().isBefore(day.atStartOfDay().plusHours(startHour));
    }

    private static boolean over(BookingRow b) {
        return !indianNow().isBefore(b.day().atStartOfDay().plusHours(b.endHour()));
    }

    private static int number(Integer value, int min, int max, String what) {
        if (value == null || value < min || value > max) {
            throw new IllegalArgumentException(what + ": " + min + " to " + max);
        }
        return value;
    }

    private static AmenityResponse response(AmenityRow a) {
        return new AmenityResponse(a.publicId(), a.name(), a.details(), a.openHour(), a.closeHour(), a.slotHours(),
                a.price(), a.daysAhead());
    }

    private BookingResponse response(CurrentSociety society, BookingRow b) {
        return new BookingResponse(b.publicId(), b.amenityName(), b.day(), b.startHour(), b.endHour(), b.price(),
                b.unitLabel(), b.createdByName(), !started(b.day(), b.startHour()) && mayCancel(society, b));
    }
}

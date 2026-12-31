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
import com.jannetai.backend.society.gate.GateMedia;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.living.LivingStore.AmenityRow;
import com.jannetai.backend.society.living.LivingStore.BookingRow;
import com.jannetai.backend.society.living.LivingStore.ClosureRow;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityDayResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingDecision;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.ClosureRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ClosureResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.SlotResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The facilities of the society: hall, gym, pool, court, guest room, guest
 * parking and so on. The Society Admin sets hours, price, deposit and rules,
 * closes a facility for some days and approves bookings where wanted. The
 * household that runs the flat books; something with a price or a deposit needs
 * the right to pay. Both are paid to the society directly; nothing is charged here.
 */
@Service
public class AmenityService {

    static final int MAX_UPCOMING_PER_FLAT = 3;
    static final Set<String> KINDS = Set.of("HALL", "GYM", "POOL", "COURT", "LAWN", "TERRACE", "PLAY_AREA", "LIBRARY",
            "GUEST_ROOM", "GUEST_PARKING", "EV_CHARGING", "COWORKING", "OTHER");

    private final SocietyJdbc societyJdbc;
    private final LivingStore store;
    private final GateAccess access;
    private final GateMedia media;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;

    public AmenityService(SocietyJdbc societyJdbc, LivingStore store, GateAccess access, GateMedia media,
                          SocietyAlerts alerts, SocietyAudit audit, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.media = media;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    public List<AmenityResponse> list() {
        SocietyContext.require();
        var db = societyJdbc.current();
        List<ClosureRow> closed = store.closures(db, null, today());
        return store.amenities(db).stream().map(a -> response(a, closed)).toList();
    }

    // ----- the Society Admin -----

    public List<AmenityResponse> add(AmenityRequest request) {
        SocietyPermissions.requireAdmin();
        AmenityRow row = row(UUID.randomUUID().toString(), request);
        store.insertAmenity(societyJdbc.current(), row);
        audit.record("AMENITY_ADDED", "AMENITY", row.publicId(), row.name());
        return list();
    }

    /** Coming bookings keep the hours and the price they were made with. */
    public List<AmenityResponse> change(String amenityId, AmenityRequest request) {
        SocietyPermissions.requireAdmin();
        find(amenityId);
        AmenityRow row = row(amenityId, request);
        store.updateAmenity(societyJdbc.current(), row);
        audit.record("AMENITY_CHANGED", "AMENITY", amenityId, row.name());
        return list();
    }

    /** A new photo, or none when the file is missing. */
    public List<AmenityResponse> photo(String amenityId, MultipartFile photo) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        AmenityRow a = find(amenityId);
        MultipartFile clean = media.validate(photo);
        String key = clean == null ? null : media.store(clean, society.publicId(), UUID.randomUUID().toString()).storageKey();
        store.setPhoto(societyJdbc.current(), a.id(), key);
        if (a.photoKey() != null) {
            media.delete(a.photoKey());
        }
        return list();
    }

    /** No longer there; coming bookings are cancelled and the people told. */
    public List<AmenityResponse> remove(String amenityId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        AmenityRow a = find(amenityId);
        List<BookingRow> coming = coming(a);
        societyJdbc.inTransaction(tx -> {
            store.removeAmenity(tx, a.id());
            coming.forEach(b -> store.cancelBooking(tx, b.id()));
            return null;
        });
        coming.forEach(b -> tellCancelled(society, b, null));
        audit.record("AMENITY_REMOVED", "AMENITY", amenityId, a.name());
        return list();
    }

    /** Closed for some days; bookings on these days are cancelled and the people told why. */
    public List<AmenityResponse> close(String amenityId, ClosureRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        AmenityRow a = find(amenityId);
        String reason = GateRules.optional(request.reason(), 120, "Reason");
        if (reason == null) {
            throw new IllegalArgumentException("Write why it is closed");
        }
        LocalDate from = request.fromDay();
        LocalDate to = request.toDay() == null ? from : request.toDay();
        if (from == null || from.isBefore(today()) || to.isBefore(from) || to.isAfter(today().plusDays(365))) {
            throw new IllegalArgumentException("Pick days from today on, within one year");
        }
        ClosureRow row = new ClosureRow(0, UUID.randomUUID().toString(), a.id(), from, to, reason);
        List<BookingRow> hit = societyJdbc.inTransaction(tx -> {
            store.lockAmenity(tx, a.id());
            store.insertClosure(tx, row, society.userId());
            List<BookingRow> found = coming(tx, a).stream().filter(b -> row.on(b.day())).toList();
            found.forEach(b -> store.cancelBooking(tx, b.id()));
            return found;
        });
        hit.forEach(b -> tellCancelled(society, b, reason));
        audit.record("AMENITY_CLOSED", "AMENITY", amenityId, a.name() + ", " + from + " to " + to + ": " + reason);
        return list();
    }

    public List<AmenityResponse> openAgain(String amenityId, String closureId) {
        SocietyPermissions.requireAdmin();
        AmenityRow a = find(amenityId);
        if (!store.deleteClosure(societyJdbc.current(), a.id(), closureId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found");
        }
        audit.record("AMENITY_OPENED", "AMENITY", amenityId, a.name());
        return list();
    }

    public BookingResponse decide(String bookingId, BookingDecision decision) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        var db = societyJdbc.current();
        BookingRow b = store.booking(db, bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        String note = GateRules.optional(decision.note(), 200, "Note");
        if (!decision.approve() && note == null) {
            throw new IllegalArgumentException("Write why you refuse");
        }
        if (started(b.day(), b.startHour())
                || !store.decideBooking(db, b.id(), decision.approve(), note, access.personName(society.userId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking is already decided, cancelled or over");
        }
        audit.record(decision.approve() ? "BOOKING_APPROVED" : "BOOKING_REFUSED", "BOOKING", bookingId,
                b.amenityName() + ", " + b.unitLabel() + ", " + b.day());
        alerts.alertUser(b.createdByUserId(), society.name() + (decision.approve() ? ": booking approved" : ": booking refused"),
                "Your booking of " + b.amenityName() + " for " + when(b) + (decision.approve() ? " is approved." : " was refused.")
                        + (note == null ? "" : " " + note));
        return response(society, new BookingRow(b.id(), b.publicId(), b.amenityId(), b.amenityName(), b.day(), b.startHour(),
                b.endHour(), b.placeNo(), b.price(), b.deposit(), b.guests(), b.note(),
                decision.approve() ? "BOOKED" : "REFUSED", note, b.unitId(), b.unitLabel(), b.createdByUserId(),
                b.createdByName(), b.paidOn()), Set.of());
    }

    // ----- everybody -----

    public AmenityDayResponse day(String amenityId, LocalDate day) {
        CurrentSociety society = SocietyContext.require();
        AmenityRow a = find(amenityId);
        var db = societyJdbc.current();
        LocalDate wanted = day == null ? today() : day;
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        Set<String> mine = access.myUnitIds(society);
        List<ClosureRow> closures = store.closures(db, a.id(), today());
        ClosureRow closed = closures.stream().filter(c -> c.on(wanted)).findFirst().orElse(null);
        List<BookingRow> taken = store.bookingsOn(db, a.id(), wanted);
        List<SlotResponse> slots = new ArrayList<>();
        for (int start = a.openHour(); a.bookable() && start + a.slotHours() <= a.closeHour(); start += a.slotHours()) {
            List<BookingRow> now = at(taken, start, start + a.slotHours());
            int free = Math.max(0, a.places() - now.size());
            String state = closed != null ? "CLOSED"
                    : now.stream().anyMatch(b -> mine.contains(b.unitId())) ? "MINE"
                    : started(wanted, start) || wanted.isAfter(today().plusDays(a.daysAhead())) ? "OVER"
                    : free == 0 ? "TAKEN" : "FREE";
            slots.add(new SlotResponse(start, start + a.slotHours(), state, "FREE".equals(state) ? free : 0,
                    !admin || now.isEmpty() ? null : String.join("; ",
                            now.stream().map(b -> b.unitLabel() + ", " + b.createdByName()).toList())));
        }
        return new AmenityDayResponse(response(a, closures), wanted, closed == null ? null : closed.reason(), slots);
    }

    public BookingResponse book(String amenityId, BookRequest request) {
        CurrentSociety society = SocietyContext.require();
        AmenityRow a = find(amenityId);
        if (!a.bookable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This is open to everybody, no booking needed");
        }
        SocietyMembership member = access.requireMyFlat(society, request.unitId());
        if (!access.myHomes(society).containsKey(member.getUnitPublicId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the people who live in the flat can book");
        }
        SocietyMembership flat = a.price() + a.deposit() == 0 ? member
                : access.requireMyFlat(society, request.unitId(), HomeRight.PAY);
        LocalDate day = request.day();
        int start = request.startHour() == null ? -1 : request.startHour();
        boolean slot = start >= a.openHour() && start + a.slotHours() <= a.closeHour()
                && (start - a.openHour()) % a.slotHours() == 0;
        if (day == null || !slot || started(day, start) || day.isAfter(today().plusDays(a.daysAhead()))) {
            throw new IllegalArgumentException("Pick a free time within the next " + a.daysAhead() + " days");
        }
        Integer guests = request.guests() == null ? null
                : number(request.guests(), 1, a.maxPeople() == null ? 1000 : a.maxPeople(), "Number of people");
        String note = GateRules.optional(request.note(), 200, "Note");
        rateLimiter.check(SocietyRateLimiter.Action.AMENITY_BOOKING);
        String name = access.personName(society.userId());
        BookingRow row = societyJdbc.inTransaction(tx -> {
            store.lockAmenity(tx, a.id());
            checkRules(tx, a, flat.getUnitPublicId(), day);
            List<BookingRow> now = at(store.bookingsOn(tx, a.id(), day), start, start + a.slotHours());
            if (now.stream().anyMatch(b -> b.unitId().equals(flat.getUnitPublicId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Your flat already has this time");
            }
            int place = 1;
            while (hasPlace(now, place)) {
                place++;
            }
            BookingRow b = new BookingRow(0, UUID.randomUUID().toString(), a.id(), a.name(), day, start,
                    start + a.slotHours(), place, a.price(), a.deposit(), guests, note,
                    a.needsApproval() ? "WAITING" : "BOOKED", null, flat.getUnitPublicId(), flat.getUnitLabel(),
                    society.userId(), name, null);
            if (place > a.places() || !store.insertBooking(tx, b)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Somebody just booked this time. Pick another one");
            }
            return b;
        });
        alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                society.name() + (a.needsApproval() ? ": booking to approve" : ": booking"), row.unitLabel()
                        + (a.needsApproval() ? " asks for " : " booked ") + a.name() + ", " + when(row) + ".");
        return response(society, row, Set.of());
    }

    private void checkRules(NamedParameterJdbcTemplate tx, AmenityRow a, String unitId, LocalDate day) {
        store.closures(tx, a.id(), today()).stream().filter(c -> c.on(day)).findFirst().ifPresent(c -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Closed on this day: " + c.reason());
        });
        if (a.noDues() && store.flatsWithLateBills(tx, today()).contains(unitId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Pay the late bills of your flat first, then you can book");
        }
        LocalDate first = day.withDayOfMonth(1);
        List<BookingRow> ofFlat = store.bookingsFrom(tx, Set.of(unitId), first.isBefore(today()) ? first : today())
                .stream().filter(b -> b.amenityId() == a.id()).toList();
        if (ofFlat.stream().filter(b -> !started(b.day(), b.startHour())).count() >= MAX_UPCOMING_PER_FLAT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your flat already has " + MAX_UPCOMING_PER_FLAT + " coming bookings here. Cancel one first");
        }
        if (a.monthLimit() != null && ofFlat.stream()
                .filter(b -> b.day().withDayOfMonth(1).equals(first)).count() >= a.monthLimit()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "One flat can book this at most " + a.monthLimit() + " times a month");
        }
    }

    /** Coming bookings: the Society Admin sees all (waiting ones first), others those of their flats. */
    public List<BookingResponse> bookings() {
        CurrentSociety society = SocietyContext.require();
        var db = societyJdbc.current();
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        Set<String> units = admin ? null : access.myHomes(society).keySet();
        Set<String> late = admin ? store.flatsWithLateBills(db, today()) : Set.of();
        return store.bookingsFrom(db, units, today()).stream()
                .filter(b -> "WAITING".equals(b.status()) ? !started(b.day(), b.startHour()) : !over(b))
                .sorted(Comparator.comparing((BookingRow b) -> !(admin && "WAITING".equals(b.status()))))
                .map(b -> response(society, b, late)).toList();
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
            tellCancelled(society, b, null);
        }
    }

    // ----- helpers -----

    private static AmenityRow row(String id, AmenityRequest r) {
        String name = GateRules.cleanName(r.name(), "Name");
        String kind = r.kind() == null ? "OTHER" : r.kind();
        if (!KINDS.contains(kind)) {
            throw new IllegalArgumentException("Unknown kind of facility");
        }
        String details = GateRules.optional(r.details(), 300, "Rules");
        int open = number(r.openHour(), 0, 23, "Opening hour");
        int close = number(r.closeHour(), 1, 24, "Closing hour");
        boolean bookable = !Boolean.FALSE.equals(r.bookable());
        int slot = number(!bookable && r.slotHours() == null ? 1 : r.slotHours(), 1, 24, "Length of a booking");
        if (open >= close) {
            throw new IllegalArgumentException("It must close after it opens");
        }
        if (open + slot > close) {
            throw new IllegalArgumentException("At least one booking must fit between opening and closing");
        }
        return new AmenityRow(0, id, name, kind, details, bookable, open, close, slot,
                number(or(r.places(), 1), 1, 50, "Places"),
                r.maxPeople() == null ? null : number(r.maxPeople(), 1, 1000, "People at most"),
                number(or(r.price(), 0), 0, 1_000_000, "Price"), number(or(r.deposit(), 0), 0, 1_000_000, "Deposit"),
                number(or(r.daysAhead(), 30), 1, 90, "Days ahead"), Boolean.TRUE.equals(r.needsApproval()),
                r.monthLimit() == null ? null : number(r.monthLimit(), 1, 31, "Bookings a month"),
                Boolean.TRUE.equals(r.noDues()), null);
    }

    private static int or(Integer value, int otherwise) {
        return value == null ? otherwise : value;
    }

    private List<BookingRow> coming(AmenityRow a) {
        return coming(societyJdbc.current(), a);
    }

    private List<BookingRow> coming(NamedParameterJdbcTemplate db, AmenityRow a) {
        return store.bookingsFrom(db, null, today()).stream()
                .filter(b -> b.amenityId() == a.id() && !started(b.day(), b.startHour())).toList();
    }

    /** Bookings that overlap this time; the hours may have been different when they were made. */
    private static List<BookingRow> at(List<BookingRow> ofDay, int start, int end) {
        return ofDay.stream().filter(b -> b.startHour() < end && b.endHour() > start).toList();
    }

    private static boolean hasPlace(List<BookingRow> bookings, int place) {
        return bookings.stream().anyMatch(b -> b.placeNo() == place);
    }

    private boolean mayCancel(CurrentSociety society, BookingRow b) {
        return society.hasRole(SocietyRole.SOCIETY_ADMIN) || b.createdByUserId() == society.userId()
                || access.myHomeIds(society, HomeRight.PAY).contains(b.unitId());
    }

    private void tellCancelled(CurrentSociety society, BookingRow b, String why) {
        alerts.alertUser(b.createdByUserId(), society.name() + ": booking cancelled",
                "Your booking of " + b.amenityName() + " for " + when(b) + " was cancelled."
                        + (why == null ? "" : " " + why));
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

    private AmenityResponse response(AmenityRow a, List<ClosureRow> closures) {
        List<ClosureRow> own = closures.stream().filter(c -> c.amenityId() == a.id()).toList();
        LocalDate today = today();
        return new AmenityResponse(a.publicId(), a.name(), a.kind(), a.details(), a.bookable(), a.openHour(), a.closeHour(),
                a.slotHours(), a.places(), a.maxPeople(), a.price(), a.deposit(), a.daysAhead(), a.needsApproval(),
                a.monthLimit(), a.noDues(), media.url(a.photoKey()), own.stream().anyMatch(c -> c.on(today)),
                own.stream().map(c -> new ClosureResponse(c.publicId(), c.fromDay(), c.toDay(), c.reason())).toList());
    }

    private BookingResponse response(CurrentSociety society, BookingRow b, Set<String> late) {
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        boolean coming = !started(b.day(), b.startHour()) && !"REFUSED".equals(b.status());
        return new BookingResponse(b.publicId(), b.amenityName(), b.day(), b.startHour(), b.endHour(), b.price(), b.deposit(),
                b.guests(), b.note(), b.status(), b.decisionNote(), b.unitLabel(), b.createdByName(),
                admin ? late.contains(b.unitId()) : null, coming && mayCancel(society, b),
                coming && admin && "WAITING".equals(b.status()), b.paidOn() != null);
    }
}

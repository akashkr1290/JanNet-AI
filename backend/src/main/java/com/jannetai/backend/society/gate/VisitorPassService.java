package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.gate.dto.CreatePassRequest;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.PassResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pre-approved guests. A resident makes a one-time 6-digit code for a guest
 * and a time window and shares it (WhatsApp, SMS); the guard enters the code
 * and the guest goes in without a call to the flat. The resident is told when
 * the code is used. A code can be cancelled until it is used. A regular code
 * (parents, a tutor) works every time for up to 90 days, until it is cancelled.
 */
@Service
public class VisitorPassService {

    /** A guest may come this much before the start of the window. */
    static final int EARLY_MINUTES = 30;
    static final int MAX_ACTIVE_PER_PERSON = 20;
    static final int MAX_DAYS_AHEAD = 30;
    static final int MAX_REGULAR_DAYS = 90;
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("dd MMM, h:mm a", Locale.ENGLISH);

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final GateService gateService;
    private final SocietyAlerts alerts;
    private final SocietyRateLimiter rateLimiter;

    public VisitorPassService(SocietyJdbc societyJdbc, GateStore store, GateAccess access, GateService gateService,
                              SocietyAlerts alerts, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.gateService = gateService;
        this.alerts = alerts;
        this.rateLimiter = rateLimiter;
    }

    /** A resident pre-approves a guest for one of their own flats. */
    public PassResponse create(CreatePassRequest request) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, request.unitId(), HomeRight.MAKE_CODES);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String guest = GateRules.cleanName(request.guestName(), "Guest name");
        String kind = GateRules.cleanKind(request.kind() == null ? "GUEST" : request.kind());
        int count = GateRules.cleanCount(request.guestCount());
        String plate = GateRules.cleanPlate(request.vehiclePlate());
        int hours = request.validHours() == null ? 12 : request.validHours();
        if (hours < 1 || hours > 72) {
            throw new IllegalArgumentException("The code can work for 1 to 72 hours");
        }
        Integer days = request.validDays();
        if (days != null && (days < 2 || days > MAX_REGULAR_DAYS)) {
            throw new IllegalArgumentException("The code can work for 2 to " + MAX_REGULAR_DAYS + " days");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = request.validFrom() == null ? now : fromIndianTime(request.validFrom());
        if (from.isBefore(now.minusMinutes(5))) {
            from = now;
        }
        if (from.isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
            throw new IllegalArgumentException("Pick a time within the next " + MAX_DAYS_AHEAD + " days");
        }
        rateLimiter.check(SocietyRateLimiter.Action.VISITOR_PASS);
        if (store.countActivePassesBy(db, society.userId()) >= MAX_ACTIVE_PER_PERSON) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already have " + MAX_ACTIVE_PER_PERSON + " codes waiting. Cancel one first.");
        }
        String code = freeCode(db);
        PassRow pass = new PassRow(0, UUID.randomUUID().toString(), code, flat.getUnitPublicId(), flat.getUnitLabel(),
                society.userId(), access.personName(society.userId()), guest, kind, count, plate, from,
                days == null ? from.plusHours(hours) : from.plusDays(days), "ACTIVE", null, now, days != null);
        store.insertPass(db, pass);
        return toResponse(society, store.findPass(db, pass.publicId()).orElseThrow(), true);
    }

    /** Codes I made in the last 30 days: waiting ones first, then the newest. */
    public List<PassResponse> mine() {
        CurrentSociety society = SocietyContext.require();
        LocalDateTime now = LocalDateTime.now();
        return store.passesBy(societyJdbc.current(), society.userId(), now.minusDays(30), 100).stream()
                .sorted(Comparator.comparing((PassRow p) -> !"ACTIVE".equals(p.status()))
                        .thenComparing(PassRow::createdAt, Comparator.reverseOrder()))
                .map(p -> toResponse(society, p, true))
                .toList();
    }

    /** The resident who made a waiting code cancels it. */
    public PassResponse cancel(String passPublicId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PassRow pass = store.findPass(db, passPublicId)
                .filter(p -> p.createdByUserId() == society.userId())
                .orElseThrow(VisitorPassService::notFound);
        if (!"ACTIVE".equals(pass.status())
                || !store.updateActivePass(db, pass.id(), "status = 'CANCELLED', cancelled_at = :now",
                new MapSqlParameterSource("now", LocalDateTime.now()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This code is already used, cancelled or over");
        }
        return toResponse(society, store.findPass(db, passPublicId).orElseThrow(), true);
    }

    /** Guard: what a code is for, before letting the guest in (404 when it does not work now). */
    public PassResponse check(String code) {
        CurrentSociety society = access.requireDesk();
        return toResponse(society, usable(societyJdbc.current(), code, LocalDateTime.now()), false);
    }

    /** Guard: the guest goes in with the code and the resident is told; a one-time code is used up. */
    public GateEntryResponse use(String code, String vehiclePlate) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        LocalDateTime now = LocalDateTime.now();
        PassRow pass = usable(db, code, now);
        String plate = GateRules.cleanPlate(vehiclePlate);
        if (plate == null) {
            plate = pass.vehiclePlate();
        }
        gateService.checkNotBlocked(db, null, plate);
        String publicId = UUID.randomUUID().toString();
        String finalPlate = plate;
        societyJdbc.inTransaction(tx -> {
            if (!store.updateActivePass(tx, pass.id(), pass.regular() ? "used_at = :now" : "status = 'USED', used_at = :now",
                    new MapSqlParameterSource("now", now))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This code was just used");
            }
            long entryId = store.insertEntry(tx, new NewEntry(publicId, pass.kind(), pass.guestName(), null,
                    pass.guestCount(), finalPlate, finalPlate == null ? null : "CAR", null, pass.unitPublicId(),
                    pass.unitLabel(), GateStatus.INSIDE, "PASS", pass.id(), null, society.userId(),
                    access.personName(society.userId()), now, now));
            store.updateEntry(tx, entryId, EnumSet.of(GateStatus.INSIDE),
                    "decided_by_user_id = :by, decided_by_name = :name, decided_at = :now",
                    new MapSqlParameterSource("by", pass.createdByUserId()).addValue("name", pass.createdByName())
                            .addValue("now", now));
            return entryId;
        });
        alerts.alertUser(pass.createdByUserId(), society.name() + ": guest arrived",
                pass.guestName() + " came in with your code for " + pass.unitLabel() + ".");
        return gateService.detail(publicId);
    }

    /** The ACTIVE pass for this code whose window is open now; 404 otherwise. */
    PassRow usable(NamedParameterJdbcTemplate db, String code, LocalDateTime now) {
        String clean = code == null ? "" : code.replaceAll("[^0-9]", "");
        if (clean.length() != 6) {
            throw new IllegalArgumentException("Enter the 6-digit code");
        }
        return store.activePassesWithCode(db, clean).stream()
                .filter(p -> !now.isBefore(p.validFrom().minusMinutes(EARLY_MINUTES)) && now.isBefore(p.validUntil()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This code does not work now. Ask the guest to check the code, or call the flat."));
    }

    /** A code no ACTIVE pass uses. */
    String freeCode(NamedParameterJdbcTemplate db) {
        for (int attempt = 0; attempt < 20; attempt++) {
            String code = GateRules.newCode();
            if (store.activePassesWithCode(db, code).isEmpty()) {
                return code;
            }
        }
        throw new IllegalStateException("Could not find a free visitor code");
    }

    PassResponse toResponse(CurrentSociety society, PassRow p, boolean mine) {
        String share = mine && "ACTIVE".equals(p.status())
                ? "Your entry code for " + society.name() + ", " + p.unitLabel() + ": " + p.code() + ". Valid "
                + shown(p.validFrom()) + " to " + shown(p.validUntil())
                + (p.regular() ? " (works every time)" : " (one entry)") + ". Show it to the guard at the gate."
                : null;
        return new PassResponse(p.publicId(), p.code(), p.unitPublicId(), p.unitLabel(), p.guestName(), p.kind(),
                p.guestCount(), p.vehiclePlate(), p.validFrom(), p.validUntil(), p.status(), p.usedAt(), p.createdAt(),
                p.createdByName(), share, p.regular(),
                share == null ? null : VisitorCodePage.PUBLIC_PATH + society.publicId() + "/" + p.publicId());
    }

    /** A time typed in Indian time, as stored (UTC). */
    static LocalDateTime fromIndianTime(LocalDateTime indian) {
        return indian.atZone(GateRules.ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    static String shown(LocalDateTime utc) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).format(SHOWN);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Visitor code not found");
    }
}

package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.workforce.WorkforceStore.GatePassRow;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperUnitRow;
import com.jannetai.backend.society.workforce.WorkforceStore.RatingRow;
import com.jannetai.backend.society.workforce.WorkforceStore.VisitRow;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.AttendanceResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GateHelperResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GatePassResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.HelperFlat;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.HelperResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.VisitResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Daily help: maids, cooks, drivers and others who come every day.
 *
 * <p>A resident adds a person to their flat by name, mobile number and type.
 * One person is one row even when they work in several flats: another flat
 * adding the same mobile number links them instead of adding them twice. Each
 * person gets a 6-digit gate code that stays the same. The guard marks them
 * in and out (by code or name); the flats that want it are told each time.
 * Residents see only their own flats, the gate code and the month's days;
 * guards see every flat the person works in.
 */
@Service
public class DailyHelpService {

    private final SocietyJdbc societyJdbc;
    private final WorkforceStore store;
    private final GateStore gateStore;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;

    public DailyHelpService(SocietyJdbc societyJdbc, WorkforceStore store, GateStore gateStore, GateAccess access,
                            SocietyAlerts alerts, SocietyAudit audit, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.gateStore = gateStore;
        this.access = access;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    // ----- residents -----

    public List<HelperResponse> mine() {
        CurrentSociety society = SocietyContext.require();
        Set<String> myUnits = access.myHomes(society).keySet();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<HelperRow> helpers = store.helpersForUnits(db, myUnits);
        return toResidentResponses(society, db, helpers, myUnits);
    }

    public HelperResponse add(String unitId, String name, String phone, String kind) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, unitId, HomeRight.MANAGE_HELP);
        String cleanName = GateRules.cleanName(name, "Name");
        String cleanPhone = GateRules.cleanPhone(phone);
        if (cleanPhone == null) {
            throw new IllegalArgumentException("Enter a 10-digit mobile number");
        }
        String cleanKind = WorkforceRules.helperKind(kind);
        rateLimiter.check(SocietyRateLimiter.Action.DAILY_HELP_ADD);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        gateStore.matchingBlock(db, cleanPhone, null).ifPresent(b -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The Society Admin has blocked this mobile number: " + b.reason());
        });
        if (store.unitCount(db, unitId) >= WorkforceRules.MAX_HELPERS_PER_FLAT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A flat can have at most " + WorkforceRules.MAX_HELPERS_PER_FLAT + " daily help");
        }
        Optional<HelperRow> existing = store.helperByPhone(db, cleanPhone);
        long helperId;
        if (existing.isPresent()) {
            HelperRow h = existing.get();
            helperId = h.id();
            if ("REMOVED".equals(h.status())) {
                store.reactivateHelper(db, helperId, cleanName, cleanKind, freeCode(db));
            }
            if (!store.linkUnit(db, helperId, unitId, flat.getUnitLabel(), society.userId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Already added to " + flat.getUnitLabel());
            }
        } else {
            helperId = store.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), cleanName, cleanPhone,
                    cleanKind, freeCode(db), "ACTIVE", society.userId(), null));
            store.linkUnit(db, helperId, unitId, flat.getUnitLabel(), society.userId());
        }
        HelperRow saved = store.helpersByIds(db, List.of(helperId)).get(0);
        return toResidentResponses(society, db, List.of(saved), access.myHomes(society).keySet()).get(0);
    }

    /** The person no longer works in this flat; when no flat is left they are removed and the code stops working. */
    public void removeFromFlat(String helperPublicId, String unitId) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, unitId, HomeRight.MANAGE_HELP);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).orElseThrow(DailyHelpService::notFound);
        if (!store.unlinkUnit(db, h.id(), unitId)) {
            throw notFound();
        }
        if (store.linkedUnitCount(db, h.id()) == 0) {
            store.removeHelper(db, h.id());
        }
        audit.record("DAILY_HELP_REMOVED", "DAILY_HELP", h.publicId(),
                h.name() + " (" + WorkforceRules.helperKindLabel(h.kind()) + ") removed from " + flat.getUnitLabel());
    }

    public HelperResponse setNotify(String helperPublicId, String unitId, Boolean notify) {
        CurrentSociety society = SocietyContext.require();
        access.requireMyHome(society, unitId, HomeRight.MANAGE_HELP);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).orElseThrow(DailyHelpService::notFound);
        if (!store.setNotify(db, h.id(), unitId, notify == null || notify)) {
            throw notFound();
        }
        return toResidentResponses(society, db, List.of(h), access.myHomes(society).keySet()).get(0);
    }

    /** What my flat pays for one day, to work out the month; null clears it. Other flats never see it. */
    public HelperResponse setDayRate(String helperPublicId, String unitId, Integer rupees) {
        if (rupees != null && (rupees < 1 || rupees > 100_000)) {
            throw new IllegalArgumentException("Pay for one day: 1 to 100000 rupees");
        }
        CurrentSociety society = SocietyContext.require();
        access.requireMyHome(society, unitId, HomeRight.MANAGE_HELP);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).orElseThrow(DailyHelpService::notFound);
        if (!store.setDayRate(db, h.id(), unitId, rupees)) {
            throw notFound();
        }
        return toResidentResponses(society, db, List.of(h), access.myHomes(society).keySet()).get(0);
    }

    /** 1 to 5 stars from a resident of a flat the person works in; a new rating replaces the old one. */
    public HelperResponse rate(String helperPublicId, Integer stars) {
        if (stars == null || stars < 1 || stars > 5) {
            throw new IllegalArgumentException("Give 1 to 5 stars");
        }
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Set<String> homes = access.myHomes(society).keySet();
        HelperRow h = store.helper(db, helperPublicId).filter(x -> worksInOneOf(db, x, homes))
                .orElseThrow(DailyHelpService::notFound);
        store.rate(db, h.id(), society.userId(), stars);
        return toResidentResponses(society, db, List.of(h), homes).get(0);
    }

    /** What the person may take out of the society on one day (today to 7 days ahead); the guard sees it. */
    public HelperResponse addPass(String helperPublicId, String unitId, String items, LocalDate validOn) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, unitId, HomeRight.MANAGE_HELP);
        String cleanItems = GateRules.optional(items, 200, "Items");
        if (cleanItems == null) {
            throw new IllegalArgumentException("Write what may be taken out");
        }
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        LocalDate day = validOn == null ? today : validOn;
        if (day.isBefore(today) || day.isAfter(today.plusDays(7))) {
            throw new IllegalArgumentException("Pick a day within the next 7 days");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).filter(x -> worksInOneOf(db, x, Set.of(unitId)))
                .orElseThrow(DailyHelpService::notFound);
        long open = store.openGatePasses(db, List.of(h.id()), today).stream()
                .filter(p -> p.unitId().equals(unitId)).count();
        if (open >= 10) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "10 passes are open already. Cancel one first");
        }
        store.insertGatePass(db, new GatePassRow(0, UUID.randomUUID().toString(), h.id(), unitId, flat.getUnitLabel(),
                cleanItems, day, access.personName(society.userId())), society.userId());
        return toResidentResponses(society, db, List.of(h), access.myHomes(society).keySet()).get(0);
    }

    public void cancelPass(String passPublicId) {
        CurrentSociety society = SocietyContext.require();
        if (!store.cancelGatePass(societyJdbc.current(), passPublicId,
                access.myHomeIds(society, HomeRight.MANAGE_HELP))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pass not found");
        }
    }

    private boolean worksInOneOf(NamedParameterJdbcTemplate db, HelperRow h, Set<String> units) {
        return "ACTIVE".equals(h.status()) && store.helperUnits(db, List.of(h.id())).getOrDefault(h.id(), List.of())
                .stream().anyMatch(u -> units.contains(u.unitId()));
    }

    private static GatePassResponse passResponse(GatePassRow p) {
        return new GatePassResponse(p.publicId(), p.unitId(), p.unitLabel(), p.items(), p.validOn(), p.createdByName());
    }

    /** One month of attendance (Indian dates). Residents of a linked flat, guards and the Society Admin. */
    public AttendanceResponse attendance(String helperPublicId, String month) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).orElseThrow(DailyHelpService::notFound);
        if (!GateRules.isDesk(society.roles())) {
            Set<String> mine = access.myHomes(society).keySet();
            boolean linked = store.helperUnits(db, List.of(h.id())).getOrDefault(h.id(), List.of()).stream()
                    .anyMatch(u -> mine.contains(u.unitId()));
            if (!linked) {
                throw notFound();
            }
        }
        YearMonth ym = parseMonth(month);
        LocalDateTime from = GateRules.dayInUtc(ym.atDay(1))[0];
        LocalDateTime to = GateRules.dayInUtc(ym.plusMonths(1).atDay(1))[0];
        List<VisitRow> visits = store.visitsBetween(db, List.of(h.id()), from, to);
        TreeSet<LocalDate> days = new TreeSet<>();
        visits.forEach(v -> days.add(GateRules.indianDate(v.inAt())));
        return new AttendanceResponse(h.publicId(), h.name(), h.kind(), ym.toString(), days.size(), List.copyOf(days),
                visits.stream().map(v -> new VisitResponse(v.inAt(), v.inByName(), v.outAt(), v.outByName())).toList());
    }

    // ----- guard -----

    /** Guard: find by the 6-digit code, or by name (2+ letters). */
    public List<GateHelperResponse> lookup(String query) {
        access.requireDesk();
        String q = query == null ? "" : query.strip();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String digits = q.replaceAll("\\s", "");
        List<HelperRow> found;
        if (digits.matches("^[0-9]{6}$")) {
            found = store.activeHelperByCode(db, digits).map(List::of).orElse(List.of());
        } else if (q.length() >= 2) {
            found = store.searchActiveHelpers(db, q);
        } else {
            throw new IllegalArgumentException("Enter the 6-digit gate code or at least 2 letters of the name");
        }
        return toGateResponses(db, found);
    }

    public List<GateHelperResponse> insideNow() {
        access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Set<Long> ids = new LinkedHashSet<>();
        store.openVisits(db).forEach(v -> ids.add(v.helperId()));
        return toGateResponses(db, store.helpersByIds(db, ids));
    }

    public GateHelperResponse markIn(String helperPublicId) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).filter(x -> "ACTIVE".equals(x.status()))
                .orElseThrow(DailyHelpService::notFound);
        gateStore.matchingBlock(db, h.phone(), null).ifPresent(b -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Blocked by the Society Admin: " + b.reason() + ". Do not let them in; call the Society Admin.");
        });
        if (store.openVisit(db, h.id()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, h.name() + " is already inside");
        }
        LocalDateTime now = LocalDateTime.now();
        store.insertVisit(db, h.id(), now, access.personName(society.userId()));
        audit.record("DAILY_HELP_IN", "DAILY_HELP", h.publicId(), h.name() + " marked in");
        tellFlats(society, db, h, WorkforceRules.helperKindLabel(h.kind()) + " " + h.name() + " came in at "
                + WorkforceRules.clock(now) + ".");
        return toGateResponses(db, List.of(h)).get(0);
    }

    public GateHelperResponse markOut(String helperPublicId) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        HelperRow h = store.helper(db, helperPublicId).orElseThrow(DailyHelpService::notFound);
        VisitRow open = store.openVisit(db, h.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, h.name() + " is not inside"));
        LocalDateTime now = LocalDateTime.now();
        String guard = access.personName(society.userId());
        if (store.closeVisit(db, open.id(), now, guard)) {
            store.useGatePasses(db, h.id(), GateRules.indianDate(now), now, guard);
            audit.record("DAILY_HELP_OUT", "DAILY_HELP", h.publicId(), h.name() + " marked out");
            tellFlats(society, db, h, WorkforceRules.helperKindLabel(h.kind()) + " " + h.name() + " left at "
                    + WorkforceRules.clock(now) + ".");
        }
        return toGateResponses(db, List.of(h)).get(0);
    }

    // ----- helpers -----

    private void tellFlats(CurrentSociety society, NamedParameterJdbcTemplate db, HelperRow h, String message) {
        Set<Long> users = new LinkedHashSet<>();
        for (HelperUnitRow u : store.helperUnits(db, List.of(h.id())).getOrDefault(h.id(), List.of())) {
            if (u.alertsOn()) {
                access.residentsOf(society, u.unitId()).forEach(m -> {
                    if (m.getUser() != null) {
                        users.add(m.getUser().getUserId());
                    }
                });
            }
        }
        if (!users.isEmpty()) {
            alerts.alertUsers(users, society.name() + ": daily help", message);
        }
    }

    private List<HelperResponse> toResidentResponses(CurrentSociety society, NamedParameterJdbcTemplate db, List<HelperRow> helpers,
                                                     Set<String> myUnits) {
        Collection<Long> ids = helpers.stream().map(HelperRow::id).toList();
        Map<Long, List<HelperUnitRow>> units = store.helperUnits(db, ids);
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        LocalDateTime monthStart = GateRules.dayInUtc(today.withDayOfMonth(1))[0];
        List<VisitRow> visits = store.visitsBetween(db, ids, monthStart, LocalDateTime.now().plusMinutes(1));
        Map<Long, RatingRow> ratings = store.ratings(db, ids, society.userId());
        List<GatePassRow> passes = store.openGatePasses(db, ids, today);
        List<HelperResponse> out = new ArrayList<>();
        for (HelperRow h : helpers) {
            List<HelperFlat> flats = units.getOrDefault(h.id(), List.of()).stream()
                    .filter(u -> myUnits.contains(u.unitId()))
                    .map(u -> new HelperFlat(u.unitId(), u.unitLabel(), u.alertsOn(), u.dayRate()))
                    .toList();
            List<VisitRow> mine = visits.stream().filter(v -> v.helperId() == h.id()).toList();
            Optional<VisitRow> inside = store.openVisit(db, h.id());
            LocalDateTime lastOut = mine.stream().map(VisitRow::outAt).filter(t -> t != null)
                    .max(LocalDateTime::compareTo).orElse(null);
            Set<LocalDate> days = new TreeSet<>();
            mine.forEach(v -> days.add(GateRules.indianDate(v.inAt())));
            RatingRow rating = ratings.get(h.id());
            out.add(new HelperResponse(h.publicId(), h.name(), h.phone(), h.kind(), h.gateCode(), flats,
                    inside.isPresent(), inside.map(VisitRow::inAt).orElse(null), lastOut, days.size(),
                    rating == null ? null : Math.round(rating.average() * 10) / 10.0,
                    rating == null ? 0 : rating.count(), rating == null ? null : rating.mine(),
                    passes.stream().filter(p -> p.helperId() == h.id() && myUnits.contains(p.unitId()))
                            .map(DailyHelpService::passResponse).toList()));
        }
        return out;
    }

    private List<GateHelperResponse> toGateResponses(NamedParameterJdbcTemplate db, List<HelperRow> helpers) {
        List<Long> ids = helpers.stream().map(HelperRow::id).toList();
        Map<Long, List<HelperUnitRow>> units = store.helperUnits(db, ids);
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        List<GatePassRow> passes = store.openGatePasses(db, ids, today).stream()
                .filter(p -> p.validOn().equals(today)).toList();
        return helpers.stream().map(h -> {
            Optional<VisitRow> inside = store.openVisit(db, h.id());
            String blocked = gateStore.matchingBlock(db, h.phone(), null).map(GateStore.BlockRow::reason).orElse(null);
            return new GateHelperResponse(h.publicId(), h.name(), h.kind(),
                    units.getOrDefault(h.id(), List.of()).stream().map(HelperUnitRow::unitLabel).toList(),
                    inside.isPresent(), inside.map(VisitRow::inAt).orElse(null), blocked,
                    passes.stream().filter(p -> p.helperId() == h.id()).map(DailyHelpService::passResponse).toList());
        }).toList();
    }

    private String freeCode(NamedParameterJdbcTemplate db) {
        for (int i = 0; i < 20; i++) {
            String code = GateRules.newCode();
            if (!store.gateCodeInUse(db, code)) {
                return code;
            }
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not make a gate code, try again");
    }

    static YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.from(GateRules.indianDate(LocalDateTime.now()));
        }
        try {
            return YearMonth.parse(month.strip());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Month must look like 2026-12");
        }
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Daily help not found");
    }
}

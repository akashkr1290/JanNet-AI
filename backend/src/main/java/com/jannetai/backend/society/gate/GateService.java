package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.gate.GateStore.ExpectedRow;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.UnitRef;
import com.jannetai.backend.society.gate.dto.FlatContact;
import com.jannetai.backend.society.gate.dto.GateDeskResponse;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The society gate, inside the current society.
 *
 * <ul>
 *   <li>The guard logs a visitor (guest, delivery, cab, service) for a flat,
 *       with an optional photo; the flat's residents get an alert (in-app and
 *       push) and approve or deny in the app, or ask for a delivery to be
 *       left at the gate.</li>
 *   <li>Nobody answers in 2 minutes: the guard sees the flat's mobile numbers,
 *       phones them, and lets the visitor in or turns them away, noting who
 *       was called.</li>
 *   <li>The guard marks exits and collected parcels. The register of any day
 *       is kept for the retention period (90 days by default).</li>
 * </ul>
 *
 * Residents see only rows for their own flats; anyone else gets 404, as for a
 * row that does not exist.
 */
@Service
public class GateService {

    static final int MAX_FLATS = 5;
    private static final Set<String> SEVERAL_FLATS = Set.of("DELIVERY", "SERVICE");
    static final int DESK_LIMIT = 200;
    static final int REGISTER_LIMIT = 2000;

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateMedia media;
    private final GateAccess access;
    private final SocietyAlerts alerts;

    public GateService(SocietyJdbc societyJdbc, GateStore store, GateMedia media, GateAccess access,
                       SocietyAlerts alerts) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.media = media;
        this.access = access;
        this.alerts = alerts;
    }

    // ---- guard desk ----

    /** Waiting, inside, parcels and today's latest rows. */
    public GateDeskResponse desk() {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        View v = view(society);
        LocalDateTime[] today = GateRules.dayInUtc(GateRules.indianDate(v.now()));
        List<EntryRow> open = store.entriesWithStatus(db, GateStatus.OPEN, DESK_LIMIT);
        List<EntryRow> latest = store.entriesBetween(db, today[0], today[1], REGISTER_LIMIT);
        return new GateDeskResponse(
                open.stream().filter(e -> e.status() == GateStatus.WAITING)
                        .map(e -> toResponse(v, e, access.askedAtGate(society, e.unitPublicId()).isEmpty()))
                        .toList(),
                open.stream().filter(e -> e.status() == GateStatus.INSIDE).map(e -> toResponse(v, e)).toList(),
                open.stream().filter(e -> e.status() == GateStatus.PARCEL_AT_GATE).map(e -> toResponse(v, e)).toList(),
                latest.reversed().stream().limit(50).map(e -> toResponse(v, e)).toList());
    }

    /** The guard logs a visitor at the gate and asks the flat. */
    public GateEntryResponse logVisitor(String kind, String visitorName, String visitorPhone, Integer guestCount,
                                        String vehiclePlate, String vehicleType, String company, String unitPublicId,
                                        MultipartFile photo) {
        return logVisitors(kind, visitorName, visitorPhone, guestCount, vehiclePlate, vehicleType, company,
                Collections.singletonList(unitPublicId), photo).get(0);
    }

    /** Same for one person with parcels or work for up to 5 flats: every flat is asked and answers for itself. */
    public List<GateEntryResponse> logVisitors(String kind, String visitorName, String visitorPhone, Integer guestCount,
                                               String vehiclePlate, String vehicleType, String company,
                                               List<String> unitPublicIds, MultipartFile photo) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String cleanKind = GateRules.cleanKind(kind);
        String name = GateRules.cleanName(visitorName, "Visitor name");
        String phone = GateRules.cleanPhone(visitorPhone);
        int count = GateRules.cleanCount(guestCount);
        String plate = GateRules.cleanPlate(vehiclePlate);
        String type = plate == null ? null : GateRules.cleanVehicleType(vehicleType == null ? "CAR" : vehicleType, true);
        String cleanCompany = GateRules.optional(company, 60, "Company");
        List<UnitRef> units = wanted(unitPublicIds).stream()
                .map(id -> store.unit(db, id).filter(UnitRef::active)
                        .orElseThrow(() -> new IllegalArgumentException("Choose the flat the visitor is going to")))
                .toList();
        if (units.size() > 1 && !SEVERAL_FLATS.contains(cleanKind)) {
            throw new IllegalArgumentException("Only a delivery or a service visit can be for several flats");
        }
        MultipartFile cleanPhoto = media.validate(photo);
        checkNotBlocked(db, phone, plate);

        LocalDateTime now = LocalDateTime.now();
        String guard = access.personName(society.userId());
        List<String> ids = units.stream().map(u -> UUID.randomUUID().toString()).toList();
        String photoKey = cleanPhoto == null ? null
                : media.store(cleanPhoto, society.publicId(), ids.get(0)).storageKey();
        for (int i = 0; i < units.size(); i++) {
            store.insertEntry(db, new NewEntry(ids.get(i), cleanKind, name, phone, count, plate, type, cleanCompany,
                    units.get(i).publicId(), units.get(i).label(), GateStatus.WAITING, null, null, photoKey,
                    society.userId(), guard, null, now));
        }
        if (units.size() > 1) {
            store.linkVisit(db, ids, UUID.randomUUID().toString());
        }
        List<GateEntryResponse> result = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            result.add(ask(society, db, ids.get(i), cleanKind, name, cleanCompany, units.get(i), now));
        }
        return result;
    }

    /** 1 to 5 different flats. */
    private static List<String> wanted(List<String> unitPublicIds) {
        List<String> ids = unitPublicIds == null ? List.of()
                : unitPublicIds.stream().filter(id -> id != null && !id.isBlank()).distinct().toList();
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Choose the flat the visitor is going to");
        }
        if (ids.size() > MAX_FLATS) {
            throw new IllegalArgumentException("At most " + MAX_FLATS + " flats at once");
        }
        return ids;
    }

    /** Uses the answer the flat gave before, or tells its people that somebody waits. */
    private GateEntryResponse ask(CurrentSociety society, NamedParameterJdbcTemplate db, String publicId, String kind,
                                  String name, String company, UnitRef unit, LocalDateTime now) {
        if ("DELIVERY".equals(kind) && answeredBefore(society, db, publicId, name, company, unit, now)) {
            return toResponse(view(society), store.findEntry(db, publicId).orElseThrow());
        }
        List<SocietyMembership> residents = access.askedAtGate(society, unit.publicId());
        alerts.alertUsers(residents.stream().map(m -> m.getUser().getUserId()).distinct().toList(),
                society.name() + ": visitor at the gate",
                name + " (" + kindLabel(kind) + (company == null ? "" : ", " + company)
                        + ") is at the gate for " + unit.label() + ". Open MyNivjan to let them in or not.");
        EntryRow saved = store.findEntry(db, publicId).orElseThrow();
        return toResponse(view(society), saved, residents.isEmpty());
    }

    /**
     * The flat said before that this company comes today: let in or left at the
     * gate at once, without asking. Each answer is for one delivery.
     */
    private boolean answeredBefore(CurrentSociety society, NamedParameterJdbcTemplate db, String entryPublicId,
                                   String visitor, String company, UnitRef unit, LocalDateTime now) {
        LocalDate today = GateRules.indianDate(now);
        for (ExpectedRow e : store.openExpected(db, List.of(unit.publicId()), today)) {
            if (!e.expectedOn().isEqual(today) || !ExpectedDeliveryService.sameCompany(e.company(), company)
                    || !store.useExpected(db, e.id(), now)) {
                continue;
            }
            boolean letIn = "LET_IN".equals(e.decision());
            EntryRow entry = store.findEntry(db, entryPublicId).orElseThrow();
            store.updateEntry(db, entry.id(), EnumSet.of(GateStatus.WAITING),
                    (letIn ? "status = 'INSIDE', approved_via = 'RESIDENT', entered_at = :now, " : "status = 'PARCEL_AT_GATE', ")
                            + "decided_by_user_id = :by, decided_by_name = :name, decided_at = :now, updated_at = :now",
                    new MapSqlParameterSource("by", e.createdByUserId()).addValue("name", e.createdByName())
                            .addValue("now", now));
            alerts.alertUsers(access.residentsOf(society, unit.publicId()).stream()
                            .map(m -> m.getUser().getUserId()).distinct().toList(),
                    society.name() + ": delivery", visitor + " (" + company + ") " + (letIn ? "was let in for "
                            : "left a parcel at the gate for ") + unit.label() + ", as you said before.");
            return true;
        }
        return false;
    }

    /** HTTP 409 when the Society Admin blocked this mobile number or vehicle. */
    void checkNotBlocked(NamedParameterJdbcTemplate db, String phone, String plate) {
        String reason = blockedReason(db, phone, plate);
        if (reason != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Blocked by the Society Admin: " + reason + ". Do not let them in; call the Society Admin.");
        }
    }

    /** Why the Society Admin blocked this mobile number or vehicle, or null. */
    public String blockedReason(NamedParameterJdbcTemplate db, String phone, String plate) {
        return store.matchingBlock(db, phone, plate).map(GateStore.BlockRow::reason).orElse(null);
    }

    /** One row: for the guard desk, or a resident of that flat (404 otherwise). */
    public GateEntryResponse detail(String entryPublicId) {
        CurrentSociety society = SocietyContext.require();
        EntryRow e = visible(society, societyJdbc.current(), entryPublicId);
        return toResponse(view(society), e);
    }

    /** The flat answers: APPROVE, DENY or LEAVE_AT_GATE (deliveries). */
    public GateEntryResponse residentDecision(String entryPublicId, String decision) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        EntryRow e = store.findEntry(db, entryPublicId).orElseThrow(GateService::notFound);
        if (!isMine(access.myHomes(society), e)) {
            throw notFound();
        }
        access.requireMyFlat(society, e.unitPublicId(), HomeRight.ADMIT);
        GateRules.requireStatus(e.status(), EnumSet.of(GateStatus.WAITING), "answer");
        String name = access.personName(society.userId());
        LocalDateTime now = LocalDateTime.now();
        String wanted = decision == null ? "" : decision.strip().toUpperCase(Locale.ROOT);
        switch (wanted) {
            case "APPROVE" -> change(db, e, "status = 'INSIDE', approved_via = 'RESIDENT', entered_at = :now, "
                    + "decided_by_user_id = :by, decided_by_name = :name, decided_at = :now, updated_at = :now", society, name, now);
            case "DENY" -> change(db, e, "status = 'DENIED', decided_by_user_id = :by, decided_by_name = :name, "
                    + "decided_at = :now, updated_at = :now", society, name, now);
            case "LEAVE_AT_GATE" -> {
                if (!"DELIVERY".equals(e.kind())) {
                    throw new IllegalArgumentException("Only deliveries can be left at the gate");
                }
                change(db, e, "status = 'PARCEL_AT_GATE', decided_by_user_id = :by, decided_by_name = :name, "
                        + "decided_at = :now, updated_at = :now", society, name, now);
            }
            default -> throw new IllegalArgumentException("Decision must be APPROVE, DENY or LEAVE_AT_GATE");
        }
        return detail(entryPublicId);
    }

    /**
     * The guard decides after phoning the flat: LET_IN (note says who agreed),
     * TURN_AWAY or KEEP_PARCEL (deliveries).
     */
    public GateEntryResponse guardDecision(String entryPublicId, String decision, String note) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        EntryRow e = store.findEntry(db, entryPublicId).orElseThrow(GateService::notFound);
        GateRules.requireStatus(e.status(), EnumSet.of(GateStatus.WAITING), "decide on");
        String cleanNote = GateRules.optional(note, 200, "Note");
        String name = access.personName(society.userId());
        LocalDateTime now = LocalDateTime.now();
        MapSqlParameterSource params = new MapSqlParameterSource("note", cleanNote);
        String wanted = decision == null ? "" : decision.strip().toUpperCase(Locale.ROOT);
        switch (wanted) {
            case "LET_IN" -> {
                if (cleanNote == null || cleanNote.length() < 3) {
                    throw new IllegalArgumentException("Write who agreed on the phone, for example: Mr Sharma said yes");
                }
                change(db, e, "status = 'INSIDE', approved_via = 'CALL', entered_at = :now, guard_note = :note, "
                        + "decided_by_user_id = :by, decided_by_name = :name, decided_at = :now, updated_at = :now",
                        society, name, now, params);
            }
            case "TURN_AWAY" -> change(db, e, "status = 'DENIED', guard_note = :note, decided_by_user_id = :by, "
                    + "decided_by_name = :name, decided_at = :now, updated_at = :now", society, name, now, params);
            case "KEEP_PARCEL" -> {
                if (!"DELIVERY".equals(e.kind())) {
                    throw new IllegalArgumentException("Only deliveries can be kept at the gate");
                }
                change(db, e, "status = 'PARCEL_AT_GATE', guard_note = :note, decided_by_user_id = :by, "
                        + "decided_by_name = :name, decided_at = :now, updated_at = :now", society, name, now, params);
            }
            default -> throw new IllegalArgumentException("Decision must be LET_IN, TURN_AWAY or KEEP_PARCEL");
        }
        if (!"LET_IN".equals(wanted)) {
            return detail(entryPublicId);
        }
        alerts.alertUsers(access.residentsOf(society, e.unitPublicId()).stream()
                        .map(m -> m.getUser().getUserId()).distinct().toList(),
                society.name() + ": visitor let in",
                e.visitorName() + " was let in for " + e.unitLabel() + " after the guard's phone call.");
        return detail(entryPublicId);
    }

    /**
     * Mobile numbers of the flat's residents, for the guard to phone when
     * nobody answers in the app (only while the visitor is waiting).
     */
    public List<FlatContact> contacts(String entryPublicId) {
        CurrentSociety society = access.requireDesk();
        EntryRow e = store.findEntry(societyJdbc.current(), entryPublicId).orElseThrow(GateService::notFound);
        GateRules.requireStatus(e.status(), EnumSet.of(GateStatus.WAITING), "call the flat for");
        return access.askedAtGate(society, e.unitPublicId()).stream()
                .map(m -> new FlatContact(m.getUser().getFullName(), m.getRole().name(), m.getUser().getMobileNumber()))
                .toList();
    }

    /** The guard marks that a visitor or vehicle went out. */
    public GateEntryResponse markExit(String entryPublicId) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        EntryRow e = store.findEntry(db, entryPublicId).orElseThrow(GateService::notFound);
        GateRules.requireStatus(e.status(), EnumSet.of(GateStatus.INSIDE), "mark the exit of");
        LocalDateTime now = LocalDateTime.now();
        if (!store.updateEntry(db, e.id(), EnumSet.of(GateStatus.INSIDE), "status = 'LEFT', exited_at = :now, updated_at = :now",
                new MapSqlParameterSource("now", now))) {
            throw changedMeanwhile();
        }
        store.exitVisit(db, e.id(), now);
        return toResponse(view(society), store.findEntry(db, entryPublicId).orElseThrow());
    }

    /** The resident collected the parcel kept at the gate. */
    public GateEntryResponse markCollected(String entryPublicId) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        EntryRow e = store.findEntry(db, entryPublicId).orElseThrow(GateService::notFound);
        GateRules.requireStatus(e.status(), EnumSet.of(GateStatus.PARCEL_AT_GATE), "mark as collected");
        if (!store.updateEntry(db, e.id(), EnumSet.of(GateStatus.PARCEL_AT_GATE),
                "status = 'PARCEL_COLLECTED', collected_at = :now, updated_at = :now",
                new MapSqlParameterSource("now", LocalDateTime.now()))) {
            throw changedMeanwhile();
        }
        return toResponse(view(society), store.findEntry(db, entryPublicId).orElseThrow());
    }

    /** The register of one Indian calendar day (default today), oldest first; guard desk only. */
    public List<GateEntryResponse> register(LocalDate day) {
        View v = view(access.requireDesk());
        LocalDateTime[] range = GateRules.dayInUtc(day == null ? GateRules.indianDate(v.now()) : day);
        return store.entriesBetween(societyJdbc.current(), range[0], range[1], REGISTER_LIMIT).stream()
                .map(e -> toResponse(v, e)).toList();
    }

    // ---- residents ----

    /** Visitors waiting at the gate for any of my flats (the app checks this every few seconds). */
    public List<GateEntryResponse> waitingForMe() {
        View v = view(SocietyContext.require());
        return store.entriesForUnits(societyJdbc.current(), v.homes().keySet(), EnumSet.of(GateStatus.WAITING),
                        v.now().minusDays(1), 50)
                .stream().filter(e -> isMine(v.homes(), e)).map(e -> toResponse(v, e)).toList();
    }

    /** Everyone who came to my flats in the last {@code days} days (1 to 30, default 7). */
    public List<GateEntryResponse> myVisitors(Integer days) {
        CurrentSociety society = SocietyContext.require();
        int span = days == null ? 7 : days;
        if (span < 1 || span > 30) {
            throw new IllegalArgumentException("days must be 1 to 30");
        }
        View v = view(society);
        return store.entriesForUnits(societyJdbc.current(), v.homes().keySet(), null, v.now().minusDays(span), 500)
                .stream().filter(e -> isMine(v.homes(), e)).map(e -> toResponse(v, e)).toList();
    }

    // ---- helpers ----

    private void change(NamedParameterJdbcTemplate db, EntryRow e, String setClause, CurrentSociety society,
                        String name, LocalDateTime now) {
        change(db, e, setClause, society, name, now, new MapSqlParameterSource());
    }

    private void change(NamedParameterJdbcTemplate db, EntryRow e, String setClause, CurrentSociety society,
                        String name, LocalDateTime now, MapSqlParameterSource params) {
        params.addValue("now", now).addValue("by", society.userId()).addValue("name", name);
        if (!store.updateEntry(db, e.id(), EnumSet.of(GateStatus.WAITING), setClause, params)) {
            throw changedMeanwhile();
        }
    }

    EntryRow visible(CurrentSociety society, NamedParameterJdbcTemplate db, String entryPublicId) {
        EntryRow e = store.findEntry(db, entryPublicId).orElseThrow(GateService::notFound);
        if (!GateRules.isDesk(society.roles()) && !isMine(access.myHomes(society), e)) {
            throw notFound();
        }
        return e;
    }

    /** Came to a flat where I am at home, after I moved in. */
    private static boolean isMine(Map<String, LocalDateTime> homes, EntryRow e) {
        LocalDateTime since = e.unitPublicId() == null ? null : homes.get(e.unitPublicId());
        return since != null && !e.createdAt().isBefore(since);
    }

    /** What the viewer is allowed to see, worked out once per request. */
    public record View(CurrentSociety society, boolean desk, Map<String, LocalDateTime> homes, Set<String> mayAdmit,
                LocalDateTime now) {
    }

    public View view(CurrentSociety society) {
        return new View(society, GateRules.isDesk(society.roles()), access.myHomes(society),
                access.myUnitIds(society, HomeRight.ADMIT), LocalDateTime.now());
    }

    public GateEntryResponse toResponse(View v, EntryRow e) {
        return toResponse(v, e, false);
    }

    GateEntryResponse toResponse(View v, EntryRow e, boolean noResidentInApp) {
        boolean desk = v.desk();
        boolean ofMyFlat = isMine(v.homes(), e);
        long waiting = e.status() == GateStatus.WAITING
                ? Math.max(0, Duration.between(e.createdAt(), v.now()).getSeconds()) : 0;
        return new GateEntryResponse(e.publicId(), GateRules.number(e.id()), e.kind(), e.visitorName(),
                desk ? e.visitorPhone() : null, e.guestCount(), e.vehiclePlate(), e.vehicleType(), e.company(),
                e.unitPublicId(), e.unitLabel(), e.status().name(), e.approvedVia(), e.decidedByName(), e.guardName(),
                desk || ofMyFlat ? e.guardNote() : null, media.url(e.photoKey()), e.createdAt(), e.enteredAt(),
                e.exitedAt(), e.collectedAt(), waiting, noResidentInApp,
                GateRules.actionsFor(e.status(), e.kind(),
                        ofMyFlat && v.mayAdmit().contains(e.unitPublicId()), desk, waiting));
    }

    static String kindLabel(String kind) {
        return switch (kind) {
            case "GUEST" -> "guest";
            case "DELIVERY" -> "delivery";
            case "CAB" -> "cab";
            case "SERVICE" -> "service";
            default -> "resident vehicle";
        };
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Gate entry not found");
    }

    static ResponseStatusException changedMeanwhile() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Someone else just answered for this visitor. Refresh and check.");
    }
}

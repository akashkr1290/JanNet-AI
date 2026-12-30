package com.jannetai.backend.society.guard;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateMedia;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.GateService;
import com.jannetai.backend.society.gate.GateStatus;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.gate.VehicleService;
import com.jannetai.backend.society.guard.GuardStore.HandoverRow;
import com.jannetai.backend.society.guard.GuardStore.ReportRow;
import com.jannetai.backend.society.guard.dto.GuardDtos.HandoverResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.KnownVisitor;
import com.jannetai.backend.society.guard.dto.GuardDtos.ReportResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.SearchResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.ShiftResponse;
import com.jannetai.backend.society.workforce.DutyService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What makes the guard's work quicker: who is this mobile number, search, the
 * handover to the next guard and reports to the Society Admin. Guards and the
 * Society Admin only.
 */
@Service
public class GuardDeskService {

    /** Same as the retention of the gate register. */
    static final int KNOWN_DAYS = 90;
    static final int SEARCH_DAYS = 30;
    /** A note nobody read is not shown to a guard who starts days later. */
    static final int HANDOVER_HOURS = 24;

    private final SocietyJdbc societyJdbc;
    private final GuardStore store;
    private final GateStore gateStore;
    private final GateService gateService;
    private final GateAccess access;
    private final GateMedia media;
    private final DutyService dutyService;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;

    public GuardDeskService(SocietyJdbc societyJdbc, GuardStore store, GateStore gateStore, GateService gateService,
                            GateAccess access, GateMedia media, DutyService dutyService, SocietyAlerts alerts,
                            SocietyAudit audit, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.gateStore = gateStore;
        this.gateService = gateService;
        this.access = access;
        this.media = media;
        this.dutyService = dutyService;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    /** Name and company of the last visit with this mobile number. */
    public KnownVisitor known(String phone) {
        access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String clean = GateRules.cleanPhone(phone);
        if (clean == null) {
            throw new IllegalArgumentException("Enter a 10-digit mobile number");
        }
        String blocked = gateService.blockedReason(db, clean, null);
        List<EntryRow> before = gateStore.entriesWithPhone(db, clean, LocalDateTime.now().minusDays(KNOWN_DAYS), 50);
        if (before.isEmpty()) {
            return new KnownVisitor(false, null, null, null, null, null, null, 0, blocked);
        }
        EntryRow last = before.get(0);
        return new KnownVisitor(true, last.visitorName(), last.company(), last.kind(), last.unitPublicId(),
                last.unitLabel(), last.createdAt(), before.size(), blocked);
    }

    /** Flat, name, company, mobile or vehicle number: the last 30 days, people inside first. */
    public SearchResponse search(String text) {
        CurrentSociety society = access.requireDesk();
        String words = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (words.length() < 2 || words.length() > 60) {
            throw new IllegalArgumentException("Type at least 2 letters or digits");
        }
        String number = words.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (number.length() < 3) {
            number = null;
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        GateService.View view = gateService.view(society);
        return new SearchResponse(
                gateStore.searchEntries(db, words, number, LocalDateTime.now().minusDays(SEARCH_DAYS), 40).stream()
                        .map(e -> gateService.toResponse(view, e)).toList(),
                gateStore.searchVehicles(db, words, number, 20).stream().map(VehicleService::toResponse).toList());
    }

    // ----- shift -----

    public ShiftResponse shift() {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime[] today = GateRules.dayInUtc(GateRules.indianDate(now));
        HandoverResponse note = store.handovers(db, 1).stream()
                .filter(h -> h.seenAt() == null && h.createdByUserId() != society.userId()
                        && h.createdAt().isAfter(now.minusHours(HANDOVER_HOURS)))
                .map(GuardDeskService::response).findFirst().orElse(null);
        return new ShiftResponse(gateStore.countBetween(db, true, today[0], today[1]),
                gateStore.countBetween(db, false, today[0], today[1]), count(db, GateStatus.INSIDE), note);
    }

    /** What is still open goes to the next guard; a guard's own duty ends. */
    public HandoverResponse handOver(String note) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String clean = GateRules.optional(note, 300, "Note");
        rateLimiter.check(SocietyRateLimiter.Action.GUARD_HANDOVER);
        String name = access.personName(society.userId());
        HandoverRow row = new HandoverRow(UUID.randomUUID().toString(), clean, count(db, GateStatus.WAITING),
                count(db, GateStatus.INSIDE), count(db, GateStatus.PARCEL_AT_GATE), society.userId(), name,
                LocalDateTime.now(), null, null);
        store.insertHandover(db, row);
        if (society.hasRole(SocietyRole.GUARD)) {
            dutyService.end();
        }
        alerts.alertRoles(society.societyId(), Set.of(SocietyRole.GUARD), society.userId(),
                society.name() + ": handover", name + " handed over the gate: " + row.waiting() + " waiting, "
                        + row.inside() + " inside, " + row.parcels() + " parcels." + (clean == null ? "" : " " + clean));
        return response(row);
    }

    public List<HandoverResponse> handovers() {
        access.requireDesk();
        return store.handovers(societyJdbc.current(), 30).stream().map(GuardDeskService::response).toList();
    }

    public ShiftResponse seen(String handoverId) {
        CurrentSociety society = access.requireDesk();
        store.seeHandover(societyJdbc.current(), handoverId, access.personName(society.userId()), LocalDateTime.now());
        return shift();
    }

    // ----- reports -----

    public ReportResponse report(String place, String words, MultipartFile photo) {
        CurrentSociety society = access.requireDesk();
        String cleanPlace = GateRules.optional(place, 80, "Place");
        String clean = GateRules.optional(words, 500, "Text");
        if (clean == null || clean.length() < 3) {
            throw new IllegalArgumentException("Write what happened");
        }
        MultipartFile cleanPhoto = media.validate(photo);
        rateLimiter.check(SocietyRateLimiter.Action.GUARD_REPORT);
        String id = UUID.randomUUID().toString();
        String key = cleanPhoto == null ? null : media.store(cleanPhoto, society.publicId(), id).storageKey();
        String name = access.personName(society.userId());
        NamedParameterJdbcTemplate db = societyJdbc.current();
        store.insertReport(db, new ReportRow(0, id, cleanPlace, clean, key, "OPEN", society.userId(), name,
                LocalDateTime.now(), null, null, null));
        alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                society.name() + ": report from the gate",
                name + (cleanPlace == null ? "" : ", " + cleanPlace) + ": " + GateRules.truncate(clean, 200));
        return response(society, store.report(db, id).orElseThrow());
    }

    public List<ReportResponse> reports() {
        CurrentSociety society = access.requireDesk();
        return store.reports(societyJdbc.current()).stream().map(r -> response(society, r)).toList();
    }

    public ReportResponse closeReport(String reportId, String note) {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String clean = GateRules.optional(note, 200, "Note");
        ReportRow r = store.report(db, reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        if (!store.closeReport(db, r.id(), clean, access.personName(society.userId()), LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is already done");
        }
        audit.record("GUARD_REPORT_DONE", "GUARD_REPORT", reportId, GateRules.truncate(r.words(), 100));
        if (r.createdByUserId() != society.userId()) {
            alerts.alertUser(r.createdByUserId(), society.name() + ": your report",
                    "Done: " + GateRules.truncate(r.words(), 100) + (clean == null ? "" : ". " + clean));
        }
        return response(society, store.report(db, reportId).orElseThrow());
    }

    // ----- helpers -----

    private int count(NamedParameterJdbcTemplate db, GateStatus status) {
        return gateStore.entriesWithStatus(db, Set.of(status), 1000).size();
    }

    private static HandoverResponse response(HandoverRow h) {
        return new HandoverResponse(h.publicId(), h.note(), h.waiting(), h.inside(), h.parcels(), h.createdByName(),
                h.createdAt(), h.seenByName(), h.seenAt());
    }

    private ReportResponse response(CurrentSociety society, ReportRow r) {
        return new ReportResponse(r.publicId(), r.place(), r.words(), media.url(r.photoKey()), r.status(),
                r.createdByName(), r.createdAt(), r.closedByName(), r.closedNote(), r.closedAt(),
                "OPEN".equals(r.status()) && society.hasRole(SocietyRole.SOCIETY_ADMIN));
    }
}

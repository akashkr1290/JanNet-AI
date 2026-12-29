package com.jannetai.backend.society.living;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.living.LivingStore.MoveRow;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Moving in or out: an owner, co-owner or tenant says which day and with which
 * vehicle, the Society Admin approves, and the guards see it on the day.
 */
@Service
public class MoveService {

    static final int MAX_DAYS_AHEAD = 60;
    private static final Set<String> PARTS = Set.of("MORNING", "AFTERNOON", "EVENING");

    private final SocietyJdbc societyJdbc;
    private final LivingStore store;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;

    public MoveService(SocietyJdbc societyJdbc, LivingStore store, GateAccess access, SocietyAlerts alerts,
                       SocietyAudit audit, SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
    }

    public MoveResponse ask(MoveRequest request) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyFlat(society, request.unitId());
        if (flat.getRole() == SocietyRole.FAMILY) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The owner or the tenant asks for this");
        }
        String direction = oneOf(request.direction(), Set.of("IN", "OUT"), "Choose moving in or moving out");
        String part = oneOf(request.dayPart(), PARTS, "Choose morning, afternoon or evening");
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        LocalDate day = request.moveOn();
        if (day == null || day.isBefore(today) || day.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new IllegalArgumentException("Pick a day within the next " + MAX_DAYS_AHEAD + " days");
        }
        String plate = GateRules.cleanPlate(request.vehiclePlate());
        String note = GateRules.optional(request.note(), 200, "Note");
        rateLimiter.check(SocietyRateLimiter.Action.MOVE_REQUEST);
        MoveRow row = new MoveRow(0, UUID.randomUUID().toString(), flat.getUnitPublicId(), flat.getUnitLabel(), direction,
                day, part, plate, note, "WAITING", null, null, society.userId(), access.personName(society.userId()),
                LocalDateTime.now());
        store.insertMove(societyJdbc.current(), row);
        alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                society.name() + ": moving " + direction.toLowerCase(Locale.ROOT),
                row.createdByName() + " wants to move " + direction.toLowerCase(Locale.ROOT) + ", " + flat.getUnitLabel()
                        + ", on " + day + ". Open MyNivjan to decide.");
        return response(society, store.move(societyJdbc.current(), row.publicId()).orElseThrow());
    }

    /** The Society Admin: all of them; others: their own. */
    public List<MoveResponse> list() {
        CurrentSociety society = SocietyContext.require();
        var db = societyJdbc.current();
        List<MoveRow> rows = society.hasRole(SocietyRole.SOCIETY_ADMIN)
                ? store.movesFrom(db, GateRules.indianDate(LocalDateTime.now())) : store.movesBy(db, society.userId());
        return rows.stream().map(m -> response(society, m)).toList();
    }

    /** Guard desk: approved for today. */
    public List<MoveResponse> today() {
        CurrentSociety society = access.requireDesk();
        return store.approvedMovesOn(societyJdbc.current(), GateRules.indianDate(LocalDateTime.now())).stream()
                .map(m -> response(society, m)).toList();
    }

    public MoveResponse cancel(String moveId) {
        CurrentSociety society = SocietyContext.require();
        var db = societyJdbc.current();
        MoveRow m = store.move(db, moveId).filter(x -> x.createdByUserId() == society.userId())
                .orElseThrow(MoveService::notFound);
        if (!store.decideMove(db, m.id(), Set.of("WAITING", "APPROVED"), "CANCELLED", null, m.createdByName(),
                LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is already closed");
        }
        return response(society, store.move(db, moveId).orElseThrow());
    }

    public MoveResponse decide(String moveId, Boolean approve, String note) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (approve == null) {
            throw new IllegalArgumentException("Approve or refuse");
        }
        String clean = GateRules.optional(note, 200, "Note");
        if (!approve && clean == null) {
            throw new IllegalArgumentException("Write the reason");
        }
        var db = societyJdbc.current();
        MoveRow m = store.move(db, moveId).orElseThrow(MoveService::notFound);
        if (!store.decideMove(db, m.id(), Set.of("WAITING"), approve ? "APPROVED" : "REFUSED", clean,
                access.personName(society.userId()), LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is already decided");
        }
        audit.record(approve ? "MOVE_APPROVED" : "MOVE_REFUSED", "MOVE", moveId, m.unitLabel() + ", " + m.moveOn());
        alerts.alertUser(m.createdByUserId(), society.name() + ": moving",
                "Moving " + m.direction().toLowerCase(Locale.ROOT) + ", " + m.unitLabel() + ", on " + m.moveOn()
                        + (approve ? " is approved." : " was refused") + (clean == null ? "" : (approve ? " " : ": ") + clean));
        return response(society, store.move(db, moveId).orElseThrow());
    }

    private static MoveResponse response(CurrentSociety society, MoveRow m) {
        boolean open = "WAITING".equals(m.status()) || "APPROVED".equals(m.status());
        boolean over = m.moveOn().isBefore(GateRules.indianDate(LocalDateTime.now()));
        return new MoveResponse(m.publicId(), m.unitLabel(), m.direction(), m.moveOn(), m.dayPart(),
                m.vehiclePlate() == null ? null : GateRules.displayPlate(m.vehiclePlate()), m.note(), m.status(),
                m.decisionNote(), m.decidedByName(), m.createdByName(), m.createdAt(),
                open && !over && m.createdByUserId() == society.userId(),
                "WAITING".equals(m.status()) && society.hasRole(SocietyRole.SOCIETY_ADMIN));
    }

    static String oneOf(String value, Set<String> allowed, String message) {
        String clean = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (!allowed.contains(clean)) {
            throw new IllegalArgumentException(message);
        }
        return clean;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
    }
}

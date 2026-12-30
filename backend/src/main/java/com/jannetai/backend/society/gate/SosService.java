package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.SosRow;
import com.jannetai.backend.society.gate.dto.SosResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The panic button. Any approved member (resident or staff) raises an SOS;
 * every guard and Society Admin gets an alert at once (in-app and push). A
 * guard acknowledges it ("on the way") and resolves it with a note; the person
 * who raised it is told each time. A person has at most one open alert: pressing
 * again returns the same one.
 */
@Service
public class SosService {

    static final Set<String> ACTIVE = Set.of("OPEN", "ACKNOWLEDGED");
    private static final List<SocietyRole> ROLE_ORDER = List.of(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY,
            SocietyRole.GUARD, SocietyRole.WORKER, SocietyRole.MAINTENANCE, SocietyRole.SOCIETY_ADMIN);

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyRateLimiter rateLimiter;

    public SosService(SocietyJdbc societyJdbc, GateStore store, GateAccess access, SocietyAlerts alerts,
                      SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.alerts = alerts;
        this.rateLimiter = rateLimiter;
    }

    public SosResponse raise(String message) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String words = GateRules.optional(message, 200, "Message");
        var open = store.sosBy(db, society.userId(), 5).stream().filter(a -> ACTIVE.contains(a.status())).findFirst();
        if (open.isPresent()) {
            return toResponse(society, open.get());
        }
        rateLimiter.check(SocietyRateLimiter.Action.SOS);
        String role = ROLE_ORDER.stream().filter(society::hasRole).findFirst().map(Enum::name).orElse("MEMBER");
        String unit = access.myFlats(society).stream().map(SocietyMembership::getUnitLabel).findFirst().orElse(null);
        String name = access.personName(society.userId());
        SosRow row = new SosRow(0, UUID.randomUUID().toString(), society.userId(), name, role, unit, words, "OPEN",
                null, null, null, null, null, LocalDateTime.now());
        store.insertSos(db, row);
        alerts.alertRoles(society.societyId(), GateRules.DESK, society.userId(), society.name() + ": SOS",
                "SOS from " + name + (unit == null ? " (" + roleLabel(role) + ")" : " at " + unit)
                        + (words == null ? "" : ": " + words) + ". Open MyNivjan and respond now.");
        List<Long> home = access.myFlats(society).stream()
                .flatMap(m -> access.allResidentsOf(society, m.getUnitPublicId()).stream().filter(o -> o.side() == m.side()))
                .filter(m -> m.getUser() != null).map(m -> m.getUser().getUserId())
                .filter(id -> id != null && !id.equals(society.userId())).distinct().toList();
        if (!home.isEmpty()) {
            alerts.alertUsers(home, society.name() + ": SOS", "SOS from " + name + (unit == null ? "" : " at " + unit)
                    + (words == null ? "" : ": " + words) + ". The guards are told too.");
        }
        return toResponse(society, store.findSos(db, row.publicId()).orElseThrow());
    }

    /** Guard desk: open alerts and the last 20 resolved; others: their own alerts. */
    public List<SosResponse> list() {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<SosRow> rows = new ArrayList<>();
        if (GateRules.isDesk(society.roles())) {
            rows.addAll(store.sosWithStatus(db, ACTIVE, 100));
            rows.addAll(store.sosWithStatus(db, Set.of("RESOLVED"), 20));
        } else {
            rows.addAll(store.sosBy(db, society.userId(), 20));
        }
        return rows.stream().map(a -> toResponse(society, a)).toList();
    }

    /** A guard is on the way. */
    public SosResponse acknowledge(String alertPublicId) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        SosRow a = store.findSos(db, alertPublicId).orElseThrow(SosService::notFound);
        String name = access.personName(society.userId());
        if (!store.updateSos(db, a.id(), Set.of("OPEN"), "status = 'ACKNOWLEDGED', acknowledged_by_name = :name, "
                + "acknowledged_at = :now", new MapSqlParameterSource("name", name).addValue("now", LocalDateTime.now()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Someone already responded to this alert");
        }
        alerts.alertUser(a.raisedByUserId(), society.name() + ": help is coming", name + " saw your SOS and is on the way.");
        return toResponse(society, store.findSos(db, alertPublicId).orElseThrow());
    }

    /** The alert is dealt with. */
    public SosResponse resolve(String alertPublicId, String note) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        SosRow a = store.findSos(db, alertPublicId).orElseThrow(SosService::notFound);
        String cleanNote = GateRules.optional(note, 200, "Note");
        String name = access.personName(society.userId());
        if (!store.updateSos(db, a.id(), ACTIVE, "status = 'RESOLVED', resolved_by_name = :name, resolved_at = :now, "
                        + "resolution_note = :note, acknowledged_by_name = COALESCE(acknowledged_by_name, :name), "
                        + "acknowledged_at = COALESCE(acknowledged_at, :now)",
                new MapSqlParameterSource("name", name).addValue("now", LocalDateTime.now()).addValue("note", cleanNote))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This alert is already resolved");
        }
        alerts.alertUser(a.raisedByUserId(), society.name() + ": SOS closed",
                "Your SOS was closed by " + name + (cleanNote == null ? "." : ": " + cleanNote));
        return toResponse(society, store.findSos(db, alertPublicId).orElseThrow());
    }

    SosResponse toResponse(CurrentSociety society, SosRow a) {
        boolean desk = GateRules.isDesk(society.roles());
        return new SosResponse(a.publicId(), a.raisedByName(), a.raisedByRole(), a.unitLabel(), a.message(), a.status(),
                a.acknowledgedByName(), a.acknowledgedAt(), a.resolvedByName(), a.resolvedAt(), a.resolutionNote(),
                a.createdAt(), a.raisedByUserId() == society.userId(), desk && "OPEN".equals(a.status()),
                desk && ACTIVE.contains(a.status()),
                desk && ACTIVE.contains(a.status()) ? access.personPhone(a.raisedByUserId()) : null);
    }

    static String roleLabel(String role) {
        return switch (role) {
            case "GUARD" -> "guard";
            case "WORKER" -> "worker";
            case "MAINTENANCE" -> "maintenance team";
            case "SOCIETY_ADMIN" -> "Society Admin";
            default -> "resident";
        };
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found");
    }
}

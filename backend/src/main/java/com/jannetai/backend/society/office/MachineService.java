package com.jannetai.backend.society.office;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachineRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachineResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachinesResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.ServiceDone;
import com.jannetai.backend.society.office.dto.OfficeDtos.ServiceRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.StopRequest;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lifts, pumps, tanks, fire extinguishers, but also the insurance and licences: what is due when, the company to call and
 * the contract. The Society Admin is reminded before the day and once more when it passed ({@link OfficeJob}).
 */
@Service
public class MachineService {

    static final Set<String> KINDS = Set.of("LIFT", "GENERATOR", "PUMP", "TANK", "FIRE", "CCTV", "GATE", "GAS", "SOLAR",
            "PEST", "INSURANCE", "LICENCE", "OTHER");
    static final int SOON_DAYS = 7;
    static final int CONTRACT_SOON_DAYS = 30;
    private static final int MAX = 300;

    private record Row(long id, String publicId, String name, String kind, String blockId, String blockName, LocalDate nextOn,
                       Integer everyMonths, String company, String phone, LocalDate contractEndsOn, Integer contractCost,
                       String note, LocalDateTime stoppedAt, String stoppedWhy) {
    }

    private final SocietyJdbc societyJdbc;
    private final LedgerService ledger;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public MachineService(SocietyJdbc societyJdbc, LedgerService ledger, SocietyMembershipRepository membershipRepository,
                          SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.ledger = ledger;
        this.membershipRepository = membershipRepository;
        this.alerts = alerts;
        this.audit = audit;
    }

    public MachinesResponse list() {
        CurrentSociety society = SocietyPermissions.requireTeam();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Map<Long, List<ServiceDone>> services = new HashMap<>();
        db.query("SELECT machine_id, done_on, note, cost FROM (SELECT s.*, ROW_NUMBER() OVER (PARTITION BY machine_id "
                + "ORDER BY done_on DESC, service_id DESC) AS n FROM machine_services s) x WHERE n <= 5 ORDER BY n", rs -> {
            services.computeIfAbsent(rs.getLong("machine_id"), k -> new ArrayList<>())
                    .add(new ServiceDone(rs.getObject("done_on", LocalDate.class), rs.getString("note"),
                            rs.getObject("cost", Integer.class)));
        });
        LocalDate today = today();
        return new MachinesResponse(society.hasRole(SocietyRole.SOCIETY_ADMIN), rows(db, null).stream()
                .map(m -> new MachineResponse(m.publicId(), m.name(), m.kind(), m.blockId(), m.blockName(), m.nextOn(),
                        m.everyMonths(), m.company(), m.phone(), m.contractEndsOn(), m.contractCost(), m.note(),
                        state(m, today), m.stoppedAt(), m.stoppedWhy(), services.getOrDefault(m.id(), List.of()))).toList());
    }

    public MachinesResponse add(MachineRequest request) {
        SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        if (rows(db, null).size() >= MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "At most " + MAX + " machines and papers");
        }
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO machines (public_id, name, kind, block_public_id, next_on, every_months, company, phone, "
                + "contract_ends_on, contract_cost, note) VALUES (:id, :name, :kind, :block, :next, :every, :company, "
                + ":phone, :ends, :cost, :note)", values(db, request).addValue("id", id));
        audit.record("MACHINE_ADDED", "MACHINE", id, request.name().strip());
        return list();
    }

    public MachinesResponse change(String machineId, MachineRequest request) {
        SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Row m = find(db, machineId);
        db.update("UPDATE machines SET name = :name, kind = :kind, block_public_id = :block, next_on = :next, "
                        + "every_months = :every, company = :company, phone = :phone, contract_ends_on = :ends, "
                        + "contract_cost = :cost, note = :note WHERE machine_id = :id",
                values(db, request).addValue("id", m.id()));
        audit.record("MACHINE_CHANGED", "MACHINE", machineId, request.name().strip());
        return list();
    }

    public MachinesResponse remove(String machineId) {
        SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Row m = find(db, machineId);
        db.update("UPDATE machines SET is_active = 0 WHERE machine_id = :id", Map.of("id", m.id()));
        audit.record("MACHINE_REMOVED", "MACHINE", machineId, m.name());
        return list();
    }

    /** The service was done; the next day is set, and the cost goes into the expenses when wanted. */
    public MachinesResponse service(String machineId, ServiceRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Row m = find(db, machineId);
        LocalDate today = today();
        LocalDate done = request.doneOn() == null ? today : request.doneOn();
        if (done.isAfter(today) || done.isBefore(today.minusYears(1))) {
            throw new IllegalArgumentException("Choose a day in the last year");
        }
        String note = GateRules.optional(request.note(), 200, "Note");
        Integer cost = amount(request.cost());
        if (request.addExpense() && cost == null) {
            throw new IllegalArgumentException("Enter the amount in whole rupees");
        }
        LocalDate next = request.nextOn() != null ? request.nextOn()
                : m.everyMonths() == null ? null : done.plusMonths(m.everyMonths());
        if (next != null && !next.isAfter(done)) {
            throw new IllegalArgumentException("The next service is after this one");
        }
        if (request.addExpense()) {
            // First, because it can be refused.
            ledger.addExpense(GateRules.truncate("Service: " + m.name(), 80), cost, done, category(m.kind()), null);
        }
        societyJdbc.inTransaction(tx -> {
            tx.update("INSERT INTO machine_services (machine_id, done_on, note, cost, added_by_user_id) "
                            + "VALUES (:id, :done, :note, :cost, :user)",
                    new MapSqlParameterSource("id", m.id()).addValue("done", done).addValue("note", note)
                            .addValue("cost", cost).addValue("user", society.userId()));
            return tx.update("UPDATE machines SET next_on = :next, next_reminded_on = NULL WHERE machine_id = :id",
                    new MapSqlParameterSource("id", m.id()).addValue("next", next));
        });
        audit.record("MACHINE_SERVICED", "MACHINE", machineId, m.name());
        return list();
    }

    /** "Lift is stopped": its block (or everybody) and the maintenance team hear it at once, and again when it runs. */
    public MachinesResponse stop(String machineId, StopRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Row m = find(db, machineId);
        String reason = GateRules.optional(request.reason(), 200, "Reason");
        int changed = db.update("UPDATE machines SET stopped_at = :at, stopped_why = :why WHERE machine_id = :id AND stopped_at IS "
                        + (request.stopped() ? "NULL" : "NOT NULL"),
                new MapSqlParameterSource("id", m.id()).addValue("at", request.stopped() ? LocalDateTime.now() : null)
                        .addValue("why", request.stopped() ? reason : null));
        if (changed == 1) {
            String place = m.blockName() == null ? m.name() : m.name() + " (" + m.blockName() + ")";
            alerts.alertUsers(affected(db, society, m), society.name() + ": " + m.name(), request.stopped()
                    ? place + " is not working." + (reason == null ? "" : " " + reason) : place + " works again.");
            audit.record(request.stopped() ? "MACHINE_STOPPED" : "MACHINE_RUNS", "MACHINE", machineId,
                    m.name() + (reason == null ? "" : ": " + reason));
        }
        return list();
    }

    private Set<Long> affected(NamedParameterJdbcTemplate db, CurrentSociety society, Row m) {
        Set<String> units = m.blockId() == null ? null : new HashSet<>(db.queryForList("SELECT u.public_id FROM units u "
                + "JOIN blocks b ON b.block_id = u.block_id WHERE b.public_id = :b", Map.of("b", m.blockId()), String.class));
        Set<Long> people = new HashSet<>();
        membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .filter(x -> x.getRole() == SocietyRole.MAINTENANCE
                        || x.getRole().isResident() && (units == null || units.contains(x.getUnitPublicId())))
                .forEach(x -> people.add(x.getUser().getUserId()));
        people.remove(society.userId());
        return people;
    }

    /** For the job: what to remind of in one society, each once before the day and once after it passed. */
    public List<String> remindersDue(String dbName, LocalDate today) {
        return societyJdbc.inTransaction(dbName, db -> {
            List<String> lines = new ArrayList<>();
            MapSqlParameterSource p = new MapSqlParameterSource("today", today).addValue("soon", today.plusDays(SOON_DAYS))
                    .addValue("contract", today.plusDays(CONTRACT_SOON_DAYS));
            db.query("SELECT machine_id, name, next_on FROM machines WHERE is_active = 1 AND next_on <= :soon AND "
                    + "(next_reminded_on IS NULL OR (next_on < :today AND next_reminded_on <= next_on)) FOR UPDATE", p, rs -> {
                LocalDate next = rs.getObject("next_on", LocalDate.class);
                lines.add(rs.getString("name") + (next.isBefore(today) ? " was due on " : ": due on ") + next);
                db.update("UPDATE machines SET next_reminded_on = :today WHERE machine_id = :id",
                        new MapSqlParameterSource("today", today).addValue("id", rs.getLong("machine_id")));
            });
            db.query("SELECT machine_id, name, contract_ends_on FROM machines WHERE is_active = 1 "
                    + "AND contract_ends_on BETWEEN :today AND :contract AND (contract_reminded IS NULL "
                    + "OR contract_reminded <> contract_ends_on) FOR UPDATE", p, rs -> {
                lines.add(rs.getString("name") + ": the contract ends on " + rs.getObject("contract_ends_on", LocalDate.class));
                db.update("UPDATE machines SET contract_reminded = contract_ends_on WHERE machine_id = :id",
                        Map.of("id", rs.getLong("machine_id")));
            });
            return lines;
        });
    }

    // ----- helpers -----

    private static String state(Row m, LocalDate today) {
        if (m.stoppedAt() != null) {
            return "STOPPED";
        }
        boolean ended = m.contractEndsOn() != null && m.contractEndsOn().isBefore(today);
        if (ended || m.nextOn() != null && m.nextOn().isBefore(today)) {
            return "LATE";
        }
        if (m.nextOn() != null && !m.nextOn().isAfter(today.plusDays(SOON_DAYS))
                || m.contractEndsOn() != null && !m.contractEndsOn().isAfter(today.plusDays(CONTRACT_SOON_DAYS))) {
            return "SOON";
        }
        return m.nextOn() == null && m.contractEndsOn() == null ? "NONE" : "FINE";
    }

    private static String category(String kind) {
        return switch (kind) {
            case "LIFT" -> "LIFT";
            case "TANK", "PUMP" -> "WATER";
            case "GENERATOR", "SOLAR" -> "ELECTRICITY";
            case "FIRE", "CCTV", "GATE" -> "SECURITY";
            case "PEST" -> "CLEANING";
            case "INSURANCE", "LICENCE" -> "OFFICE";
            default -> "REPAIR";
        };
    }

    private MapSqlParameterSource values(NamedParameterJdbcTemplate db, MachineRequest r) {
        String name = GateRules.cleanName(r.name(), "Name");
        if (name.length() > 60) {
            throw new IllegalArgumentException("The name is too long (at most 60 characters)");
        }
        if (!KINDS.contains(r.kind() == null ? "" : r.kind())) {
            throw new IllegalArgumentException("Choose what it is");
        }
        if (r.everyMonths() != null && (r.everyMonths() < 1 || r.everyMonths() > 60)) {
            throw new IllegalArgumentException("Service every 1 to 60 months");
        }
        LocalDate latest = today().plusYears(10);
        for (LocalDate day : new LocalDate[]{r.nextOn(), r.contractEndsOn()}) {
            if (day != null && (day.isAfter(latest) || day.isBefore(today().minusYears(5)))) {
                throw new IllegalArgumentException("Check the dates");
            }
        }
        if (r.blockId() != null && db.queryForObject("SELECT COUNT(*) FROM blocks WHERE public_id = :b",
                Map.of("b", r.blockId()), Integer.class) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Block not found");
        }
        String phone = GateRules.optional(r.phone(), 15, "Phone");
        if (phone != null && !phone.matches("^[0-9+ -]{3,15}$")) {
            throw new IllegalArgumentException("Check the phone number");
        }
        return new MapSqlParameterSource("name", name).addValue("kind", r.kind()).addValue("block", r.blockId())
                .addValue("next", r.nextOn()).addValue("every", r.everyMonths())
                .addValue("company", GateRules.optional(r.company(), 80, "Company")).addValue("phone", phone)
                .addValue("ends", r.contractEndsOn()).addValue("cost", amount(r.contractCost()))
                .addValue("note", GateRules.optional(r.note(), 300, "Note"));
    }

    private static Integer amount(Integer rupees) {
        if (rupees != null && (rupees < 1 || rupees > 100_000_000)) {
            throw new IllegalArgumentException("Enter the amount in whole rupees");
        }
        return rupees;
    }

    private static Row find(NamedParameterJdbcTemplate db, String machineId) {
        return rows(db, machineId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found"));
    }

    private static List<Row> rows(NamedParameterJdbcTemplate db, String machineId) {
        return db.query("SELECT m.*, b.name AS block_name FROM machines m LEFT JOIN blocks b "
                        + "ON b.public_id = m.block_public_id WHERE m.is_active = 1 "
                        + (machineId == null ? "" : "AND m.public_id = :id ")
                        + "ORDER BY m.stopped_at IS NULL, COALESCE(m.next_on, m.contract_ends_on) IS NULL, "
                        + "LEAST(COALESCE(m.next_on, '9999-12-31'), COALESCE(m.contract_ends_on, '9999-12-31')), m.name",
                new MapSqlParameterSource("id", machineId), (rs, i) -> new Row(rs.getLong("machine_id"),
                        rs.getString("public_id"), rs.getString("name"), rs.getString("kind"), rs.getString("block_public_id"),
                        rs.getString("block_name"), rs.getObject("next_on", LocalDate.class),
                        (Integer) rs.getObject("every_months", Integer.class), rs.getString("company"), rs.getString("phone"),
                        rs.getObject("contract_ends_on", LocalDate.class), rs.getObject("contract_cost", Integer.class),
                        rs.getString("note"), rs.getTimestamp("stopped_at") == null ? null
                        : rs.getTimestamp("stopped_at").toLocalDateTime(), rs.getString("stopped_why")));
    }

    private static LocalDate today() {
        return GateRules.indianDate(LocalDateTime.now());
    }
}

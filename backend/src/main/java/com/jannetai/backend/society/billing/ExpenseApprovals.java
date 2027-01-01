package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.ProofMedia;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore.ExpenseRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalDecision;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalsResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * "Two people for big things": an expense above the society's limit enters the ledger only when a second person of the
 * admin team (Society Admin, Treasurer, committee) says yes. Salaries and money of bookings are not asked for.
 */
@Service
public class ExpenseApprovals {

    static final String LIMIT = "money.second_yes_above";

    private record Row(long id, String publicId, String title, String category, int amount, LocalDate spentOn,
                       String photoKey, String status, long askedBy, String askedByName, LocalDateTime askedAt,
                       String decidedByName, String reason) {
    }

    private static final String SELECT = "SELECT request_id, public_id, title, category, amount, spent_on, photo_key, status, "
            + "asked_by_user_id, asked_by_name, asked_at, decided_by_name, refuse_reason FROM expense_requests ";
    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getLong("request_id"), rs.getString("public_id"),
            rs.getString("title"), rs.getString("category"), rs.getInt("amount"), rs.getObject("spent_on", LocalDate.class),
            rs.getString("photo_key"), rs.getString("status"), rs.getLong("asked_by_user_id"), rs.getString("asked_by_name"),
            rs.getTimestamp("asked_at").toLocalDateTime(), rs.getString("decided_by_name"), rs.getString("refuse_reason"));

    private final SocietyJdbc societyJdbc;
    private final BillingStore store;
    private final WorkforceStore settings;
    private final SocietyMembershipRepository membershipRepository;
    private final GateAccess access;
    private final ProofMedia media;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public ExpenseApprovals(SocietyJdbc societyJdbc, BillingStore store, WorkforceStore settings,
                            SocietyMembershipRepository membershipRepository, GateAccess access, ProofMedia media,
                            SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.settings = settings;
        this.membershipRepository = membershipRepository;
        this.access = access;
        this.media = media;
        this.alerts = alerts;
        this.audit = audit;
    }

    /** Rupees; 0 = off. */
    int limit() {
        return settings.setting(societyJdbc.current(), LIMIT).map(Integer::parseInt).orElse(0);
    }

    public ApprovalsResponse setLimit(Integer limit) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (limit == null || limit < 0 || limit > LedgerService.MAX_EXPENSE) {
            throw new IllegalArgumentException("Enter the amount in whole rupees");
        }
        if (limit > 0 && membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .noneMatch(m -> SocietyRole.TEAM.contains(m.getRole()) && !m.getUser().getUserId().equals(society.userId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Nobody else could say yes. Add a Treasurer, a committee member or a second Society Admin first");
        }
        int before = limit();
        if (before != limit) {
            settings.putSetting(societyJdbc.current(), LIMIT, String.valueOf(limit), society.userId());
            String what = limit == 0 ? "Big expenses need no second person any more"
                    : "Expenses above " + BillingRules.rupees(limit) + " need a second person";
            audit.record("EXPENSE_LIMIT", "SOCIETY", society.publicId(), what);
            alerts.alertRoles(society.societyId(), SocietyRole.TEAM, society.userId(), society.name() + ": big expenses",
                    what + ".");
        }
        return list();
    }

    void ask(ExpenseRow e) {
        CurrentSociety society = SocietyContext.require();
        String name = access.personName(society.userId());
        societyJdbc.current().update("INSERT INTO expense_requests (public_id, title, category, amount, spent_on, photo_key, "
                        + "asked_by_user_id, asked_by_name, asked_at) VALUES (:id, :title, :category, :amount, :day, :photo, "
                        + ":user, :name, :now)",
                new MapSqlParameterSource("id", e.publicId()).addValue("title", e.title()).addValue("category", e.category())
                        .addValue("amount", e.amount()).addValue("day", e.spentOn()).addValue("photo", e.photoKey())
                        .addValue("user", society.userId()).addValue("name", name).addValue("now", LocalDateTime.now()));
        audit.record("EXPENSE_ASKED", "EXPENSE", e.publicId(), e.title() + ", " + BillingRules.rupees(e.amount()));
        alerts.alertRoles(society.societyId(), SocietyRole.TEAM, society.userId(), society.name() + ": second yes needed",
                name + " wants to enter " + e.title() + ", " + BillingRules.rupees(e.amount()) + ". Open Big expenses.");
    }

    public ApprovalsResponse list() {
        CurrentSociety society = SocietyPermissions.requireTeam();
        List<Row> rows = societyJdbc.current().query(SELECT + "WHERE status = 'WAITING' OR decided_at > :since "
                        + "ORDER BY status = 'WAITING' DESC, asked_at DESC LIMIT 200",
                new MapSqlParameterSource("since", LocalDateTime.now().minusDays(90)), ROW);
        return new ApprovalsResponse(limit(), society.hasRole(SocietyRole.SOCIETY_ADMIN), rows.stream().map(r -> {
            boolean mine = r.askedBy() == society.userId();
            return new ApprovalResponse(r.publicId(), r.title(), r.category(), r.amount(), r.spentOn(), r.photoKey() != null,
                    r.status(), r.askedByName(), r.askedAt(), r.decidedByName(), r.reason(), mine,
                    !mine && "WAITING".equals(r.status()));
        }).toList());
    }

    public ApprovalsResponse decide(String requestId, ApprovalDecision decision) {
        CurrentSociety society = SocietyPermissions.requireTeam();
        String name = access.personName(society.userId());
        Row done = societyJdbc.inTransaction(db -> {
            Row r = find(db, requestId, " FOR UPDATE");
            boolean mine = r.askedBy() == society.userId();
            if (!"WAITING".equals(r.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This is already decided");
            }
            if (mine && decision.yes()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Somebody else has to say yes");
            }
            String reason = decision.yes() || mine ? null : BillingRules.reason(decision.reason());
            String status = decision.yes() ? "YES" : mine ? "BACK" : "NO";
            db.update("UPDATE expense_requests SET status = :s, decided_by_user_id = :u, decided_by_name = :n, "
                            + "decided_at = :now, refuse_reason = :r WHERE request_id = :id",
                    new MapSqlParameterSource("s", status).addValue("u", society.userId()).addValue("n", name)
                            .addValue("now", LocalDateTime.now()).addValue("r", reason).addValue("id", r.id()));
            if (decision.yes()) {
                store.insertExpense(db, new ExpenseRow(r.publicId(), r.title(), r.amount(), r.spentOn(), r.photoKey(),
                        r.category(), "MANUAL"), r.askedBy());
            }
            return find(db, requestId, "");
        });
        audit.record("EXPENSE_" + done.status(), "EXPENSE", requestId, done.title() + ", "
                + BillingRules.rupees(done.amount()) + (done.reason() == null ? "" : ": " + done.reason()));
        if (done.askedBy() != society.userId()) {
            alerts.alertUser(done.askedBy(), society.name() + ": " + done.title(), name + (decision.yes()
                    ? " said yes. It is in the ledger now." : " said no: " + done.reason()));
        }
        return list();
    }

    public LinkResponse photo(String requestId) {
        SocietyPermissions.requireTeam();
        Row r = find(societyJdbc.current(), requestId, "");
        if (r.photoKey() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This expense has no photo");
        }
        return new LinkResponse(media.url(r.photoKey()));
    }

    private static Row find(NamedParameterJdbcTemplate db, String requestId, String lock) {
        return db.query(SELECT + "WHERE public_id = :id" + lock, new MapSqlParameterSource("id", requestId), ROW).stream()
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }
}

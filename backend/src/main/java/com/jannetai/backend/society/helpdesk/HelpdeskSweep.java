package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.ComplaintRow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Time-based helpdesk rules for one society database:
 * <ul>
 *   <li>past the category time limit: flagged once (escalated_at), so the
 *       Society Admin sees it in the queue's "past the time limit" view;</li>
 *   <li>RESOLVED and not answered by the resident for auto-close-days:
 *       CLOSED with closed_by = AUTO.</li>
 * </ul>
 * Each change is guarded by the expected status and written with its history
 * line in one transaction, so a resident acting at the same moment wins cleanly.
 */
@Component
public class HelpdeskSweep {

    /** What one run changed in one society. */
    public record Result(List<ComplaintRow> escalated, List<ComplaintRow> autoClosed) {
    }

    private final SocietyJdbc societyJdbc;
    private final HelpdeskStore store;
    private final int autoCloseDays;

    public HelpdeskSweep(SocietyJdbc societyJdbc, HelpdeskStore store,
                         @Value("${app.society.helpdesk.auto-close-days:3}") int autoCloseDays) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.autoCloseDays = Math.max(1, autoCloseDays);
    }

    public Result run(String dbName, LocalDateTime now) {
        NamedParameterJdbcTemplate db = societyJdbc.forDatabase(dbName);
        List<ComplaintRow> escalated = new ArrayList<>();
        for (ComplaintRow c : store.overdue(db, now)) {
            boolean changed = societyJdbc.inTransaction(dbName, tx -> {
                if (!store.update(tx, c.id(), EnumSet.of(c.status()), "escalated_at = :now, updated_at = :now",
                        new MapSqlParameterSource("now", now))) {
                    return false;
                }
                store.insertEvent(tx, c.id(), null, HelpdeskService.ROLE_SYSTEM, "ESCALATED", c.status(), c.status(),
                        "Past the time limit", now);
                return true;
            });
            if (changed) {
                escalated.add(c);
            }
        }
        List<ComplaintRow> closed = new ArrayList<>();
        for (ComplaintRow c : store.resolvedBefore(db, now.minusDays(autoCloseDays))) {
            boolean changed = societyJdbc.inTransaction(dbName, tx -> {
                if (!store.update(tx, c.id(), EnumSet.of(HelpdeskStatus.RESOLVED),
                        "status = 'CLOSED', closed_at = :now, closed_by = 'AUTO', updated_at = :now",
                        new MapSqlParameterSource("now", now))) {
                    return false;
                }
                store.insertEvent(tx, c.id(), null, HelpdeskService.ROLE_SYSTEM, "AUTO_CLOSED", HelpdeskStatus.RESOLVED,
                        HelpdeskStatus.CLOSED, "No answer from the resident in " + autoCloseDays + " days", now);
                return true;
            });
            if (changed) {
                closed.add(c);
            }
        }
        return new Result(escalated, closed);
    }
}

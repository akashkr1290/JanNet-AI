package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAuditService;
import com.jannetai.backend.society.community.CommunityStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Housekeeping for Sections 5 and 7 in one society database:
 * <ul>
 *   <li>duties left open for 16 hours are ended (AUTO); daily help still "inside" after 14 hours are marked out</li>
 *   <li>worker location points older than 24 hours are deleted</li>
 *   <li>attendance (duties, daily help visits) and the audit log are kept for retention-days (400 by default)</li>
 *   <li>deleted or hidden community posts are removed for good after 30 days</li>
 * </ul>
 */
@Component
public class WorkforceSweep {

    public record Result(int dutiesEnded, int visitsClosed, int locationsDeleted, int rowsDeleted) {
    }

    private final SocietyJdbc societyJdbc;
    private final WorkforceStore store;
    private final CommunityStore communityStore;
    private final int retentionDays;

    public WorkforceSweep(SocietyJdbc societyJdbc, WorkforceStore store, CommunityStore communityStore,
                          @Value("${app.society.housekeeping.retention-days:400}") int retentionDays) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.communityStore = communityStore;
        this.retentionDays = Math.max(30, retentionDays);
    }

    public Result run(String dbName, LocalDateTime now) {
        NamedParameterJdbcTemplate db = societyJdbc.forDatabase(dbName);
        int duties = store.endStaleDuties(db, now.minusHours(WorkforceRules.AUTO_END_DUTY_HOURS),
                WorkforceRules.AUTO_END_DUTY_HOURS);
        int visits = store.closeStaleVisits(db, now.minusHours(WorkforceRules.AUTO_OUT_HELP_HOURS),
                WorkforceRules.AUTO_OUT_HELP_HOURS);
        int points = store.deleteLocationsBefore(db, now.minusHours(WorkforceRules.LOCATION_KEEP_HOURS));
        LocalDateTime keepFrom = now.minusDays(retentionDays);
        int rows = store.deleteDutiesBefore(db, keepFrom)
                + store.deleteVisitsBefore(db, keepFrom)
                + SocietyAuditService.deleteOlderThan(db, keepFrom)
                + communityStore.purgeRemovedPostsBefore(db, now.minusDays(30));
        return new Result(duties, visits, points, rows);
    }
}

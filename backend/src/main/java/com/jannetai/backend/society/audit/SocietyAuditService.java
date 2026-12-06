package com.jannetai.backend.society.audit;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

/** The Society Admin reads the audit log, newest first, 50 rows a page. */
@Service
public class SocietyAuditService {

    public static final int PAGE = 50;

    public record AuditEntryResponse(long auditId, String actorName, String actorRole, String action,
                                     String targetType, String targetId, String detail, LocalDateTime createdAt) {
    }

    private final SocietyJdbc societyJdbc;

    public SocietyAuditService(SocietyJdbc societyJdbc) {
        this.societyJdbc = societyJdbc;
    }

    /** @param beforeId only rows older than this audit id (the last id of the previous page), or null */
    public List<AuditEntryResponse> list(Long beforeId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        return db.query("SELECT audit_id, actor_name, actor_role, action, target_type, target_id, detail, created_at "
                        + "FROM society_audit_log " + (beforeId == null ? "" : "WHERE audit_id < :before ")
                        + "ORDER BY audit_id DESC LIMIT " + PAGE,
                new MapSqlParameterSource("before", beforeId),
                (rs, i) -> {
                    Timestamp at = rs.getTimestamp("created_at");
                    return new AuditEntryResponse(rs.getLong("audit_id"), rs.getString("actor_name"),
                            rs.getString("actor_role"), rs.getString("action"), rs.getString("target_type"),
                            rs.getString("target_id"), rs.getString("detail"), at == null ? null : at.toLocalDateTime());
                });
    }

    /** Housekeeping: delete rows older than the retention period in one society database. */
    public static int deleteOlderThan(NamedParameterJdbcTemplate db, LocalDateTime before) {
        return db.update("DELETE FROM society_audit_log WHERE created_at < :before LIMIT 5000",
                new MapSqlParameterSource("before", before));
    }
}

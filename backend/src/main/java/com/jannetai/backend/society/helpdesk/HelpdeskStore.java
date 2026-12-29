package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.helpdesk.dto.EventItem;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import com.jannetai.backend.storage.StoredObject;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * SQL for helpdesk tables in a society database (V2__helpdesk.sql). Every
 * method takes the society's own JDBC template, so it can only touch that
 * society's tables. Times are written from Java (UTC JVM) so they match the
 * rest of the backend.
 */
@Component
public class HelpdeskStore {

    /** A row of complaints joined with its category name. */
    public record ComplaintRow(
            long id, String publicId, String unitPublicId, String unitLabel, String locationType,
            long raisedByUserId, String raisedByMembershipId, String raisedByName, String description,
            HelpdeskStatus status, String categoryCode, String categoryName, String categorySource,
            String aiCategory, BigDecimal aiConfidence, String aiSummary, String aiFallbackReason,
            String workerMembershipId, Long workerUserId, String workerName,
            LocalDateTime assignedAt, LocalDateTime startedAt, LocalDateTime resolvedAt, String resolutionNote,
            LocalDateTime closedAt, String closedBy, LocalDateTime dueAt, LocalDateTime escalatedAt,
            int reopenCount, Integer rating, String ratingComment, LocalDateTime createdAt) {
    }

    /** Values of a new complaint. */
    public record NewComplaint(
            String publicId, String unitPublicId, String unitLabel, String locationType,
            long raisedByUserId, String raisedByMembershipId, String raisedByName, String description,
            HelpdeskStatus status, String categoryCode, String categorySource, String aiCategory,
            BigDecimal aiConfidence, String aiSummary, String aiFallbackReason,
            LocalDateTime dueAt, LocalDateTime createdAt) {
    }

    public record MediaRow(String kind, String storageKey) {
    }

    static final String SELECT = "SELECT c.complaint_id, c.public_id, c.unit_public_id, c.unit_label, c.location_type, "
            + "c.raised_by_user_id, c.raised_by_membership_public_id, c.raised_by_name, c.description, c.status, "
            + "c.category_code, cat.name AS category_name, c.category_source, c.ai_category, c.ai_confidence, "
            + "c.ai_summary, c.ai_fallback_reason, c.assigned_worker_membership_id, c.assigned_worker_user_id, "
            + "c.assigned_worker_name, c.assigned_at, c.started_at, c.resolved_at, c.resolution_note, c.closed_at, "
            + "c.closed_by, c.due_at, c.escalated_at, c.reopen_count, c.rating, c.rating_comment, c.created_at "
            + "FROM complaints c LEFT JOIN helpdesk_categories cat ON cat.code = c.category_code ";

    static final RowMapper<ComplaintRow> ROW = (rs, i) -> new ComplaintRow(
            rs.getLong("complaint_id"), rs.getString("public_id"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), rs.getString("location_type"), rs.getLong("raised_by_user_id"),
            rs.getString("raised_by_membership_public_id"), rs.getString("raised_by_name"), rs.getString("description"),
            HelpdeskStatus.valueOf(rs.getString("status")), rs.getString("category_code"),
            rs.getString("category_name"), rs.getString("category_source"), rs.getString("ai_category"),
            rs.getBigDecimal("ai_confidence"), rs.getString("ai_summary"), rs.getString("ai_fallback_reason"),
            rs.getString("assigned_worker_membership_id"), nullableLong(rs, "assigned_worker_user_id"),
            rs.getString("assigned_worker_name"), ts(rs, "assigned_at"), ts(rs, "started_at"),
            ts(rs, "resolved_at"), rs.getString("resolution_note"), ts(rs, "closed_at"), rs.getString("closed_by"),
            ts(rs, "due_at"), ts(rs, "escalated_at"), rs.getInt("reopen_count"), nullableInt(rs, "rating"),
            rs.getString("rating_comment"), ts(rs, "created_at"));

    // ---- categories ----

    public List<HelpdeskCategoryResponse> categories(NamedParameterJdbcTemplate db) {
        return db.query("SELECT code, name, sla_hours FROM helpdesk_categories WHERE is_active = TRUE "
                        + "ORDER BY sort_order, name", new MapSqlParameterSource(),
                (rs, i) -> new HelpdeskCategoryResponse(rs.getString("code"), rs.getString("name"), rs.getInt("sla_hours")));
    }

    public Optional<HelpdeskCategoryResponse> category(NamedParameterJdbcTemplate db, String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return categories(db).stream().filter(c -> c.code().equals(code)).findFirst();
    }

    // ---- complaints ----

    public long insertComplaint(NamedParameterJdbcTemplate db, NewComplaint c) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update("INSERT INTO complaints (public_id, unit_public_id, unit_label, location_type, raised_by_user_id, "
                        + "raised_by_membership_public_id, raised_by_name, description, status, category_code, "
                        + "category_source, ai_category, ai_confidence, ai_summary, ai_fallback_reason, due_at, "
                        + "created_at, updated_at) VALUES (:publicId, :unit, :unitLabel, :location, :userId, "
                        + ":membershipId, :name, :description, :status, :category, :source, :aiCategory, :aiConfidence, "
                        + ":aiSummary, :aiFallback, :dueAt, :now, :now)",
                new MapSqlParameterSource()
                        .addValue("publicId", c.publicId()).addValue("unit", c.unitPublicId())
                        .addValue("unitLabel", c.unitLabel()).addValue("location", c.locationType())
                        .addValue("userId", c.raisedByUserId()).addValue("membershipId", c.raisedByMembershipId())
                        .addValue("name", c.raisedByName()).addValue("description", c.description())
                        .addValue("status", c.status().name()).addValue("category", c.categoryCode())
                        .addValue("source", c.categorySource()).addValue("aiCategory", c.aiCategory())
                        .addValue("aiConfidence", c.aiConfidence()).addValue("aiSummary", c.aiSummary())
                        .addValue("aiFallback", c.aiFallbackReason()).addValue("dueAt", c.dueAt())
                        .addValue("now", c.createdAt()),
                keys, new String[]{"complaint_id"});
        Number key = keys.getKey();
        if (key == null) {
            throw new IllegalStateException("No id returned for the new complaint");
        }
        return key.longValue();
    }

    public Optional<ComplaintRow> findByPublicId(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(SELECT + "WHERE c.public_id = :id", new MapSqlParameterSource("id", publicId), ROW)
                .stream().findFirst();
    }

    /** One person's complaints with the given statuses, newest first (at most 200). */
    public List<ComplaintRow> listFiledBy(NamedParameterJdbcTemplate db, long userId, Collection<HelpdeskStatus> statuses) {
        return db.query(SELECT + "WHERE c.raised_by_user_id = :userId AND c.status IN (:statuses) "
                        + "ORDER BY c.created_at DESC, c.complaint_id DESC LIMIT 200",
                new MapSqlParameterSource("userId", userId).addValue("statuses", names(statuses)), ROW);
    }

    /** Repairs inside one flat, filed since a time by anybody, newest first. */
    public List<ComplaintRow> listOfFlat(NamedParameterJdbcTemplate db, String unitPublicId, LocalDateTime since) {
        return db.query(SELECT + "WHERE c.unit_public_id = :unit AND c.location_type = 'FLAT' AND c.created_at >= :since "
                        + "ORDER BY c.created_at DESC, c.complaint_id DESC LIMIT 100",
                new MapSqlParameterSource("unit", unitPublicId).addValue("since", since), ROW);
    }

    /**
     * Changes a complaint only if it is still in one of the expected statuses
     * (so two people acting at once cannot both win). {@code setClause} is
     * always a constant from the service, never user input. Returns true when
     * the row changed.
     */
    public boolean update(NamedParameterJdbcTemplate db, long id, Collection<HelpdeskStatus> expected, String setClause,
                          MapSqlParameterSource params) {
        params.addValue("complaintId", id).addValue("expected", names(expected));
        return db.update("UPDATE complaints SET " + setClause + " WHERE complaint_id = :complaintId "
                + "AND status IN (:expected)", params) == 1;
    }

    /**
     * The maintenance queue: complaints with the given statuses (optionally only
     * those past their time limit), NEEDS_CATEGORY first, then oldest first
     * (at most 300).
     */
    public List<ComplaintRow> listByStatus(NamedParameterJdbcTemplate db, Collection<HelpdeskStatus> statuses,
                                           boolean escalatedOnly) {
        return db.query(SELECT + "WHERE c.status IN (:statuses)" + (escalatedOnly ? " AND c.escalated_at IS NOT NULL" : "")
                        + " ORDER BY (c.status = 'NEEDS_CATEGORY') DESC, c.created_at ASC, c.complaint_id ASC LIMIT 300",
                new MapSqlParameterSource("statuses", names(statuses)), ROW);
    }

    /** One worker's jobs with the given statuses: nearest time limit first (at most 200). */
    public List<ComplaintRow> listForWorker(NamedParameterJdbcTemplate db, long workerUserId,
                                            Collection<HelpdeskStatus> statuses) {
        return db.query(SELECT + "WHERE c.assigned_worker_user_id = :userId AND c.status IN (:statuses) "
                        + "ORDER BY (c.due_at IS NULL), c.due_at ASC, c.created_at DESC LIMIT 200",
                new MapSqlParameterSource("userId", workerUserId).addValue("statuses", names(statuses)), ROW);
    }

    /** Complaints past their time limit that were not escalated yet (at most 500 per run). */
    public List<ComplaintRow> overdue(NamedParameterJdbcTemplate db, LocalDateTime now) {
        return db.query(SELECT + "WHERE c.status IN (:statuses) AND c.due_at < :now AND c.escalated_at IS NULL "
                        + "ORDER BY c.due_at LIMIT 500",
                new MapSqlParameterSource("statuses", names(HelpdeskStatus.TIMED)).addValue("now", now), ROW);
    }

    /** Fixed complaints the resident has not answered since before the cutoff (at most 500 per run). */
    public List<ComplaintRow> resolvedBefore(NamedParameterJdbcTemplate db, LocalDateTime cutoff) {
        return db.query(SELECT + "WHERE c.status = 'RESOLVED' AND c.resolved_at < :cutoff ORDER BY c.resolved_at LIMIT 500",
                new MapSqlParameterSource("cutoff", cutoff), ROW);
    }

    /** Open jobs (ASSIGNED or IN_PROGRESS) per worker membership id. */
    public Map<String, Integer> openJobCounts(NamedParameterJdbcTemplate db) {
        Map<String, Integer> counts = new HashMap<>();
        db.query("SELECT assigned_worker_membership_id AS m, COUNT(*) AS n FROM complaints "
                        + "WHERE status IN ('ASSIGNED', 'IN_PROGRESS') AND assigned_worker_membership_id IS NOT NULL "
                        + "GROUP BY assigned_worker_membership_id", new MapSqlParameterSource(),
                rs -> {
                    counts.put(rs.getString("m"), rs.getInt("n"));
                });
        return counts;
    }

    /** Trades (category codes) per worker membership id, in the order of the category list. */
    public Map<String, List<String>> trades(NamedParameterJdbcTemplate db) {
        return tradesBy(db, "code");
    }

    /** Names of the trades per worker membership id, in the same order as {@link #trades}. */
    public Map<String, List<String>> tradeNames(NamedParameterJdbcTemplate db) {
        return tradesBy(db, "name");
    }

    private static Map<String, List<String>> tradesBy(NamedParameterJdbcTemplate db, String column) {
        Map<String, List<String>> trades = new HashMap<>();
        db.query("SELECT t.membership_public_id, c.code, c.name FROM worker_trades t "
                        + "JOIN helpdesk_categories c ON c.code = t.category_code ORDER BY c.sort_order, c.name, c.code",
                new MapSqlParameterSource(),
                rs -> {
                    trades.computeIfAbsent(rs.getString("membership_public_id"), k -> new ArrayList<>())
                            .add(rs.getString(column));
                });
        return trades;
    }

    public void replaceTrades(NamedParameterJdbcTemplate db, String membershipId, Collection<String> codes) {
        db.update("DELETE FROM worker_trades WHERE membership_public_id = :m", new MapSqlParameterSource("m", membershipId));
        for (String code : codes) {
            db.update("INSERT INTO worker_trades (membership_public_id, category_code) VALUES (:m, :c)",
                    new MapSqlParameterSource("m", membershipId).addValue("c", code));
        }
    }

    // ---- photos ----

    public void insertMedia(NamedParameterJdbcTemplate db, long complaintId, String kind, StoredObject stored,
                            long userId, LocalDateTime now) {
        db.update("INSERT INTO complaint_media (complaint_id, kind, storage_key, content_type, size_bytes, "
                        + "uploaded_by_user_id, created_at) VALUES (:id, :kind, :key, :type, :size, :userId, :now)",
                new MapSqlParameterSource("id", complaintId).addValue("kind", kind)
                        .addValue("key", stored.storageKey()).addValue("type", stored.contentType())
                        .addValue("size", stored.fileSizeBytes()).addValue("userId", userId).addValue("now", now));
    }

    public List<MediaRow> media(NamedParameterJdbcTemplate db, long complaintId) {
        return db.query("SELECT kind, storage_key FROM complaint_media WHERE complaint_id = :id ORDER BY media_id",
                new MapSqlParameterSource("id", complaintId),
                (rs, i) -> new MediaRow(rs.getString("kind"), rs.getString("storage_key")));
    }

    // ---- history ----

    public void insertEvent(NamedParameterJdbcTemplate db, long complaintId, Long actorUserId, String actorRole,
                            String type, HelpdeskStatus from, HelpdeskStatus to, String note, LocalDateTime now) {
        db.update("INSERT INTO complaint_events (complaint_id, actor_user_id, actor_role, event_type, from_status, "
                        + "to_status, note, created_at) VALUES (:id, :actor, :role, :type, :from, :to, :note, :now)",
                new MapSqlParameterSource("id", complaintId).addValue("actor", actorUserId)
                        .addValue("role", actorRole).addValue("type", type)
                        .addValue("from", from == null ? null : from.name()).addValue("to", to == null ? null : to.name())
                        .addValue("note", note == null ? null : truncate(note, 500)).addValue("now", now));
    }

    public List<EventItem> events(NamedParameterJdbcTemplate db, long complaintId) {
        return db.query("SELECT event_type, from_status, to_status, actor_role, note, created_at FROM complaint_events "
                        + "WHERE complaint_id = :id ORDER BY event_id", new MapSqlParameterSource("id", complaintId),
                (rs, i) -> new EventItem(rs.getString("event_type"), rs.getString("from_status"),
                        rs.getString("to_status"), rs.getString("actor_role"), rs.getString("note"),
                        ts(rs, "created_at")));
    }

    // ---- helpers ----

    static List<String> names(Collection<HelpdeskStatus> statuses) {
        return statuses.stream().map(Enum::name).toList();
    }

    static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}

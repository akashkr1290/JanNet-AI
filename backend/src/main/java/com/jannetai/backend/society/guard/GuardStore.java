package com.jannetai.backend.society.guard;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** SQL for guard reports, handovers and rounds (society migration V10). */
@Component
public class GuardStore {

    public record ReportRow(long id, String publicId, String place, String words, String photoKey, String status,
                            long createdByUserId, String createdByName, LocalDateTime createdAt, String closedByName,
                            String closedNote, LocalDateTime closedAt) {
    }

    public record HandoverRow(String publicId, String note, int waiting, int inside, int parcels, long createdByUserId,
                              String createdByName, LocalDateTime createdAt, String seenByName, LocalDateTime seenAt) {
    }

    public record PointRow(long id, String publicId, String name, String token) {
    }

    public record RoundRow(long id, String publicId, long guardUserId, String guardName, LocalDateTime startedAt,
                           LocalDateTime endedAt, int total) {
    }

    public record ScanRow(long roundId, long pointId, String pointName, LocalDateTime scannedAt) {
    }

    private static final RowMapper<ReportRow> REPORT = (rs, i) -> new ReportRow(rs.getLong("report_id"),
            rs.getString("public_id"), rs.getString("place"), rs.getString("words"), rs.getString("photo_key"),
            rs.getString("status"), rs.getLong("created_by_user_id"), rs.getString("created_by_name"),
            ts(rs, "created_at"), rs.getString("closed_by_name"), rs.getString("closed_note"), ts(rs, "closed_at"));
    private static final String REPORT_SELECT = "SELECT report_id, public_id, place, words, photo_key, status, "
            + "created_by_user_id, created_by_name, created_at, closed_by_name, closed_note, closed_at FROM guard_reports ";

    private static final RowMapper<HandoverRow> HANDOVER = (rs, i) -> new HandoverRow(rs.getString("public_id"),
            rs.getString("note"), rs.getInt("waiting_count"), rs.getInt("inside_count"), rs.getInt("parcel_count"),
            rs.getLong("created_by_user_id"), rs.getString("created_by_name"), ts(rs, "created_at"),
            rs.getString("seen_by_name"), ts(rs, "seen_at"));
    private static final String HANDOVER_SELECT = "SELECT public_id, note, waiting_count, inside_count, parcel_count, "
            + "created_by_user_id, created_by_name, created_at, seen_by_name, seen_at FROM guard_handovers ";

    private static final RowMapper<PointRow> POINT = (rs, i) -> new PointRow(rs.getLong("point_id"),
            rs.getString("public_id"), rs.getString("name"), rs.getString("token"));
    private static final String POINT_SELECT = "SELECT point_id, public_id, name, token FROM round_points "
            + "WHERE is_active = TRUE ";

    private static final RowMapper<RoundRow> ROUND = (rs, i) -> new RoundRow(rs.getLong("round_id"),
            rs.getString("public_id"), rs.getLong("guard_user_id"), rs.getString("guard_name"), ts(rs, "started_at"),
            ts(rs, "ended_at"), rs.getInt("points_total"));
    private static final String ROUND_SELECT = "SELECT round_id, public_id, guard_user_id, guard_name, started_at, "
            + "ended_at, points_total FROM guard_rounds ";

    // ----- reports -----

    public void insertReport(NamedParameterJdbcTemplate db, ReportRow r) {
        db.update("INSERT INTO guard_reports (public_id, place, words, photo_key, created_by_user_id, created_by_name, "
                        + "created_at) VALUES (:id, :place, :words, :photo, :by, :byName, :now)",
                new MapSqlParameterSource("id", r.publicId()).addValue("place", r.place()).addValue("words", r.words())
                        .addValue("photo", r.photoKey()).addValue("by", r.createdByUserId())
                        .addValue("byName", r.createdByName()).addValue("now", r.createdAt()));
    }

    /** Open ones first, then the newest. */
    public List<ReportRow> reports(NamedParameterJdbcTemplate db) {
        return db.query(REPORT_SELECT + "ORDER BY status = 'DONE', created_at DESC, report_id DESC LIMIT 100",
                new MapSqlParameterSource(), REPORT);
    }

    public Optional<ReportRow> report(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(REPORT_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), REPORT)
                .stream().findFirst();
    }

    public boolean closeReport(NamedParameterJdbcTemplate db, long id, String note, String byName, LocalDateTime now) {
        return db.update("UPDATE guard_reports SET status = 'DONE', closed_note = :note, closed_by_name = :by, "
                        + "closed_at = :now WHERE report_id = :id AND status = 'OPEN'",
                new MapSqlParameterSource("id", id).addValue("note", note).addValue("by", byName)
                        .addValue("now", now)) == 1;
    }

    // ----- handovers -----

    public void insertHandover(NamedParameterJdbcTemplate db, HandoverRow h) {
        db.update("INSERT INTO guard_handovers (public_id, note, waiting_count, inside_count, parcel_count, "
                        + "created_by_user_id, created_by_name, created_at) VALUES (:id, :note, :waiting, :inside, "
                        + ":parcels, :by, :byName, :now)",
                new MapSqlParameterSource("id", h.publicId()).addValue("note", h.note()).addValue("waiting", h.waiting())
                        .addValue("inside", h.inside()).addValue("parcels", h.parcels())
                        .addValue("by", h.createdByUserId()).addValue("byName", h.createdByName())
                        .addValue("now", h.createdAt()));
    }

    public List<HandoverRow> handovers(NamedParameterJdbcTemplate db, int limit) {
        return db.query(HANDOVER_SELECT + "ORDER BY created_at DESC, handover_id DESC LIMIT :limit",
                new MapSqlParameterSource("limit", limit), HANDOVER);
    }

    public boolean seeHandover(NamedParameterJdbcTemplate db, String publicId, String byName, LocalDateTime now) {
        return db.update("UPDATE guard_handovers SET seen_by_name = :by, seen_at = :now "
                        + "WHERE public_id = :id AND seen_at IS NULL",
                new MapSqlParameterSource("id", publicId).addValue("by", byName).addValue("now", now)) == 1;
    }

    // ----- rounds -----

    public List<PointRow> points(NamedParameterJdbcTemplate db) {
        return db.query(POINT_SELECT + "ORDER BY point_id LIMIT 100", new MapSqlParameterSource(), POINT);
    }

    public void insertPoint(NamedParameterJdbcTemplate db, PointRow p) {
        db.update("INSERT INTO round_points (public_id, name, token) VALUES (:id, :name, :token)",
                new MapSqlParameterSource("id", p.publicId()).addValue("name", p.name()).addValue("token", p.token()));
    }

    public boolean removePoint(NamedParameterJdbcTemplate db, String publicId) {
        return db.update("UPDATE round_points SET is_active = FALSE WHERE public_id = :id AND is_active = TRUE",
                new MapSqlParameterSource("id", publicId)) == 1;
    }

    public void insertRound(NamedParameterJdbcTemplate db, RoundRow r) {
        db.update("INSERT INTO guard_rounds (public_id, guard_user_id, guard_name, started_at, points_total) "
                        + "VALUES (:id, :guard, :name, :now, :total)",
                new MapSqlParameterSource("id", r.publicId()).addValue("guard", r.guardUserId())
                        .addValue("name", r.guardName()).addValue("now", r.startedAt()).addValue("total", r.total()));
    }

    /** The round this guard started after a time and has not ended. */
    public Optional<RoundRow> openRound(NamedParameterJdbcTemplate db, long guardUserId, LocalDateTime after) {
        return db.query(ROUND_SELECT + "WHERE guard_user_id = :guard AND ended_at IS NULL AND started_at > :after "
                        + "ORDER BY round_id DESC LIMIT 1",
                new MapSqlParameterSource("guard", guardUserId).addValue("after", after), ROUND).stream().findFirst();
    }

    public List<RoundRow> rounds(NamedParameterJdbcTemplate db, int limit) {
        return db.query(ROUND_SELECT + "ORDER BY started_at DESC, round_id DESC LIMIT :limit",
                new MapSqlParameterSource("limit", limit), ROUND);
    }

    public void endRound(NamedParameterJdbcTemplate db, long roundId, LocalDateTime now) {
        db.update("UPDATE guard_rounds SET ended_at = :now WHERE round_id = :id AND ended_at IS NULL",
                new MapSqlParameterSource("id", roundId).addValue("now", now));
    }

    /** False when this point was already scanned on this round. */
    public boolean insertScan(NamedParameterJdbcTemplate db, ScanRow s) {
        try {
            db.update("INSERT INTO round_scans (round_id, point_id, point_name, scanned_at) VALUES (:round, :point, "
                            + ":name, :now)",
                    new MapSqlParameterSource("round", s.roundId()).addValue("point", s.pointId())
                            .addValue("name", s.pointName()).addValue("now", s.scannedAt()));
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public List<ScanRow> scans(NamedParameterJdbcTemplate db, Collection<Long> roundIds) {
        if (roundIds.isEmpty()) {
            return List.of();
        }
        return db.query("SELECT round_id, point_id, point_name, scanned_at FROM round_scans WHERE round_id IN (:ids) "
                        + "ORDER BY scanned_at, point_id", new MapSqlParameterSource("ids", roundIds),
                (rs, i) -> new ScanRow(rs.getLong("round_id"), rs.getLong("point_id"), rs.getString("point_name"),
                        ts(rs, "scanned_at")));
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}

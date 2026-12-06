package com.jannetai.backend.society.gate;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * SQL for the gate tables in a society database (V3__gate.sql). Every method
 * takes the society's own JDBC template, so it can only touch that society's
 * tables. Times are written from Java (UTC JVM).
 */
@Component
public class GateStore {

    /** A gate register row. */
    public record EntryRow(
            long id, String publicId, String kind, String visitorName, String visitorPhone, int guestCount,
            String vehiclePlate, String vehicleType, String company, String unitPublicId, String unitLabel,
            GateStatus status, String approvedVia, Long passId, String photoKey, long guardUserId, String guardName,
            Long decidedByUserId, String decidedByName, LocalDateTime decidedAt, String guardNote,
            LocalDateTime enteredAt, LocalDateTime exitedAt, LocalDateTime collectedAt, LocalDateTime createdAt) {
    }

    /** Values of a new register row. */
    public record NewEntry(
            String publicId, String kind, String visitorName, String visitorPhone, int guestCount,
            String vehiclePlate, String vehicleType, String company, String unitPublicId, String unitLabel,
            GateStatus status, String approvedVia, Long passId, String photoKey, long guardUserId, String guardName,
            LocalDateTime enteredAt, LocalDateTime createdAt) {
    }

    /** A flat of this society. */
    public record UnitRef(String publicId, String label, boolean active) {
    }

    static final String ENTRY_SELECT = "SELECT entry_id, public_id, kind, visitor_name, visitor_phone, guest_count, "
            + "vehicle_plate, vehicle_type, company, unit_public_id, unit_label, status, approved_via, pass_id, "
            + "photo_key, guard_user_id, guard_name, decided_by_user_id, decided_by_name, decided_at, guard_note, "
            + "entered_at, exited_at, collected_at, created_at FROM gate_entries ";

    static final RowMapper<EntryRow> ENTRY = (rs, i) -> new EntryRow(
            rs.getLong("entry_id"), rs.getString("public_id"), rs.getString("kind"), rs.getString("visitor_name"),
            rs.getString("visitor_phone"), rs.getInt("guest_count"), rs.getString("vehicle_plate"),
            rs.getString("vehicle_type"), rs.getString("company"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), GateStatus.valueOf(rs.getString("status")), rs.getString("approved_via"),
            nullableLong(rs, "pass_id"), rs.getString("photo_key"), rs.getLong("guard_user_id"),
            rs.getString("guard_name"), nullableLong(rs, "decided_by_user_id"), rs.getString("decided_by_name"),
            ts(rs, "decided_at"), rs.getString("guard_note"), ts(rs, "entered_at"), ts(rs, "exited_at"),
            ts(rs, "collected_at"), ts(rs, "created_at"));

    // ---- flats ----

    public Optional<UnitRef> unit(NamedParameterJdbcTemplate db, String unitPublicId) {
        if (unitPublicId == null || unitPublicId.length() != 36) {
            return Optional.empty();
        }
        return db.query("SELECT public_id, label, is_active FROM units WHERE public_id = :id",
                new MapSqlParameterSource("id", unitPublicId),
                (rs, i) -> new UnitRef(rs.getString("public_id"), rs.getString("label"), rs.getBoolean("is_active")))
                .stream().findFirst();
    }

    // ---- gate register ----

    public long insertEntry(NamedParameterJdbcTemplate db, NewEntry e) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update("INSERT INTO gate_entries (public_id, kind, visitor_name, visitor_phone, guest_count, vehicle_plate, "
                        + "vehicle_type, company, unit_public_id, unit_label, status, approved_via, pass_id, photo_key, "
                        + "guard_user_id, guard_name, entered_at, created_at, updated_at) VALUES (:publicId, :kind, :name, "
                        + ":phone, :count, :plate, :vehicleType, :company, :unit, :unitLabel, :status, :via, :passId, "
                        + ":photo, :guard, :guardName, :enteredAt, :now, :now)",
                new MapSqlParameterSource()
                        .addValue("publicId", e.publicId()).addValue("kind", e.kind())
                        .addValue("name", e.visitorName()).addValue("phone", e.visitorPhone())
                        .addValue("count", e.guestCount()).addValue("plate", e.vehiclePlate())
                        .addValue("vehicleType", e.vehicleType()).addValue("company", e.company())
                        .addValue("unit", e.unitPublicId()).addValue("unitLabel", e.unitLabel())
                        .addValue("status", e.status().name()).addValue("via", e.approvedVia())
                        .addValue("passId", e.passId()).addValue("photo", e.photoKey())
                        .addValue("guard", e.guardUserId()).addValue("guardName", e.guardName())
                        .addValue("enteredAt", e.enteredAt()).addValue("now", e.createdAt()),
                keys, new String[]{"entry_id"});
        Number key = keys.getKey();
        if (key == null) {
            throw new IllegalStateException("No id returned for the new gate entry");
        }
        return key.longValue();
    }

    public Optional<EntryRow> findEntry(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(ENTRY_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), ENTRY)
                .stream().findFirst();
    }

    /** Rows with the given statuses, newest first. */
    public List<EntryRow> entriesWithStatus(NamedParameterJdbcTemplate db, Collection<GateStatus> statuses, int limit) {
        return db.query(ENTRY_SELECT + "WHERE status IN (:statuses) ORDER BY created_at DESC, entry_id DESC LIMIT :limit",
                new MapSqlParameterSource("statuses", names(statuses)).addValue("limit", limit), ENTRY);
    }

    /** Rows created in [from, to), oldest first (the register of one day). */
    public List<EntryRow> entriesBetween(NamedParameterJdbcTemplate db, LocalDateTime from, LocalDateTime to, int limit) {
        return db.query(ENTRY_SELECT + "WHERE created_at >= :from AND created_at < :to "
                        + "ORDER BY created_at, entry_id LIMIT :limit",
                new MapSqlParameterSource("from", from).addValue("to", to).addValue("limit", limit), ENTRY);
    }

    /** Rows for some flats since a time, newest first; {@code statuses} null means any. */
    public List<EntryRow> entriesForUnits(NamedParameterJdbcTemplate db, Collection<String> unitPublicIds,
                                          Collection<GateStatus> statuses, LocalDateTime since, int limit) {
        if (unitPublicIds.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource("units", unitPublicIds)
                .addValue("since", since).addValue("limit", limit);
        String statusFilter = "";
        if (statuses != null) {
            statusFilter = "AND status IN (:statuses) ";
            params.addValue("statuses", names(statuses));
        }
        return db.query(ENTRY_SELECT + "WHERE unit_public_id IN (:units) " + statusFilter + "AND created_at >= :since "
                + "ORDER BY created_at DESC, entry_id DESC LIMIT :limit", params, ENTRY);
    }

    /**
     * Changes a row only if it is still in one of the expected statuses (so the
     * flat and the guard cannot both decide). {@code setClause} is always a
     * constant from the service, never user input.
     */
    public boolean updateEntry(NamedParameterJdbcTemplate db, long entryId, Collection<GateStatus> expected,
                               String setClause, MapSqlParameterSource params) {
        params.addValue("entryId", entryId).addValue("expected", names(expected));
        return db.update("UPDATE gate_entries SET " + setClause
                + " WHERE entry_id = :entryId AND status IN (:expected)", params) == 1;
    }

    // ---- helpers ----

    static List<String> names(Collection<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).toList();
    }

    static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }

    static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }
}

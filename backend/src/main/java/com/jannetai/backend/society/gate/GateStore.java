package com.jannetai.backend.society.gate;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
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

    /** A visitor code made by a resident. */
    public record PassRow(
            long id, String publicId, String code, String unitPublicId, String unitLabel, long createdByUserId,
            String createdByName, String guestName, String kind, int guestCount, String vehiclePlate,
            LocalDateTime validFrom, LocalDateTime validUntil, String status, LocalDateTime usedAt,
            LocalDateTime createdAt, boolean regular) {

        /** A code for one entry. */
        public PassRow(long id, String publicId, String code, String unitPublicId, String unitLabel, long createdByUserId,
                       String createdByName, String guestName, String kind, int guestCount, String vehiclePlate,
                       LocalDateTime validFrom, LocalDateTime validUntil, String status, LocalDateTime usedAt,
                       LocalDateTime createdAt) {
            this(id, publicId, code, unitPublicId, unitLabel, createdByUserId, createdByName, guestName, kind, guestCount,
                    vehiclePlate, validFrom, validUntil, status, usedAt, createdAt, false);
        }
    }

    /** A delivery the flat answered before it came: LET_IN or LEAVE_AT_GATE. */
    public record ExpectedRow(long id, String publicId, String unitPublicId, String unitLabel, String company,
                              LocalDate expectedOn, String decision, long createdByUserId, String createdByName) {
    }

    /** A resident's own vehicle. */
    public record VehicleRow(long id, String publicId, String unitPublicId, String unitLabel, String plate,
                             String vehicleType, String note, long addedByUserId, LocalDateTime createdAt) {
    }

    /** A person or vehicle the Society Admin blocked. */
    public record BlockRow(long id, String publicId, String personName, String phone, String vehiclePlate,
                           String reason, long addedByUserId, LocalDateTime createdAt) {
    }

    /** A panic button alert. */
    public record SosRow(long id, String publicId, long raisedByUserId, String raisedByName, String raisedByRole,
                         String unitLabel, String message, String status, String acknowledgedByName,
                         LocalDateTime acknowledgedAt, String resolvedByName, LocalDateTime resolvedAt,
                         String resolutionNote, LocalDateTime createdAt) {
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

    static final String PASS_SELECT = "SELECT pass_id, public_id, code, unit_public_id, unit_label, created_by_user_id, "
            + "created_by_name, guest_name, kind, guest_count, vehicle_plate, valid_from, valid_until, status, used_at, "
            + "created_at, is_regular FROM visitor_passes ";

    static final RowMapper<PassRow> PASS = (rs, i) -> new PassRow(
            rs.getLong("pass_id"), rs.getString("public_id"), rs.getString("code"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), rs.getLong("created_by_user_id"), rs.getString("created_by_name"),
            rs.getString("guest_name"), rs.getString("kind"), rs.getInt("guest_count"), rs.getString("vehicle_plate"),
            ts(rs, "valid_from"), ts(rs, "valid_until"), rs.getString("status"), ts(rs, "used_at"),
            ts(rs, "created_at"), rs.getBoolean("is_regular"));

    static final String VEHICLE_SELECT = "SELECT vehicle_id, public_id, unit_public_id, unit_label, plate, vehicle_type, "
            + "note, added_by_user_id, created_at FROM resident_vehicles ";

    static final RowMapper<VehicleRow> VEHICLE = (rs, i) -> new VehicleRow(
            rs.getLong("vehicle_id"), rs.getString("public_id"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), rs.getString("plate"), rs.getString("vehicle_type"), rs.getString("note"),
            rs.getLong("added_by_user_id"), ts(rs, "created_at"));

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

    /** One person came for several flats: their rows belong together. */
    public void linkVisit(NamedParameterJdbcTemplate db, Collection<String> publicIds, String visitId) {
        db.update("UPDATE gate_entries SET visit_id = :visit WHERE public_id IN (:ids)",
                new MapSqlParameterSource("visit", visitId).addValue("ids", publicIds));
    }

    /** The other rows of the same visit go out too. */
    public void exitVisit(NamedParameterJdbcTemplate db, long entryId, LocalDateTime now) {
        db.queryForList("SELECT visit_id FROM gate_entries WHERE entry_id = :id AND visit_id IS NOT NULL",
                new MapSqlParameterSource("id", entryId), String.class).forEach(visit ->
                db.update("UPDATE gate_entries SET status = 'LEFT', exited_at = :now, updated_at = :now "
                                + "WHERE visit_id = :visit AND status = 'INSIDE'",
                        new MapSqlParameterSource("visit", visit).addValue("now", now)));
    }

    /** Visits of one mobile number since a time, newest first. */
    public List<EntryRow> entriesWithPhone(NamedParameterJdbcTemplate db, String phone, LocalDateTime since, int limit) {
        return db.query(ENTRY_SELECT + "WHERE visitor_phone = :phone AND created_at >= :since "
                        + "ORDER BY created_at DESC, entry_id DESC LIMIT :limit",
                new MapSqlParameterSource("phone", phone).addValue("since", since).addValue("limit", limit), ENTRY);
    }

    /**
     * Flat, name or company with {@code words} in it, or a mobile or vehicle
     * number with {@code number} in it (null: numbers are not searched).
     */
    public List<EntryRow> searchEntries(NamedParameterJdbcTemplate db, String words, String number, LocalDateTime since,
                                        int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("words", like(words)).addValue("since", since)
                .addValue("limit", limit).addValue("number", number == null ? null : like(number));
        return db.query(ENTRY_SELECT + "WHERE created_at >= :since AND (unit_label LIKE :words OR visitor_name LIKE :words "
                + "OR company LIKE :words" + (number == null ? "" : " OR visitor_phone LIKE :number OR vehicle_plate LIKE :number")
                + ") ORDER BY status = 'INSIDE' DESC, created_at DESC, entry_id DESC LIMIT :limit", p, ENTRY);
    }

    /** Residents' vehicles with this in the number or the flat. */
    public List<VehicleRow> searchVehicles(NamedParameterJdbcTemplate db, String words, String number, int limit) {
        return db.query(VEHICLE_SELECT + "WHERE unit_label LIKE :words" + (number == null ? "" : " OR plate LIKE :number")
                        + " ORDER BY unit_label, plate LIMIT :limit",
                new MapSqlParameterSource("words", like(words)).addValue("number", number == null ? null : like(number))
                        .addValue("limit", limit), VEHICLE);
    }

    /** What a person typed, anywhere in the text; % and _ are ordinary signs. */
    static String like(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /** How many came in ({@code entered_at}) or went out ({@code exited_at}) in [from, to). */
    public int countBetween(NamedParameterJdbcTemplate db, boolean in, LocalDateTime from, LocalDateTime to) {
        String column = in ? "entered_at" : "exited_at";
        Integer n = db.queryForObject("SELECT COUNT(DISTINCT COALESCE(visit_id, public_id)) FROM gate_entries WHERE "
                        + column + " >= :from AND " + column + " < :to",
                new MapSqlParameterSource("from", from).addValue("to", to), Integer.class);
        return n == null ? 0 : n;
    }

    // ---- visitor codes ----

    public long insertPass(NamedParameterJdbcTemplate db, PassRow p) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update("INSERT INTO visitor_passes (public_id, code, unit_public_id, unit_label, created_by_user_id, "
                        + "created_by_name, guest_name, kind, guest_count, vehicle_plate, valid_from, valid_until, status, "
                        + "is_regular, created_at) VALUES (:publicId, :code, :unit, :unitLabel, :by, :byName, :guest, :kind, :count, "
                        + ":plate, :from, :until, 'ACTIVE', :regular, :now)",
                new MapSqlParameterSource()
                        .addValue("publicId", p.publicId()).addValue("code", p.code())
                        .addValue("unit", p.unitPublicId()).addValue("unitLabel", p.unitLabel())
                        .addValue("by", p.createdByUserId()).addValue("byName", p.createdByName())
                        .addValue("guest", p.guestName()).addValue("kind", p.kind())
                        .addValue("count", p.guestCount()).addValue("plate", p.vehiclePlate())
                        .addValue("from", p.validFrom()).addValue("until", p.validUntil())
                        .addValue("regular", p.regular()).addValue("now", p.createdAt()),
                keys, new String[]{"pass_id"});
        Number key = keys.getKey();
        if (key == null) {
            throw new IllegalStateException("No id returned for the new visitor code");
        }
        return key.longValue();
    }

    public Optional<PassRow> findPass(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(PASS_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), PASS)
                .stream().findFirst();
    }

    /** ACTIVE passes with this code (a code is reused only after the old one ends). */
    public List<PassRow> activePassesWithCode(NamedParameterJdbcTemplate db, String code) {
        return db.query(PASS_SELECT + "WHERE code = :code AND status = 'ACTIVE' ORDER BY valid_from",
                new MapSqlParameterSource("code", code), PASS);
    }

    /** Passes one person made since a time, and older ones that still work, newest first. */
    public List<PassRow> passesBy(NamedParameterJdbcTemplate db, long userId, LocalDateTime since, int limit) {
        return db.query(PASS_SELECT + "WHERE created_by_user_id = :userId "
                        + "AND (created_at >= :since OR status = 'ACTIVE') ORDER BY created_at DESC, pass_id DESC LIMIT :limit",
                new MapSqlParameterSource("userId", userId).addValue("since", since).addValue("limit", limit), PASS);
    }

    public int countActivePassesBy(NamedParameterJdbcTemplate db, long userId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM visitor_passes WHERE created_by_user_id = :userId "
                + "AND status = 'ACTIVE'", new MapSqlParameterSource("userId", userId), Integer.class);
        return n == null ? 0 : n;
    }

    /** Changes a pass only if it is still ACTIVE (so a code is used once). {@code setClause} is a service constant. */
    public boolean updateActivePass(NamedParameterJdbcTemplate db, long passId, String setClause, MapSqlParameterSource params) {
        params.addValue("passId", passId);
        return db.update("UPDATE visitor_passes SET " + setClause
                + " WHERE pass_id = :passId AND status = 'ACTIVE'", params) == 1;
    }

    // ---- expected deliveries ----

    public void insertExpected(NamedParameterJdbcTemplate db, ExpectedRow e) {
        db.update("INSERT INTO expected_deliveries (public_id, unit_public_id, unit_label, company, expected_on, decision, "
                        + "created_by_user_id, created_by_name) VALUES (:id, :unit, :label, :company, :day, :decision, :by, "
                        + ":byName)",
                new MapSqlParameterSource("id", e.publicId()).addValue("unit", e.unitPublicId())
                        .addValue("label", e.unitLabel()).addValue("company", e.company())
                        .addValue("day", e.expectedOn()).addValue("decision", e.decision())
                        .addValue("by", e.createdByUserId()).addValue("byName", e.createdByName()));
    }

    /** Not used yet and for this day or later, the next day first. */
    public List<ExpectedRow> openExpected(NamedParameterJdbcTemplate db, Collection<String> unitPublicIds, LocalDate from) {
        if (unitPublicIds.isEmpty()) {
            return List.of();
        }
        return db.query("SELECT delivery_id, public_id, unit_public_id, unit_label, company, expected_on, decision, "
                        + "created_by_user_id, created_by_name FROM expected_deliveries WHERE unit_public_id IN (:units) "
                        + "AND status = 'OPEN' AND expected_on >= :from ORDER BY expected_on, delivery_id",
                new MapSqlParameterSource("units", unitPublicIds).addValue("from", from),
                (rs, i) -> new ExpectedRow(rs.getLong("delivery_id"), rs.getString("public_id"),
                        rs.getString("unit_public_id"), rs.getString("unit_label"), rs.getString("company"),
                        rs.getObject("expected_on", LocalDate.class), rs.getString("decision"),
                        rs.getLong("created_by_user_id"), rs.getString("created_by_name")));
    }

    /** True for the one delivery that uses it. */
    public boolean useExpected(NamedParameterJdbcTemplate db, long id, LocalDateTime now) {
        return db.update("UPDATE expected_deliveries SET status = 'USED', used_at = :now "
                + "WHERE delivery_id = :id AND status = 'OPEN'", new MapSqlParameterSource("id", id).addValue("now", now)) == 1;
    }

    public boolean cancelExpected(NamedParameterJdbcTemplate db, String publicId, Collection<String> unitPublicIds) {
        return !unitPublicIds.isEmpty() && db.update("UPDATE expected_deliveries SET status = 'CANCELLED' "
                        + "WHERE public_id = :id AND status = 'OPEN' AND unit_public_id IN (:units)",
                new MapSqlParameterSource("id", publicId).addValue("units", unitPublicIds)) == 1;
    }

    // ---- residents' vehicles ----

    /** Saves a vehicle; false when the plate is already registered in this society. */
    public boolean insertVehicle(NamedParameterJdbcTemplate db, VehicleRow v) {
        try {
            db.update("INSERT INTO resident_vehicles (public_id, unit_public_id, unit_label, plate, vehicle_type, note, "
                            + "added_by_user_id, created_at) VALUES (:publicId, :unit, :unitLabel, :plate, :type, :note, "
                            + ":by, :now)",
                    new MapSqlParameterSource()
                            .addValue("publicId", v.publicId()).addValue("unit", v.unitPublicId())
                            .addValue("unitLabel", v.unitLabel()).addValue("plate", v.plate())
                            .addValue("type", v.vehicleType()).addValue("note", v.note())
                            .addValue("by", v.addedByUserId()).addValue("now", v.createdAt()));
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public Optional<VehicleRow> findVehicle(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(VEHICLE_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), VEHICLE)
                .stream().findFirst();
    }

    public Optional<VehicleRow> findVehicleByPlate(NamedParameterJdbcTemplate db, String plate) {
        return db.query(VEHICLE_SELECT + "WHERE plate = :plate", new MapSqlParameterSource("plate", plate), VEHICLE)
                .stream().findFirst();
    }

    public List<VehicleRow> vehiclesForUnits(NamedParameterJdbcTemplate db, Collection<String> unitPublicIds) {
        if (unitPublicIds.isEmpty()) {
            return List.of();
        }
        return db.query(VEHICLE_SELECT + "WHERE unit_public_id IN (:units) ORDER BY unit_label, plate",
                new MapSqlParameterSource("units", unitPublicIds), VEHICLE);
    }

    public List<VehicleRow> allVehicles(NamedParameterJdbcTemplate db, int limit) {
        return db.query(VEHICLE_SELECT + "ORDER BY unit_label, plate LIMIT :limit",
                new MapSqlParameterSource("limit", limit), VEHICLE);
    }

    public void deleteVehicle(NamedParameterJdbcTemplate db, long vehicleId) {
        db.update("DELETE FROM resident_vehicles WHERE vehicle_id = :id", new MapSqlParameterSource("id", vehicleId));
    }

    /** The latest row of this vehicle that is still inside, if any. */
    public Optional<EntryRow> insideWithPlate(NamedParameterJdbcTemplate db, String plate) {
        return db.query(ENTRY_SELECT + "WHERE vehicle_plate = :plate AND status = 'INSIDE' "
                        + "ORDER BY created_at DESC, entry_id DESC LIMIT 1",
                new MapSqlParameterSource("plate", plate), ENTRY).stream().findFirst();
    }

    // ---- block list ----

    static final RowMapper<BlockRow> BLOCK = (rs, i) -> new BlockRow(
            rs.getLong("block_id"), rs.getString("public_id"), rs.getString("person_name"), rs.getString("phone"),
            rs.getString("vehicle_plate"), rs.getString("reason"), rs.getLong("added_by_user_id"),
            ts(rs, "created_at"));

    static final String BLOCK_SELECT = "SELECT block_id, public_id, person_name, phone, vehicle_plate, reason, "
            + "added_by_user_id, created_at FROM gate_blocklist ";

    public void insertBlock(NamedParameterJdbcTemplate db, BlockRow b) {
        db.update("INSERT INTO gate_blocklist (public_id, person_name, phone, vehicle_plate, reason, added_by_user_id, "
                        + "created_at) VALUES (:publicId, :name, :phone, :plate, :reason, :by, :now)",
                new MapSqlParameterSource()
                        .addValue("publicId", b.publicId()).addValue("name", b.personName())
                        .addValue("phone", b.phone()).addValue("plate", b.vehiclePlate())
                        .addValue("reason", b.reason()).addValue("by", b.addedByUserId())
                        .addValue("now", b.createdAt()));
    }

    public List<BlockRow> activeBlocks(NamedParameterJdbcTemplate db) {
        return db.query(BLOCK_SELECT + "WHERE is_active = TRUE ORDER BY created_at DESC LIMIT 1000",
                new MapSqlParameterSource(), BLOCK);
    }

    public Optional<BlockRow> findActiveBlock(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(BLOCK_SELECT + "WHERE public_id = :id AND is_active = TRUE",
                new MapSqlParameterSource("id", publicId), BLOCK).stream().findFirst();
    }

    public void removeBlock(NamedParameterJdbcTemplate db, long blockId, LocalDateTime now) {
        db.update("UPDATE gate_blocklist SET is_active = FALSE, removed_at = :now WHERE block_id = :id",
                new MapSqlParameterSource("id", blockId).addValue("now", now));
    }

    /** An active block on this mobile number or vehicle number (either may be null). */
    public Optional<BlockRow> matchingBlock(NamedParameterJdbcTemplate db, String phone, String plate) {
        if (phone == null && plate == null) {
            return Optional.empty();
        }
        return db.query(BLOCK_SELECT + "WHERE is_active = TRUE AND ((:phone IS NOT NULL AND phone = :phone) "
                        + "OR (:plate IS NOT NULL AND vehicle_plate = :plate)) ORDER BY created_at DESC LIMIT 1",
                new MapSqlParameterSource("phone", phone).addValue("plate", plate), BLOCK).stream().findFirst();
    }

    // ---- SOS ----

    static final String SOS_SELECT = "SELECT alert_id, public_id, raised_by_user_id, raised_by_name, raised_by_role, "
            + "unit_label, message, status, acknowledged_by_name, acknowledged_at, resolved_by_name, resolved_at, "
            + "resolution_note, created_at FROM sos_alerts ";

    static final RowMapper<SosRow> SOS = (rs, i) -> new SosRow(
            rs.getLong("alert_id"), rs.getString("public_id"), rs.getLong("raised_by_user_id"),
            rs.getString("raised_by_name"), rs.getString("raised_by_role"), rs.getString("unit_label"),
            rs.getString("message"), rs.getString("status"), rs.getString("acknowledged_by_name"),
            ts(rs, "acknowledged_at"), rs.getString("resolved_by_name"), ts(rs, "resolved_at"),
            rs.getString("resolution_note"), ts(rs, "created_at"));

    public void insertSos(NamedParameterJdbcTemplate db, SosRow a) {
        db.update("INSERT INTO sos_alerts (public_id, raised_by_user_id, raised_by_name, raised_by_role, unit_label, "
                        + "message, status, created_at) VALUES (:publicId, :by, :name, :role, :unit, :message, 'OPEN', :now)",
                new MapSqlParameterSource()
                        .addValue("publicId", a.publicId()).addValue("by", a.raisedByUserId())
                        .addValue("name", a.raisedByName()).addValue("role", a.raisedByRole())
                        .addValue("unit", a.unitLabel()).addValue("message", a.message())
                        .addValue("now", a.createdAt()));
    }

    public Optional<SosRow> findSos(NamedParameterJdbcTemplate db, String publicId) {
        if (publicId == null || publicId.length() != 36) {
            return Optional.empty();
        }
        return db.query(SOS_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), SOS)
                .stream().findFirst();
    }

    /** Alerts with the given statuses, newest first. */
    public List<SosRow> sosWithStatus(NamedParameterJdbcTemplate db, Collection<String> statuses, int limit) {
        return db.query(SOS_SELECT + "WHERE status IN (:statuses) ORDER BY created_at DESC, alert_id DESC LIMIT :limit",
                new MapSqlParameterSource("statuses", statuses).addValue("limit", limit), SOS);
    }

    /** One person's alerts, newest first. */
    public List<SosRow> sosBy(NamedParameterJdbcTemplate db, long userId, int limit) {
        return db.query(SOS_SELECT + "WHERE raised_by_user_id = :userId ORDER BY created_at DESC, alert_id DESC LIMIT :limit",
                new MapSqlParameterSource("userId", userId).addValue("limit", limit), SOS);
    }

    /** Changes an alert only if it is still in one of the expected statuses. {@code setClause} is a service constant. */
    public boolean updateSos(NamedParameterJdbcTemplate db, long alertId, Collection<String> expected, String setClause,
                             MapSqlParameterSource params) {
        params.addValue("alertId", alertId).addValue("expected", expected);
        return db.update("UPDATE sos_alerts SET " + setClause + " WHERE alert_id = :alertId AND status IN (:expected)",
                params) == 1;
    }

    // ---- clean-up (GateSweep) ----

    /** WAITING rows created before the cutoff become NO_ANSWER; returns how many. */
    public int markNoAnswer(NamedParameterJdbcTemplate db, LocalDateTime cutoff, LocalDateTime now) {
        return db.update("UPDATE gate_entries SET status = 'NO_ANSWER', updated_at = :now "
                + "WHERE status = 'WAITING' AND created_at < :cutoff",
                new MapSqlParameterSource("cutoff", cutoff).addValue("now", now));
    }

    /** ACTIVE codes whose window is over become EXPIRED; returns how many. */
    public int expirePasses(NamedParameterJdbcTemplate db, LocalDateTime now) {
        return db.update("UPDATE visitor_passes SET status = 'EXPIRED' WHERE status = 'ACTIVE' AND valid_until <= :now",
                new MapSqlParameterSource("now", now));
    }

    /** Photo keys of register rows created before the cutoff (at most {@code limit}). */
    public List<String> photoKeysBefore(NamedParameterJdbcTemplate db, LocalDateTime cutoff, int limit) {
        return db.queryForList("SELECT DISTINCT photo_key FROM gate_entries WHERE created_at < :cutoff "
                        + "AND photo_key IS NOT NULL UNION SELECT photo_key FROM guard_reports WHERE created_at < :cutoff "
                        + "AND status = 'DONE' AND photo_key IS NOT NULL LIMIT :limit",
                new MapSqlParameterSource("cutoff", cutoff).addValue("limit", limit), String.class);
    }

    /** Clears a photo key once the photo is deleted. */
    public void clearPhotoKey(NamedParameterJdbcTemplate db, String photoKey) {
        db.update("UPDATE gate_entries SET photo_key = NULL WHERE photo_key = :key",
                new MapSqlParameterSource("key", photoKey));
        db.update("UPDATE guard_reports SET photo_key = NULL WHERE photo_key = :key",
                new MapSqlParameterSource("key", photoKey));
    }

    /**
     * Deletes register rows, used or ended codes and resolved SOS alerts
     * created before the cutoff, except register rows whose photo is still
     * stored (they go once the photo is deleted). Returns the register rows
     * deleted.
     */
    public int deleteBefore(NamedParameterJdbcTemplate db, LocalDateTime cutoff) {
        MapSqlParameterSource params = new MapSqlParameterSource("cutoff", cutoff);
        int entries = db.update("DELETE FROM gate_entries WHERE created_at < :cutoff AND photo_key IS NULL", params);
        db.update("DELETE FROM visitor_passes WHERE created_at < :cutoff AND status <> 'ACTIVE'", params);
        db.update("DELETE FROM expected_deliveries WHERE created_at < :cutoff", params);
        db.update("DELETE FROM guard_reports WHERE created_at < :cutoff AND status = 'DONE' AND photo_key IS NULL", params);
        db.update("DELETE FROM guard_handovers WHERE created_at < :cutoff", params);
        db.update("DELETE FROM guard_rounds WHERE started_at < :cutoff", params);
        db.update("DELETE FROM sos_alerts WHERE created_at < :cutoff AND status = 'RESOLVED'", params);
        return entries;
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

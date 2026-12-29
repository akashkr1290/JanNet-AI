package com.jannetai.backend.society.living;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** SQL for contacts, moving and amenities (society migration V9). */
@Component
public class LivingStore {

    public record ContactRow(String publicId, String name, String phone, String note) {
    }

    public record MoveRow(long id, String publicId, String unitId, String unitLabel, String direction, LocalDate moveOn,
                          String dayPart, String vehiclePlate, String note, String status, String decisionNote,
                          String decidedByName, long createdByUserId, String createdByName, LocalDateTime createdAt) {
    }

    public record AmenityRow(long id, String publicId, String name, String details, int openHour, int closeHour,
                             int slotHours, int price, int daysAhead) {
    }

    public record BookingRow(long id, String publicId, long amenityId, String amenityName, LocalDate day, int startHour,
                             int endHour, int price, String unitId, String unitLabel, long createdByUserId,
                             String createdByName) {
    }

    private static final RowMapper<ContactRow> CONTACT = (rs, i) -> new ContactRow(rs.getString("public_id"),
            rs.getString("name"), rs.getString("phone"), rs.getString("note"));

    private static final RowMapper<MoveRow> MOVE = (rs, i) -> new MoveRow(rs.getLong("move_id"), rs.getString("public_id"),
            rs.getString("unit_public_id"), rs.getString("unit_label"), rs.getString("direction"), day(rs, "move_on"),
            rs.getString("day_part"), rs.getString("vehicle_plate"), rs.getString("note"), rs.getString("status"),
            rs.getString("decision_note"), rs.getString("decided_by_name"), rs.getLong("created_by_user_id"),
            rs.getString("created_by_name"), ts(rs, "created_at"));
    private static final String MOVE_SELECT = "SELECT move_id, public_id, unit_public_id, unit_label, direction, move_on, "
            + "day_part, vehicle_plate, note, status, decision_note, decided_by_name, created_by_user_id, "
            + "created_by_name, created_at FROM move_requests ";

    private static final RowMapper<AmenityRow> AMENITY = (rs, i) -> new AmenityRow(rs.getLong("amenity_id"),
            rs.getString("public_id"), rs.getString("name"), rs.getString("details"), rs.getInt("open_hour"),
            rs.getInt("close_hour"), rs.getInt("slot_hours"), rs.getInt("price"), rs.getInt("days_ahead"));
    private static final String AMENITY_SELECT = "SELECT amenity_id, public_id, name, details, open_hour, close_hour, "
            + "slot_hours, price, days_ahead FROM amenities WHERE is_active = TRUE ";

    private static final RowMapper<BookingRow> BOOKING = (rs, i) -> new BookingRow(rs.getLong("booking_id"),
            rs.getString("public_id"), rs.getLong("amenity_id"), rs.getString("amenity_name"), day(rs, "booked_on"),
            rs.getInt("start_hour"), rs.getInt("end_hour"), rs.getInt("price"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), rs.getLong("created_by_user_id"), rs.getString("created_by_name"));
    private static final String BOOKING_SELECT = "SELECT b.booking_id, b.public_id, b.amenity_id, a.name AS amenity_name, "
            + "b.booked_on, b.start_hour, b.end_hour, b.price, b.unit_public_id, b.unit_label, b.created_by_user_id, "
            + "b.created_by_name FROM amenity_bookings b JOIN amenities a ON a.amenity_id = b.amenity_id "
            + "WHERE b.status = 'BOOKED' ";

    // ----- contacts -----

    public List<ContactRow> contacts(NamedParameterJdbcTemplate db) {
        return db.query("SELECT public_id, name, phone, note FROM society_contacts ORDER BY contact_id LIMIT 100",
                new MapSqlParameterSource(), CONTACT);
    }

    public void insertContact(NamedParameterJdbcTemplate db, ContactRow c) {
        db.update("INSERT INTO society_contacts (public_id, name, phone, note) VALUES (:id, :name, :phone, :note)",
                new MapSqlParameterSource("id", c.publicId()).addValue("name", c.name()).addValue("phone", c.phone())
                        .addValue("note", c.note()));
    }

    public boolean deleteContact(NamedParameterJdbcTemplate db, String publicId) {
        return db.update("DELETE FROM society_contacts WHERE public_id = :id",
                new MapSqlParameterSource("id", publicId)) == 1;
    }

    // ----- moving in or out -----

    public void insertMove(NamedParameterJdbcTemplate db, MoveRow m) {
        db.update("INSERT INTO move_requests (public_id, unit_public_id, unit_label, direction, move_on, day_part, "
                        + "vehicle_plate, note, created_by_user_id, created_by_name, created_at) VALUES (:id, :unit, "
                        + ":label, :direction, :day, :part, :plate, :note, :by, :byName, :now)",
                new MapSqlParameterSource("id", m.publicId()).addValue("unit", m.unitId()).addValue("label", m.unitLabel())
                        .addValue("direction", m.direction()).addValue("day", m.moveOn()).addValue("part", m.dayPart())
                        .addValue("plate", m.vehiclePlate()).addValue("note", m.note())
                        .addValue("by", m.createdByUserId()).addValue("byName", m.createdByName())
                        .addValue("now", m.createdAt()));
    }

    public Optional<MoveRow> move(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(MOVE_SELECT + "WHERE public_id = :id", new MapSqlParameterSource("id", publicId), MOVE)
                .stream().findFirst();
    }

    public List<MoveRow> movesBy(NamedParameterJdbcTemplate db, long userId) {
        return db.query(MOVE_SELECT + "WHERE created_by_user_id = :by ORDER BY created_at DESC, move_id DESC LIMIT 20",
                new MapSqlParameterSource("by", userId), MOVE);
    }

    /** For the Society Admin: waiting ones and everything from {@code from} on, the next day first. */
    public List<MoveRow> movesFrom(NamedParameterJdbcTemplate db, LocalDate from) {
        return db.query(MOVE_SELECT + "WHERE status <> 'CANCELLED' AND (status = 'WAITING' OR move_on >= :from) "
                + "ORDER BY status <> 'WAITING', move_on, move_id LIMIT 200", new MapSqlParameterSource("from", from), MOVE);
    }

    public List<MoveRow> approvedMovesOn(NamedParameterJdbcTemplate db, LocalDate day) {
        return db.query(MOVE_SELECT + "WHERE status = 'APPROVED' AND move_on = :day ORDER BY move_id",
                new MapSqlParameterSource("day", day), MOVE);
    }

    /** Changes a request only while it still has one of the expected statuses. */
    public boolean decideMove(NamedParameterJdbcTemplate db, long id, Collection<String> expected, String status,
                              String note, String byName, LocalDateTime now) {
        return db.update("UPDATE move_requests SET status = :status, decision_note = :note, decided_by_name = :by, "
                        + "decided_at = :now WHERE move_id = :id AND status IN (:expected)",
                new MapSqlParameterSource("id", id).addValue("expected", expected).addValue("status", status)
                        .addValue("note", note).addValue("by", byName).addValue("now", now)) == 1;
    }

    // ----- amenities -----

    public List<AmenityRow> amenities(NamedParameterJdbcTemplate db) {
        return db.query(AMENITY_SELECT + "ORDER BY name, amenity_id LIMIT 50", new MapSqlParameterSource(), AMENITY);
    }

    public Optional<AmenityRow> amenity(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(AMENITY_SELECT + "AND public_id = :id", new MapSqlParameterSource("id", publicId), AMENITY)
                .stream().findFirst();
    }

    public void insertAmenity(NamedParameterJdbcTemplate db, AmenityRow a) {
        db.update("INSERT INTO amenities (public_id, name, details, open_hour, close_hour, slot_hours, price, days_ahead) "
                        + "VALUES (:id, :name, :details, :open, :close, :slot, :price, :ahead)",
                new MapSqlParameterSource("id", a.publicId()).addValue("name", a.name()).addValue("details", a.details())
                        .addValue("open", a.openHour()).addValue("close", a.closeHour()).addValue("slot", a.slotHours())
                        .addValue("price", a.price()).addValue("ahead", a.daysAhead()));
    }

    public void removeAmenity(NamedParameterJdbcTemplate db, long id) {
        db.update("UPDATE amenities SET is_active = FALSE WHERE amenity_id = :id", new MapSqlParameterSource("id", id));
    }

    /** Saves a booking; false when somebody else has this slot. */
    public boolean insertBooking(NamedParameterJdbcTemplate db, BookingRow b) {
        try {
            db.update("INSERT INTO amenity_bookings (public_id, amenity_id, booked_on, start_hour, end_hour, price, "
                            + "unit_public_id, unit_label, created_by_user_id, created_by_name) VALUES (:id, :amenity, "
                            + ":day, :start, :end, :price, :unit, :label, :by, :byName)",
                    new MapSqlParameterSource("id", b.publicId()).addValue("amenity", b.amenityId())
                            .addValue("day", b.day()).addValue("start", b.startHour()).addValue("end", b.endHour())
                            .addValue("price", b.price()).addValue("unit", b.unitId()).addValue("label", b.unitLabel())
                            .addValue("by", b.createdByUserId()).addValue("byName", b.createdByName()));
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public List<BookingRow> bookingsOn(NamedParameterJdbcTemplate db, long amenityId, LocalDate day) {
        return db.query(BOOKING_SELECT + "AND b.amenity_id = :amenity AND b.booked_on = :day ORDER BY b.start_hour",
                new MapSqlParameterSource("amenity", amenityId).addValue("day", day), BOOKING);
    }

    public Optional<BookingRow> booking(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(BOOKING_SELECT + "AND b.public_id = :id", new MapSqlParameterSource("id", publicId), BOOKING)
                .stream().findFirst();
    }

    /** From a day on; units null = every flat. */
    public List<BookingRow> bookingsFrom(NamedParameterJdbcTemplate db, Collection<String> units, LocalDate from) {
        if (units != null && units.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource p = new MapSqlParameterSource("from", from).addValue("units", units);
        return db.query(BOOKING_SELECT + "AND b.booked_on >= :from " + (units == null ? "" : "AND b.unit_public_id IN (:units) ")
                + "ORDER BY b.booked_on, b.start_hour, a.name LIMIT 300", p, BOOKING);
    }

    public boolean cancelBooking(NamedParameterJdbcTemplate db, long id) {
        return db.update("UPDATE amenity_bookings SET status = 'CANCELLED' WHERE booking_id = :id AND status = 'BOOKED'",
                new MapSqlParameterSource("id", id)) == 1;
    }

    private static LocalDate day(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDate.class);
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}

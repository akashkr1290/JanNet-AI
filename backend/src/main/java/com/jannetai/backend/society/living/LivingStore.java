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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** SQL for contacts, moving and amenities (society migrations V9 and V11). */
@Component
public class LivingStore {

    public record ContactRow(String publicId, String name, String phone, String note) {
    }

    public record MoveRow(long id, String publicId, String unitId, String unitLabel, String direction, LocalDate moveOn,
                          String dayPart, String vehiclePlate, String note, String status, String decisionNote,
                          String decidedByName, long createdByUserId, String createdByName, LocalDateTime createdAt) {
    }

    public record AmenityRow(long id, String publicId, String name, String kind, String details, boolean bookable,
                             int openHour, int closeHour, int slotHours, int places, Integer maxPeople, int price,
                             int deposit, int daysAhead, boolean needsApproval, Integer monthLimit, boolean noDues,
                             String photoKey) {
    }

    public record ClosureRow(long id, String publicId, long amenityId, LocalDate fromDay, LocalDate toDay, String reason) {
        public boolean on(LocalDate day) {
            return !day.isBefore(fromDay) && !day.isAfter(toDay);
        }
    }

    /** status: WAITING, BOOKED, REFUSED or CANCELLED. */
    public record BookingRow(long id, String publicId, long amenityId, String amenityName, LocalDate day, int startHour,
                             int endHour, int placeNo, int price, int deposit, Integer guests, String note, String status,
                             String decisionNote, String unitId, String unitLabel, long createdByUserId,
                             String createdByName, LocalDate paidOn) {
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

    /** The money side of a booking. incomeId: the price in the income of the society. */
    public record BookingMoneyRow(long id, String publicId, String amenityName, LocalDate day, int startHour, int endHour,
                                  String unitLabel, long createdByUserId, int price, int deposit, boolean cancelled,
                                  LocalDate paidOn, String paidMethod, String incomeId, LocalDate settledOn) {
    }

    private static final String BOOKING_MONEY = "SELECT b.booking_id, b.public_id, a.name AS amenity_name, b.booked_on, "
            + "b.start_hour, b.end_hour, b.unit_label, b.created_by_user_id, b.price, b.deposit, b.status, b.paid_on, "
            + "b.paid_method, b.income_public_id, b.settled_on FROM amenity_bookings b "
            + "JOIN amenities a ON a.amenity_id = b.amenity_id ";
    private static final RowMapper<BookingMoneyRow> MONEY = (rs, i) -> new BookingMoneyRow(rs.getLong("booking_id"),
            rs.getString("public_id"), rs.getString("amenity_name"), day(rs, "booked_on"), rs.getInt("start_hour"),
            rs.getInt("end_hour"), rs.getString("unit_label"), rs.getLong("created_by_user_id"), rs.getInt("price"),
            rs.getInt("deposit"), !"BOOKED".equals(rs.getString("status")), day(rs, "paid_on"), rs.getString("paid_method"),
            rs.getString("income_public_id"), day(rs, "settled_on"));

    private static final RowMapper<AmenityRow> AMENITY = (rs, i) -> new AmenityRow(rs.getLong("amenity_id"),
            rs.getString("public_id"), rs.getString("name"), rs.getString("kind"), rs.getString("details"),
            rs.getBoolean("bookable"), rs.getInt("open_hour"), rs.getInt("close_hour"), rs.getInt("slot_hours"),
            rs.getInt("places"), whole(rs, "max_people"), rs.getInt("price"), rs.getInt("deposit"),
            rs.getInt("days_ahead"), rs.getBoolean("needs_approval"), whole(rs, "month_limit"),
            rs.getBoolean("no_dues"), rs.getString("photo_key"));
    private static final String AMENITY_SELECT = "SELECT amenity_id, public_id, name, kind, details, bookable, open_hour, "
            + "close_hour, slot_hours, places, max_people, price, deposit, days_ahead, needs_approval, month_limit, "
            + "no_dues, photo_key FROM amenities WHERE is_active = TRUE ";

    private static final RowMapper<BookingRow> BOOKING = (rs, i) -> new BookingRow(rs.getLong("booking_id"),
            rs.getString("public_id"), rs.getLong("amenity_id"), rs.getString("amenity_name"), day(rs, "booked_on"),
            rs.getInt("start_hour"), rs.getInt("end_hour"), rs.getInt("place_no"), rs.getInt("price"),
            rs.getInt("deposit"), whole(rs, "guests"), rs.getString("note"), rs.getString("status"),
            rs.getString("decision_note"), rs.getString("unit_public_id"), rs.getString("unit_label"),
            rs.getLong("created_by_user_id"), rs.getString("created_by_name"), day(rs, "paid_on"));
    private static final String BOOKING_SELECT = "SELECT b.booking_id, b.public_id, b.amenity_id, a.name AS amenity_name, "
            + "b.booked_on, b.start_hour, b.end_hour, b.place_no, b.price, b.deposit, b.guests, b.note, b.status, "
            + "b.decision_note, b.unit_public_id, b.unit_label, b.created_by_user_id, b.created_by_name, b.paid_on "
            + "FROM amenity_bookings b JOIN amenities a ON a.amenity_id = b.amenity_id "
            + "WHERE b.status IN ('WAITING', 'BOOKED') ";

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
        db.update("INSERT INTO amenities (public_id, name, kind, details, bookable, open_hour, close_hour, slot_hours, "
                        + "places, max_people, price, deposit, days_ahead, needs_approval, month_limit, no_dues) VALUES "
                        + "(:id, :name, :kind, :details, :bookable, :open, :close, :slot, :places, :people, :price, "
                        + ":deposit, :ahead, :approval, :limit, :noDues)", params(a));
    }

    public void updateAmenity(NamedParameterJdbcTemplate db, AmenityRow a) {
        db.update("UPDATE amenities SET name = :name, kind = :kind, details = :details, bookable = :bookable, "
                + "open_hour = :open, close_hour = :close, slot_hours = :slot, places = :places, max_people = :people, "
                + "price = :price, deposit = :deposit, days_ahead = :ahead, needs_approval = :approval, "
                + "month_limit = :limit, no_dues = :noDues WHERE public_id = :id", params(a));
    }

    private static MapSqlParameterSource params(AmenityRow a) {
        return new MapSqlParameterSource("id", a.publicId()).addValue("name", a.name()).addValue("kind", a.kind())
                .addValue("details", a.details()).addValue("bookable", a.bookable()).addValue("open", a.openHour())
                .addValue("close", a.closeHour()).addValue("slot", a.slotHours()).addValue("places", a.places())
                .addValue("people", a.maxPeople()).addValue("price", a.price()).addValue("deposit", a.deposit())
                .addValue("ahead", a.daysAhead()).addValue("approval", a.needsApproval())
                .addValue("limit", a.monthLimit()).addValue("noDues", a.noDues());
    }

    public void setPhoto(NamedParameterJdbcTemplate db, long id, String photoKey) {
        db.update("UPDATE amenities SET photo_key = :key WHERE amenity_id = :id",
                new MapSqlParameterSource("id", id).addValue("key", photoKey));
    }

    /** One booking after the other for this facility, until the transaction ends. */
    public void lockAmenity(NamedParameterJdbcTemplate db, long id) {
        db.queryForObject("SELECT amenity_id FROM amenities WHERE amenity_id = :id FOR UPDATE",
                new MapSqlParameterSource("id", id), Long.class);
    }

    // ----- closed days -----

    /** Closures that are not over; amenityId null = of every facility. */
    public List<ClosureRow> closures(NamedParameterJdbcTemplate db, Long amenityId, LocalDate from) {
        return db.query("SELECT closure_id, public_id, amenity_id, from_day, to_day, reason FROM amenity_closures "
                        + "WHERE to_day >= :from " + (amenityId == null ? "" : "AND amenity_id = :amenity ")
                        + "ORDER BY from_day, closure_id LIMIT 200",
                new MapSqlParameterSource("from", from).addValue("amenity", amenityId),
                (rs, i) -> new ClosureRow(rs.getLong("closure_id"), rs.getString("public_id"), rs.getLong("amenity_id"),
                        day(rs, "from_day"), day(rs, "to_day"), rs.getString("reason")));
    }

    public void insertClosure(NamedParameterJdbcTemplate db, ClosureRow c, long userId) {
        db.update("INSERT INTO amenity_closures (public_id, amenity_id, from_day, to_day, reason, created_by_user_id) "
                        + "VALUES (:id, :amenity, :from, :to, :reason, :by)",
                new MapSqlParameterSource("id", c.publicId()).addValue("amenity", c.amenityId())
                        .addValue("from", c.fromDay()).addValue("to", c.toDay()).addValue("reason", c.reason())
                        .addValue("by", userId));
    }

    public boolean deleteClosure(NamedParameterJdbcTemplate db, long amenityId, String publicId) {
        return db.update("DELETE FROM amenity_closures WHERE public_id = :id AND amenity_id = :amenity",
                new MapSqlParameterSource("id", publicId).addValue("amenity", amenityId)) == 1;
    }

    /** Sent bills of a flat that were due before today and are not paid. */
    public Set<String> flatsWithLateBills(NamedParameterJdbcTemplate db, LocalDate today) {
        return new HashSet<>(db.queryForList("SELECT DISTINCT unit_public_id FROM bills WHERE status = 'DUE' "
                + "AND due_on < :today", new MapSqlParameterSource("today", today), String.class));
    }

    public void removeAmenity(NamedParameterJdbcTemplate db, long id) {
        db.update("UPDATE amenities SET is_active = FALSE WHERE amenity_id = :id", new MapSqlParameterSource("id", id));
    }

    /** Saves a booking; false when somebody else has this slot. */
    public boolean insertBooking(NamedParameterJdbcTemplate db, BookingRow b) {
        try {
            db.update("INSERT INTO amenity_bookings (public_id, amenity_id, booked_on, start_hour, end_hour, place_no, "
                            + "price, deposit, guests, note, status, unit_public_id, unit_label, created_by_user_id, "
                            + "created_by_name) VALUES (:id, :amenity, :day, :start, :end, :place, :price, :deposit, "
                            + ":guests, :note, :status, :unit, :label, :by, :byName)",
                    new MapSqlParameterSource("id", b.publicId()).addValue("amenity", b.amenityId())
                            .addValue("day", b.day()).addValue("start", b.startHour()).addValue("end", b.endHour())
                            .addValue("place", b.placeNo()).addValue("price", b.price()).addValue("deposit", b.deposit())
                            .addValue("guests", b.guests()).addValue("note", b.note()).addValue("status", b.status())
                            .addValue("unit", b.unitId()).addValue("label", b.unitLabel())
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
        return db.update("UPDATE amenity_bookings SET status = 'CANCELLED' WHERE booking_id = :id "
                + "AND status IN ('WAITING', 'BOOKED')", new MapSqlParameterSource("id", id)) == 1;
    }

    /** Bookings with a price or a deposit that are not settled, since a day; newest day last. */
    public List<BookingMoneyRow> bookingMoney(NamedParameterJdbcTemplate db, LocalDate since) {
        return db.query(BOOKING_MONEY + "WHERE b.settled_on IS NULL AND b.price + b.deposit > 0 AND (b.status = 'BOOKED' "
                        + "OR (b.status = 'CANCELLED' AND b.paid_on IS NOT NULL)) AND (b.booked_on >= :since "
                        + "OR b.paid_on IS NOT NULL) ORDER BY b.booked_on, b.start_hour LIMIT 500",
                new MapSqlParameterSource("since", since), MONEY);
    }

    /** One booking (approved or cancelled), locked until the transaction ends. */
    public Optional<BookingMoneyRow> bookingMoney(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(BOOKING_MONEY + "WHERE b.public_id = :id AND b.status IN ('BOOKED', 'CANCELLED') FOR UPDATE",
                new MapSqlParameterSource("id", publicId), MONEY).stream().findFirst();
    }

    /** day null: not paid after all. */
    public void bookingPaid(NamedParameterJdbcTemplate db, long id, LocalDate day, String method, String incomeId) {
        db.update("UPDATE amenity_bookings SET paid_on = :day, paid_method = :method, income_public_id = :income "
                        + "WHERE booking_id = :id",
                new MapSqlParameterSource("id", id).addValue("day", day).addValue("method", method)
                        .addValue("income", incomeId));
    }

    public void bookingSettled(NamedParameterJdbcTemplate db, long id, LocalDate day, int kept) {
        db.update("UPDATE amenity_bookings SET settled_on = :day, kept = :kept WHERE booking_id = :id",
                new MapSqlParameterSource("id", id).addValue("day", day).addValue("kept", kept));
    }

    /** The Society Admin's answer to a waiting booking; false when it is not waiting any more. */
    public boolean decideBooking(NamedParameterJdbcTemplate db, long id, boolean approve, String note, String byName) {
        return db.update("UPDATE amenity_bookings SET status = :status, decision_note = :note, decided_by_name = :by "
                        + "WHERE booking_id = :id AND status = 'WAITING'",
                new MapSqlParameterSource("id", id).addValue("status", approve ? "BOOKED" : "REFUSED")
                        .addValue("note", note).addValue("by", byName)) == 1;
    }

    private static Integer whole(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static LocalDate day(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDate.class);
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}

package com.jannetai.backend.society.workforce;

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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** SQL for staff duty, worker locations, daily help and the society settings (society migration V4). */
@Component
public class WorkforceStore {

    public record DutyRow(long id, String publicId, long userId, String membershipId, String personName, String role,
                          LocalDateTime startedAt, String startedVia, String startedByName,
                          LocalDateTime endedAt, String endedVia, String endedByName) {
    }

    public record LocationRow(long dutyId, long userId, double latitude, double longitude, Integer accuracyM,
                              LocalDateTime recordedAt) {
    }

    public record HelperRow(long id, String publicId, String name, String phone, String kind, String gateCode,
                            String status, long addedByUserId, LocalDateTime createdAt) {
    }

    public record HelperUnitRow(long helperId, String unitId, String unitLabel, boolean alertsOn, Integer dayRate) {

        public HelperUnitRow(long helperId, String unitId, String unitLabel, boolean alertsOn) {
            this(helperId, unitId, unitLabel, alertsOn, null);
        }
    }

    public record VisitRow(long id, long helperId, LocalDateTime inAt, String inByName, LocalDateTime outAt,
                           String outByName) {
    }

    private static final RowMapper<DutyRow> DUTY = (rs, i) -> new DutyRow(rs.getLong("duty_id"), rs.getString("public_id"),
            rs.getLong("user_id"), rs.getString("membership_public_id"), rs.getString("person_name"), rs.getString("role"),
            ts(rs, "started_at"), rs.getString("started_via"), rs.getString("started_by_name"), ts(rs, "ended_at"),
            rs.getString("ended_via"), rs.getString("ended_by_name"));
    private static final String DUTY_SELECT = "SELECT duty_id, public_id, user_id, membership_public_id, person_name, role, "
            + "started_at, started_via, started_by_name, ended_at, ended_via, ended_by_name FROM staff_duty ";

    private static final RowMapper<LocationRow> LOCATION = (rs, i) -> new LocationRow(rs.getLong("duty_id"),
            rs.getLong("user_id"), rs.getDouble("latitude"), rs.getDouble("longitude"),
            (Integer) rs.getObject("accuracy_m", Integer.class), ts(rs, "recorded_at"));

    private static final RowMapper<HelperRow> HELPER = (rs, i) -> new HelperRow(rs.getLong("helper_id"),
            rs.getString("public_id"), rs.getString("name"), rs.getString("phone"), rs.getString("kind"),
            rs.getString("gate_code"), rs.getString("status"), rs.getLong("added_by_user_id"), ts(rs, "created_at"));
    private static final String HELPER_SELECT = "SELECT h.helper_id, h.public_id, h.name, h.phone, h.kind, h.gate_code, "
            + "h.status, h.added_by_user_id, h.created_at FROM daily_helpers h ";

    private static final RowMapper<VisitRow> VISIT = (rs, i) -> new VisitRow(rs.getLong("visit_id"), rs.getLong("helper_id"),
            ts(rs, "in_at"), rs.getString("in_by_name"), ts(rs, "out_at"), rs.getString("out_by_name"));
    private static final String VISIT_SELECT = "SELECT visit_id, helper_id, in_at, in_by_name, out_at, out_by_name "
            + "FROM daily_helper_visits ";

    // ----- ratings and gate passes (V8) -----

    public record RatingRow(double average, int count, Integer mine) {
    }

    public record GatePassRow(long id, String publicId, long helperId, String unitId, String unitLabel, String items,
                              LocalDate validOn, String createdByName) {
    }

    public void rate(NamedParameterJdbcTemplate db, long helperId, long userId, int stars) {
        db.update("INSERT INTO helper_ratings (helper_id, user_id, stars) VALUES (:h, :u, :s) "
                        + "ON DUPLICATE KEY UPDATE stars = VALUES(stars)",
                new MapSqlParameterSource("h", helperId).addValue("u", userId).addValue("s", stars));
    }

    public Map<Long, RatingRow> ratings(NamedParameterJdbcTemplate db, Collection<Long> helperIds, long userId) {
        Map<Long, RatingRow> out = new HashMap<>();
        if (!helperIds.isEmpty()) {
            db.query("SELECT helper_id, AVG(stars) AS average, COUNT(*) AS votes, "
                            + "MAX(CASE WHEN user_id = :u THEN stars END) AS mine FROM helper_ratings "
                            + "WHERE helper_id IN (:ids) GROUP BY helper_id",
                    new MapSqlParameterSource("ids", helperIds).addValue("u", userId),
                    (ResultSet rs) -> {
                        out.put(rs.getLong("helper_id"), new RatingRow(rs.getDouble("average"), rs.getInt("votes"),
                                rs.getObject("mine", Integer.class)));
                    });
        }
        return out;
    }

    public void insertGatePass(NamedParameterJdbcTemplate db, GatePassRow p, long userId) {
        db.update("INSERT INTO gate_passes (public_id, helper_id, unit_public_id, unit_label, items, valid_on, "
                        + "created_by_user_id, created_by_name) VALUES (:p, :h, :unit, :label, :items, :day, :u, :n)",
                new MapSqlParameterSource("p", p.publicId()).addValue("h", p.helperId()).addValue("unit", p.unitId())
                        .addValue("label", p.unitLabel()).addValue("items", p.items()).addValue("day", p.validOn())
                        .addValue("u", userId).addValue("n", p.createdByName()));
    }

    /** Open passes of these helpers from the given day on, soonest first. */
    public List<GatePassRow> openGatePasses(NamedParameterJdbcTemplate db, Collection<Long> helperIds, LocalDate from) {
        if (helperIds.isEmpty()) {
            return List.of();
        }
        return db.query("SELECT pass_id, public_id, helper_id, unit_public_id, unit_label, items, valid_on, created_by_name "
                        + "FROM gate_passes WHERE helper_id IN (:ids) AND status = 'OPEN' AND valid_on >= :from "
                        + "ORDER BY valid_on, pass_id",
                new MapSqlParameterSource("ids", helperIds).addValue("from", from),
                (rs, i) -> new GatePassRow(rs.getLong("pass_id"), rs.getString("public_id"), rs.getLong("helper_id"),
                        rs.getString("unit_public_id"), rs.getString("unit_label"), rs.getString("items"),
                        rs.getObject("valid_on", LocalDate.class), rs.getString("created_by_name")));
    }

    /** False when it is not an open pass of these units. */
    public boolean cancelGatePass(NamedParameterJdbcTemplate db, String publicId, Collection<String> units) {
        return !units.isEmpty() && db.update("UPDATE gate_passes SET status = 'CANCELLED' "
                        + "WHERE public_id = :p AND unit_public_id IN (:units) AND status = 'OPEN'",
                new MapSqlParameterSource("p", publicId).addValue("units", units)) == 1;
    }

    /** The helper left: the passes of that day are used up. */
    public int useGatePasses(NamedParameterJdbcTemplate db, long helperId, LocalDate day, LocalDateTime at, String guard) {
        return db.update("UPDATE gate_passes SET status = 'USED', used_at = :at, used_by_name = :g "
                        + "WHERE helper_id = :h AND valid_on = :day AND status = 'OPEN'",
                new MapSqlParameterSource("h", helperId).addValue("day", day).addValue("at", at).addValue("g", guard));
    }

    // ----- settings -----

    public Optional<String> setting(NamedParameterJdbcTemplate db, String key) {
        return db.query("SELECT setting_value FROM society_settings WHERE setting_key = :k",
                new MapSqlParameterSource("k", key), (rs, i) -> rs.getString(1)).stream().findFirst();
    }

    public void putSetting(NamedParameterJdbcTemplate db, String key, String value, long userId) {
        db.update("INSERT INTO society_settings (setting_key, setting_value, updated_by_user_id) VALUES (:k, :v, :u) "
                        + "ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value), updated_by_user_id = VALUES(updated_by_user_id)",
                new MapSqlParameterSource("k", key).addValue("v", value).addValue("u", userId));
    }

    // ----- duty -----

    public Optional<DutyRow> openDuty(NamedParameterJdbcTemplate db, long userId) {
        return db.query(DUTY_SELECT + "WHERE user_id = :u AND ended_at IS NULL ORDER BY started_at DESC LIMIT 1",
                new MapSqlParameterSource("u", userId), DUTY).stream().findFirst();
    }

    public List<DutyRow> openDuties(NamedParameterJdbcTemplate db) {
        return db.query(DUTY_SELECT + "WHERE ended_at IS NULL ORDER BY started_at", new MapSqlParameterSource(), DUTY);
    }

    public void insertDuty(NamedParameterJdbcTemplate db, DutyRow d) {
        db.update("INSERT INTO staff_duty (public_id, user_id, membership_public_id, person_name, role, started_at, "
                        + "started_via, started_by_name) VALUES (:p, :u, :m, :n, :r, :at, :via, :by)",
                new MapSqlParameterSource("p", d.publicId()).addValue("u", d.userId()).addValue("m", d.membershipId())
                        .addValue("n", d.personName()).addValue("r", d.role()).addValue("at", d.startedAt())
                        .addValue("via", d.startedVia()).addValue("by", d.startedByName()));
    }

    /** Ends an open duty; false when it was already ended (someone else was faster). */
    public boolean endDuty(NamedParameterJdbcTemplate db, long dutyId, LocalDateTime at, String via, String byName) {
        return db.update("UPDATE staff_duty SET ended_at = GREATEST(:at, started_at), ended_via = :via, ended_by_name = :by "
                        + "WHERE duty_id = :id AND ended_at IS NULL",
                new MapSqlParameterSource("id", dutyId).addValue("at", at).addValue("via", via).addValue("by", byName)) == 1;
    }

    /** Duties of one person that overlap [from, to). */
    public List<DutyRow> dutiesBetween(NamedParameterJdbcTemplate db, long userId, LocalDateTime from, LocalDateTime to) {
        return db.query(DUTY_SELECT + "WHERE user_id = :u AND started_at < :to AND (ended_at IS NULL OR ended_at >= :from) "
                        + "ORDER BY started_at DESC LIMIT 500",
                new MapSqlParameterSource("u", userId).addValue("from", from).addValue("to", to), DUTY);
    }

    /** Housekeeping: duties still open after the limit are ended (AUTO, at the limit). */
    public int endStaleDuties(NamedParameterJdbcTemplate db, LocalDateTime startedBefore, int hours) {
        return db.update("UPDATE staff_duty SET ended_at = DATE_ADD(started_at, INTERVAL " + hours + " HOUR), "
                        + "ended_via = 'AUTO', ended_by_name = 'MyNivjan' WHERE ended_at IS NULL AND started_at < :before",
                new MapSqlParameterSource("before", startedBefore));
    }

    public int deleteDutiesBefore(NamedParameterJdbcTemplate db, LocalDateTime before) {
        return db.update("DELETE FROM staff_duty WHERE ended_at IS NOT NULL AND ended_at < :before LIMIT 5000",
                new MapSqlParameterSource("before", before));
    }

    // ----- locations -----

    public Optional<LocationRow> lastLocation(NamedParameterJdbcTemplate db, long userId) {
        return db.query("SELECT duty_id, user_id, latitude, longitude, accuracy_m, recorded_at FROM staff_locations "
                        + "WHERE user_id = :u ORDER BY recorded_at DESC LIMIT 1",
                new MapSqlParameterSource("u", userId), LOCATION).stream().findFirst();
    }

    public void insertLocation(NamedParameterJdbcTemplate db, LocationRow l) {
        db.update("INSERT INTO staff_locations (duty_id, user_id, latitude, longitude, accuracy_m, recorded_at) "
                        + "VALUES (:d, :u, :lat, :lng, :acc, :at)",
                new MapSqlParameterSource("d", l.dutyId()).addValue("u", l.userId()).addValue("lat", l.latitude())
                        .addValue("lng", l.longitude()).addValue("acc", l.accuracyM()).addValue("at", l.recordedAt()));
    }

    /** The newest point per person among points of open duties. */
    public Map<Long, LocationRow> latestOnDuty(NamedParameterJdbcTemplate db) {
        Map<Long, LocationRow> latest = new LinkedHashMap<>();
        db.query("SELECT l.duty_id, l.user_id, l.latitude, l.longitude, l.accuracy_m, l.recorded_at "
                        + "FROM staff_locations l JOIN staff_duty d ON d.duty_id = l.duty_id "
                        + "WHERE d.ended_at IS NULL ORDER BY l.recorded_at DESC LIMIT 5000",
                new MapSqlParameterSource(), LOCATION)
                .forEach(l -> latest.putIfAbsent(l.userId(), l));
        return latest;
    }

    public int deleteLocationsBefore(NamedParameterJdbcTemplate db, LocalDateTime before) {
        return db.update("DELETE FROM staff_locations WHERE recorded_at < :before LIMIT 20000",
                new MapSqlParameterSource("before", before));
    }

    /** Points of a duty that just ended are not needed any more. */
    public int deleteLocationsOfDuty(NamedParameterJdbcTemplate db, long dutyId) {
        return db.update("DELETE FROM staff_locations WHERE duty_id = :d", new MapSqlParameterSource("d", dutyId));
    }

    // ----- daily help -----

    public long insertHelper(NamedParameterJdbcTemplate db, HelperRow h) {
        KeyHolder key = new GeneratedKeyHolder();
        db.update("INSERT INTO daily_helpers (public_id, name, phone, kind, gate_code, status, added_by_user_id) "
                        + "VALUES (:p, :n, :ph, :k, :c, :s, :by)",
                new MapSqlParameterSource("p", h.publicId()).addValue("n", h.name()).addValue("ph", h.phone())
                        .addValue("k", h.kind()).addValue("c", h.gateCode()).addValue("s", h.status())
                        .addValue("by", h.addedByUserId()), key, new String[]{"helper_id"});
        return key.getKey().longValue();
    }

    public Optional<HelperRow> helperByPhone(NamedParameterJdbcTemplate db, String phone) {
        return db.query(HELPER_SELECT + "WHERE h.phone = :ph", new MapSqlParameterSource("ph", phone), HELPER)
                .stream().findFirst();
    }

    public Optional<HelperRow> helper(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(HELPER_SELECT + "WHERE h.public_id = :p", new MapSqlParameterSource("p", publicId), HELPER)
                .stream().findFirst();
    }

    public Optional<HelperRow> activeHelperByCode(NamedParameterJdbcTemplate db, String code) {
        return db.query(HELPER_SELECT + "WHERE h.gate_code = :c AND h.status = 'ACTIVE'",
                new MapSqlParameterSource("c", code), HELPER).stream().findFirst();
    }

    /** Active helpers whose name starts with the text (any word), at most 20. */
    public List<HelperRow> searchActiveHelpers(NamedParameterJdbcTemplate db, String text) {
        String like = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return db.query(HELPER_SELECT + "WHERE h.status = 'ACTIVE' AND (h.name LIKE :start OR h.name LIKE :word) "
                        + "ORDER BY h.name LIMIT 20",
                new MapSqlParameterSource("start", like + "%").addValue("word", "% " + like + "%"), HELPER);
    }

    public List<HelperRow> helpersForUnits(NamedParameterJdbcTemplate db, Collection<String> units) {
        if (units.isEmpty()) {
            return List.of();
        }
        return db.query(HELPER_SELECT + "WHERE h.status = 'ACTIVE' AND h.helper_id IN "
                        + "(SELECT helper_id FROM daily_helper_units WHERE unit_public_id IN (:units)) ORDER BY h.name",
                new MapSqlParameterSource("units", units), HELPER);
    }

    public List<HelperRow> helpersByIds(NamedParameterJdbcTemplate db, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return db.query(HELPER_SELECT + "WHERE h.helper_id IN (:ids)", new MapSqlParameterSource("ids", ids), HELPER);
    }

    public boolean gateCodeInUse(NamedParameterJdbcTemplate db, String code) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM daily_helpers WHERE gate_code = :c",
                new MapSqlParameterSource("c", code), Integer.class);
        return n != null && n > 0;
    }

    public void reactivateHelper(NamedParameterJdbcTemplate db, long helperId, String name, String kind, String code) {
        db.update("UPDATE daily_helpers SET status = 'ACTIVE', name = :n, kind = :k, gate_code = :c WHERE helper_id = :id",
                new MapSqlParameterSource("id", helperId).addValue("n", name).addValue("k", kind).addValue("c", code));
    }

    public void removeHelper(NamedParameterJdbcTemplate db, long helperId) {
        db.update("UPDATE daily_helpers SET status = 'REMOVED', gate_code = NULL WHERE helper_id = :id",
                new MapSqlParameterSource("id", helperId));
    }

    public Map<Long, List<HelperUnitRow>> helperUnits(NamedParameterJdbcTemplate db, Collection<Long> helperIds) {
        Map<Long, List<HelperUnitRow>> units = new LinkedHashMap<>();
        if (helperIds.isEmpty()) {
            return units;
        }
        db.query("SELECT helper_id, unit_public_id, unit_label, notify, day_rate FROM daily_helper_units "
                        + "WHERE helper_id IN (:ids) ORDER BY unit_label",
                new MapSqlParameterSource("ids", helperIds),
                (rs, i) -> new HelperUnitRow(rs.getLong("helper_id"), rs.getString("unit_public_id"),
                        rs.getString("unit_label"), rs.getBoolean("notify"), rs.getObject("day_rate", Integer.class)))
                .forEach(u -> units.computeIfAbsent(u.helperId(), k -> new ArrayList<>()).add(u));
        return units;
    }

    public int unitCount(NamedParameterJdbcTemplate db, String unitId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM daily_helper_units u JOIN daily_helpers h "
                        + "ON h.helper_id = u.helper_id WHERE u.unit_public_id = :u AND h.status = 'ACTIVE'",
                new MapSqlParameterSource("u", unitId), Integer.class);
        return n == null ? 0 : n;
    }

    /** Links a helper to a flat; false when already linked. */
    public boolean linkUnit(NamedParameterJdbcTemplate db, long helperId, String unitId, String unitLabel, long byUserId) {
        return db.update("INSERT IGNORE INTO daily_helper_units (helper_id, unit_public_id, unit_label, added_by_user_id) "
                        + "VALUES (:h, :u, :l, :by)",
                new MapSqlParameterSource("h", helperId).addValue("u", unitId).addValue("l", unitLabel)
                        .addValue("by", byUserId)) == 1;
    }

    public boolean unlinkUnit(NamedParameterJdbcTemplate db, long helperId, String unitId) {
        return db.update("DELETE FROM daily_helper_units WHERE helper_id = :h AND unit_public_id = :u",
                new MapSqlParameterSource("h", helperId).addValue("u", unitId)) == 1;
    }

    public int linkedUnitCount(NamedParameterJdbcTemplate db, long helperId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM daily_helper_units WHERE helper_id = :h",
                new MapSqlParameterSource("h", helperId), Integer.class);
        return n == null ? 0 : n;
    }

    public boolean setNotify(NamedParameterJdbcTemplate db, long helperId, String unitId, boolean notify) {
        return db.update("UPDATE daily_helper_units SET notify = :n WHERE helper_id = :h AND unit_public_id = :u",
                new MapSqlParameterSource("h", helperId).addValue("u", unitId).addValue("n", notify)) == 1;
    }

    /** Rupees for one day in this flat; null = not set. */
    public boolean setDayRate(NamedParameterJdbcTemplate db, long helperId, String unitId, Integer rupees) {
        int linked = db.queryForObject("SELECT COUNT(*) FROM daily_helper_units WHERE helper_id = :h AND unit_public_id = :u",
                new MapSqlParameterSource("h", helperId).addValue("u", unitId), Integer.class);
        db.update("UPDATE daily_helper_units SET day_rate = :rate WHERE helper_id = :h AND unit_public_id = :u",
                new MapSqlParameterSource("h", helperId).addValue("u", unitId).addValue("rate", rupees));
        return linked == 1;
    }

    // ----- daily help visits -----

    public Optional<VisitRow> openVisit(NamedParameterJdbcTemplate db, long helperId) {
        return db.query(VISIT_SELECT + "WHERE helper_id = :h AND out_at IS NULL ORDER BY in_at DESC LIMIT 1",
                new MapSqlParameterSource("h", helperId), VISIT).stream().findFirst();
    }

    public List<VisitRow> openVisits(NamedParameterJdbcTemplate db) {
        return db.query(VISIT_SELECT + "WHERE out_at IS NULL ORDER BY in_at DESC LIMIT 500", new MapSqlParameterSource(), VISIT);
    }

    public void insertVisit(NamedParameterJdbcTemplate db, long helperId, LocalDateTime at, String byName) {
        db.update("INSERT INTO daily_helper_visits (helper_id, in_at, in_by_name) VALUES (:h, :at, :by)",
                new MapSqlParameterSource("h", helperId).addValue("at", at).addValue("by", byName));
    }

    public boolean closeVisit(NamedParameterJdbcTemplate db, long visitId, LocalDateTime at, String byName) {
        return db.update("UPDATE daily_helper_visits SET out_at = GREATEST(:at, in_at), out_by_name = :by "
                        + "WHERE visit_id = :id AND out_at IS NULL",
                new MapSqlParameterSource("id", visitId).addValue("at", at).addValue("by", byName)) == 1;
    }

    /** Visits of the given helpers that started in [from, to), newest first. */
    public List<VisitRow> visitsBetween(NamedParameterJdbcTemplate db, Collection<Long> helperIds, LocalDateTime from,
                                        LocalDateTime to) {
        if (helperIds.isEmpty()) {
            return List.of();
        }
        return db.query(VISIT_SELECT + "WHERE helper_id IN (:ids) AND in_at >= :from AND in_at < :to "
                        + "ORDER BY in_at DESC LIMIT 2000",
                new MapSqlParameterSource("ids", helperIds).addValue("from", from).addValue("to", to), VISIT);
    }

    public int closeStaleVisits(NamedParameterJdbcTemplate db, LocalDateTime inBefore, int hours) {
        return db.update("UPDATE daily_helper_visits SET out_at = DATE_ADD(in_at, INTERVAL " + hours + " HOUR), "
                        + "out_by_name = 'MyNivjan' WHERE out_at IS NULL AND in_at < :before",
                new MapSqlParameterSource("before", inBefore));
    }

    public int deleteVisitsBefore(NamedParameterJdbcTemplate db, LocalDateTime before) {
        return db.update("DELETE FROM daily_helper_visits WHERE in_at < :before LIMIT 5000",
                new MapSqlParameterSource("before", before));
    }

    static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}

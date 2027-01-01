package com.jannetai.backend.society.admin;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.admin.dto.AdminDtos.BillsNow;
import com.jannetai.backend.society.admin.dto.AdminDtos.FlatPage;
import com.jannetai.backend.society.admin.dto.AdminDtos.FlatPerson;
import com.jannetai.backend.society.admin.dto.AdminDtos.FlatRow;
import com.jannetai.backend.society.admin.dto.AdminDtos.OpenRepair;
import com.jannetai.backend.society.admin.dto.AdminDtos.TodayResponse;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.household.HouseholdRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The Society Admin's home (what waits, the bills, who is inside) and the list
 * of people and flats. Reads only.
 */
@Service
public class AdminDeskService {

    /** One society has at most this many flats in the list. */
    static final int MAX_FLATS = 1000;

    private final SocietyJdbc societyJdbc;
    private final SocietyMembershipRepository membershipRepository;

    public AdminDeskService(SocietyJdbc societyJdbc, SocietyMembershipRepository membershipRepository) {
        this.societyJdbc = societyJdbc;
        this.membershipRepository = membershipRepository;
    }

    @Transactional(readOnly = true)
    public TodayResponse today() {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<SocietyMembership> requests = membershipRepository.findInSociety(society.societyId(), MembershipStatus.PENDING);
        Map<String, Object> n = db.queryForMap("SELECT "
                        + "(SELECT COUNT(*) FROM units WHERE is_active = TRUE) AS flats, "
                        + "(SELECT COUNT(*) FROM sos_alerts WHERE status <> 'RESOLVED') AS sos, "
                        + "(SELECT COUNT(*) FROM bills WHERE status = 'CHECK') AS payments, "
                        + "(SELECT COUNT(*) FROM complaints WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS') "
                        + "AND due_at < :now) AS late_repairs, "
                        + "(SELECT COUNT(*) FROM complaints WHERE status = 'NEEDS_CATEGORY') AS no_category, "
                        + "(SELECT COUNT(*) FROM amenity_bookings b JOIN amenities a ON a.amenity_id = b.amenity_id "
                        + "WHERE b.status = 'WAITING' AND (b.booked_on > :today OR (b.booked_on = :today "
                        + "AND b.start_hour > :hour))) AS bookings, "
                        + "(SELECT COUNT(*) FROM move_requests WHERE status = 'WAITING' AND move_on >= :today) AS moves, "
                        + "(SELECT COUNT(*) FROM guard_reports WHERE status = 'OPEN') AS reports, "
                        + "(SELECT COUNT(*) FROM community_posts WHERE status = 'HELD') "
                        + "+ (SELECT COUNT(*) FROM community_comments WHERE status = 'HELD') AS posts, "
                        + "(SELECT COUNT(*) FROM admin_removals WHERE asked_at > :week AND asked_by_user_id <> :me) AS removals, "
                        + "(SELECT COUNT(*) FROM expense_requests WHERE status = 'WAITING' AND asked_by_user_id <> :me) AS expenses, "
                        + "(SELECT COUNT(*) FROM machines WHERE is_active = 1 AND (stopped_at IS NOT NULL OR next_on < :today "
                        + "OR contract_ends_on < :today)) AS machines, "
                        + "(SELECT COUNT(DISTINCT COALESCE(visit_id, public_id)) FROM gate_entries WHERE status = 'INSIDE' "
                        + "AND kind <> 'RESIDENT') AS visitors, "
                        + "(SELECT COUNT(*) FROM daily_helper_visits WHERE out_at IS NULL) AS helpers, "
                        + "(SELECT COUNT(*) FROM staff_duty WHERE ended_at IS NULL AND role = 'GUARD') AS guards, "
                        + "(SELECT COUNT(*) FROM staff_duty WHERE ended_at IS NULL AND role <> 'GUARD') AS workers",
                new MapSqlParameterSource("now", LocalDateTime.now()).addValue("today", indianToday())
                        .addValue("hour", LocalDateTime.now().atOffset(ZoneOffset.UTC)
                                .atZoneSameInstant(GateRules.ZONE).getHour())
                        .addValue("week", LocalDateTime.now().minusDays(7)).addValue("me", society.userId()));
        return new TodayResponse(count(n, "flats"), count(n, "sos"), requests.size(),
                (int) requests.stream().filter(m -> m.getProofKey() != null).count(), count(n, "payments"),
                count(n, "late_repairs"), count(n, "no_category"), count(n, "bookings"), count(n, "moves"),
                count(n, "reports"), count(n, "posts"), count(n, "removals"), bills(db), count(n, "visitors"),
                count(n, "helpers"), count(n, "guards"), count(n, "workers"), count(n, "expenses"), count(n, "machines"));
    }

    /** Money counts as received when the payment is confirmed; late penalties are part of it. */
    private static BillsNow bills(NamedParameterJdbcTemplate db) {
        return db.query("SELECT b.period, COUNT(*) AS sent, SUM(b.status = 'PAID') AS paid, "
                        + "SUM(IF(b.status = 'PAID', 0, b.amount - b.paid_part)) AS due, SUM(b.status <> 'PAID') AS due_count, "
                        + "(SELECT COALESCE(SUM(p.amount), 0) FROM bill_payments p JOIN bills x ON x.bill_id = p.bill_id "
                        + "WHERE p.status = 'CONFIRMED' AND x.period = b.period "
                        + "AND x.title IS NULL) AS received FROM bills b "
                        + "WHERE b.title IS NULL AND b.status IN ('DUE', 'CHECK', 'PAID') GROUP BY b.period ORDER BY b.period DESC LIMIT 1",
                (rs, i) -> new BillsNow(rs.getString("period"), rs.getInt("sent"), rs.getInt("paid"),
                        rs.getLong("received"), rs.getLong("due"), rs.getInt("due_count"))).stream().findFirst().orElse(null);
    }

    /** Every flat with its people, vehicles and unpaid bills. The app searches and filters in it. */
    @Transactional(readOnly = true)
    public List<FlatRow> flats() {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        return rows(society, null, false);
    }

    @Transactional(readOnly = true)
    public FlatPage flat(String unitId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        FlatRow row = rows(society, unitId, true).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Flat not found"));
        List<OpenRepair> repairs = societyJdbc.current().query("SELECT public_id, COALESCE(ai_summary, description) AS words, "
                        + "status, created_at FROM complaints WHERE unit_public_id = :unit AND location_type = 'FLAT' "
                        + "AND status IN ('NEEDS_CATEGORY', 'OPEN', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED') "
                        + "ORDER BY created_at DESC LIMIT 20",
                new MapSqlParameterSource("unit", unitId),
                (rs, i) -> new OpenRepair(rs.getString("public_id"), GateRules.truncate(rs.getString("words"), 120),
                        rs.getString("status"), rs.getTimestamp("created_at").toLocalDateTime()));
        return new FlatPage(row, repairs, (int) membershipRepository.countBySociety_SocietyIdAndUnitPublicIdAndStatus(
                society.societyId(), unitId, MembershipStatus.PENDING));
    }

    private List<FlatRow> rows(CurrentSociety society, String unitId, boolean details) {
        NamedParameterJdbcTemplate db = societyJdbc.current();
        MapSqlParameterSource p = new MapSqlParameterSource("unit", unitId).addValue("today", indianToday())
                .addValue("limit", MAX_FLATS);
        String only = unitId == null ? "" : "AND unit_public_id = :unit ";
        List<SocietyMembership> members = unitId == null
                ? membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED)
                : membershipRepository.findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED, List.of(unitId));
        Map<String, List<SocietyMembership>> people = new HashMap<>();
        members.stream().filter(m -> m.getRole().isResident())
                .forEach(m -> people.computeIfAbsent(m.getUnitPublicId(), k -> new ArrayList<>()).add(m));
        Map<String, List<String>> plates = new HashMap<>();
        db.query("SELECT unit_public_id, plate FROM resident_vehicles WHERE 1 = 1 " + only + "ORDER BY plate", p, rs -> {
            plates.computeIfAbsent(rs.getString("unit_public_id"), k -> new ArrayList<>()).add(rs.getString("plate"));
        });
        Map<String, long[]> dues = new HashMap<>();
        db.query("SELECT unit_public_id, SUM(amount - paid_part) AS due, SUM(due_on < :today) AS late FROM bills WHERE status = 'DUE' "
                + only + "GROUP BY unit_public_id", p, rs -> {
            dues.put(rs.getString("unit_public_id"), new long[] {rs.getLong("due"), rs.getLong("late")});
        });
        return db.query("SELECT u.public_id, u.label, u.unit_type, b.name AS block_name FROM units u "
                        + "LEFT JOIN blocks b ON b.block_id = u.block_id WHERE u.is_active = TRUE "
                        + (unitId == null ? "" : "AND u.public_id = :unit ")
                        + "ORDER BY b.sort_order, b.name, u.floor, u.label LIMIT :limit", p,
                (rs, i) -> {
                    String id = rs.getString("public_id");
                    List<SocietyMembership> own = people.getOrDefault(id, List.of());
                    long[] due = dues.getOrDefault(id, new long[2]);
                    boolean rented = !own.isEmpty() && HouseholdRules.managing(own) == HouseSide.TENANT;
                    LocalDate until = own.stream().filter(m -> m.getRole() == SocietyRole.TENANT)
                            .map(SocietyMembership::getStayUntil).filter(Objects::nonNull)
                            .max(Comparator.naturalOrder()).orElse(null);
                    return new FlatRow(id, rs.getString("label"), rs.getString("block_name"), rs.getString("unit_type"),
                            rented, until, own.stream().sorted(Comparator.comparing(SocietyMembership::getRole))
                            .map(m -> person(m, details)).toList(),
                            plates.getOrDefault(id, List.of()), due[0], (int) due[1]);
                });
    }

    private static FlatPerson person(SocietyMembership m, boolean details) {
        String phone = m.getUser().getMobileNumber();
        return new FlatPerson(details ? m.getPublicId() : null, m.getUser().getFullName(), m.getRole(), m.getFamilyOf(),
                m.getStayUntil(), details && phone != null && !phone.isBlank() ? phone : null);
    }

    private static LocalDate indianToday() {
        return GateRules.indianDate(LocalDateTime.now());
    }

    private static int count(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).intValue();
    }
}

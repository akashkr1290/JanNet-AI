package com.jannetai.backend.society.office;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.dto.OfficeDtos.ItemResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MyFlat;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Meetings of the society. One vote for each flat, by its owner or a co-owner, and it can be changed while the voting is
 * open. Until it is over nobody, also not the Society Admin, sees how the flats voted; after it only numbers are shown.
 */
@Service
public class MeetingService {

    static final Set<String> CHOICES = Set.of("YES", "NO", "ABSTAIN");
    private static final Set<SocietyRole> RESIDENTS = EnumSet.of(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT,
            SocietyRole.FAMILY, SocietyRole.TREASURER, SocietyRole.COMMITTEE, SocietyRole.SOCIETY_ADMIN);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

    private record Row(long id, String publicId, String title, LocalDateTime meetsAt, String place, String details,
                       LocalDateTime votingUntil, String minutes, LocalDateTime cancelledAt) {
        boolean votingOpen(LocalDateTime now) {
            return votingUntil != null && cancelledAt == null && now.isBefore(votingUntil);
        }
    }

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getLong("meeting_id"), rs.getString("public_id"),
            rs.getString("title"), ts(rs, "meets_at"), rs.getString("place"), rs.getString("details"), ts(rs, "voting_until"),
            rs.getString("minutes"), ts(rs, "cancelled_at"));

    private final SocietyJdbc societyJdbc;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public MeetingService(SocietyJdbc societyJdbc, GateAccess access, SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.access = access;
        this.alerts = alerts;
        this.audit = audit;
    }

    /** The newest first, of the last two years. */
    public List<MeetingResponse> list() {
        CurrentSociety society = DocumentService.reader();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        return toResponses(society, db, db.query("SELECT * FROM meetings WHERE meets_at > :since ORDER BY meets_at DESC LIMIT 100",
                new MapSqlParameterSource("since", LocalDateTime.now().minusYears(2)), ROW));
    }

    public MeetingResponse create(MeetingRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        MapSqlParameterSource values = values(request);
        List<String> items = items(request.items());
        String id = UUID.randomUUID().toString();
        societyJdbc.inTransaction(db -> {
            db.update("INSERT INTO meetings (public_id, title, meets_at, place, details, created_by_user_id) "
                    + "VALUES (:id, :title, :at, :place, :details, :user)", values.addValue("id", id)
                    .addValue("user", society.userId()));
            insertItems(db, find(db, id).id(), items);
            return null;
        });
        Row m = find(societyJdbc.current(), id);
        audit.record("MEETING_ADDED", "MEETING", id, m.title());
        tell(society, society.name() + ": meeting", m.title() + ", " + when(m.meetsAt()) + ", " + m.place());
        return one(society, id);
    }

    /** Title, time and place until it starts; what is decided only before the voting opens. */
    public MeetingResponse change(String meetingId, MeetingRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        MapSqlParameterSource values = values(request);
        List<String> items = items(request.items());
        Row old = find(societyJdbc.current(), meetingId);
        societyJdbc.inTransaction(db -> {
            Row m = open(lock(db, meetingId));
            if (!LocalDateTime.now().isBefore(m.meetsAt())) {
                throw conflict("The meeting has started");
            }
            db.update("UPDATE meetings SET title = :title, meets_at = :at, place = :place, details = :details "
                    + "WHERE meeting_id = :m", values.addValue("m", m.id()));
            List<String> before = db.queryForList("SELECT text FROM meeting_items WHERE meeting_id = :m ORDER BY position",
                    Map.of("m", m.id()), String.class);
            if (!before.equals(items)) {
                if (m.votingUntil() != null) {
                    throw conflict("The voting has started. What is decided cannot be changed");
                }
                db.update("DELETE FROM meeting_items WHERE meeting_id = :m", Map.of("m", m.id()));
                insertItems(db, m.id(), items);
            }
            return null;
        });
        Row now = find(societyJdbc.current(), meetingId);
        audit.record("MEETING_CHANGED", "MEETING", meetingId, now.title());
        if (!old.meetsAt().equals(now.meetsAt()) || !old.place().equals(now.place())) {
            tell(society, society.name() + ": meeting changed", now.title() + " is now " + when(now.meetsAt()) + ", " + now.place());
        }
        return one(society, meetingId);
    }

    public MeetingResponse cancel(String meetingId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        Row m = open(find(societyJdbc.current(), meetingId));
        if (m.minutes() != null) {
            throw conflict("The minutes are written already");
        }
        if (societyJdbc.current().update("UPDATE meetings SET cancelled_at = :now WHERE meeting_id = :m AND cancelled_at IS NULL",
                new MapSqlParameterSource("m", m.id()).addValue("now", LocalDateTime.now())) == 1) {
            audit.record("MEETING_CANCELLED", "MEETING", meetingId, m.title());
            tell(society, society.name() + ": meeting cancelled", m.title() + " on " + when(m.meetsAt()) + " is cancelled.");
        }
        return one(society, meetingId);
    }

    /** Opens the voting once; its end cannot be moved, so nobody can stop it at a good moment. */
    public MeetingResponse openVoting(String meetingId, LocalDateTime until) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        LocalDateTime now = LocalDateTime.now();
        if (until == null || until.isBefore(now.plusMinutes(9)) || until.isAfter(now.plusDays(30))) {
            throw new IllegalArgumentException("The voting is open for 10 minutes to 30 days");
        }
        Row m = open(find(societyJdbc.current(), meetingId));
        NamedParameterJdbcTemplate db = societyJdbc.current();
        if (db.queryForObject("SELECT COUNT(*) FROM meeting_items WHERE meeting_id = :m", Map.of("m", m.id()), Integer.class) == 0) {
            throw conflict("Write first what is to be decided");
        }
        if (db.update("UPDATE meetings SET voting_opened_at = :now, voting_until = :until WHERE meeting_id = :m "
                        + "AND voting_until IS NULL AND cancelled_at IS NULL",
                new MapSqlParameterSource("m", m.id()).addValue("now", now).addValue("until", until)) == 0) {
            throw conflict("The voting was opened already");
        }
        audit.record("VOTING_OPENED", "MEETING", meetingId, m.title());
        alerts.alertRoles(society.societyId(), EnumSet.of(SocietyRole.OWNER, SocietyRole.CO_OWNER), null,
                society.name() + ": please vote", m.title() + ". Open until " + when(until) + ". One vote for each flat.");
        return one(society, meetingId);
    }

    public MeetingResponse vote(String meetingId, long itemId, String unitId, String choice) {
        CurrentSociety society = DocumentService.reader();
        if (choice == null || !CHOICES.contains(choice)) {
            throw new IllegalArgumentException("Choose yes, no or no opinion");
        }
        if (access.myFlats(society).stream().noneMatch(f -> f.getRole().isOwnerLike() && f.getUnitPublicId().equals(unitId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner of the flat votes");
        }
        societyJdbc.inTransaction(db -> {
            Row m = lock(db, meetingId);
            if (!m.votingOpen(LocalDateTime.now())) {
                throw conflict("The voting is not open");
            }
            if (db.queryForObject("SELECT COUNT(*) FROM meeting_items WHERE item_id = :i AND meeting_id = :m",
                    Map.of("i", itemId, "m", m.id()), Integer.class) == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found");
            }
            return db.update("INSERT INTO meeting_votes (item_id, unit_public_id, choice, user_id) VALUES (:i, :unit, :c, :u) "
                            + "ON DUPLICATE KEY UPDATE choice = VALUES(choice), user_id = VALUES(user_id)",
                    new MapSqlParameterSource("i", itemId).addValue("unit", unitId).addValue("c", choice)
                            .addValue("u", society.userId()));
        });
        return one(society, meetingId);
    }

    public MeetingResponse coming(String meetingId, String unitId, boolean coming) {
        CurrentSociety society = DocumentService.reader();
        if (!access.myUnitIds(society).contains(unitId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not your flat");
        }
        Row m = open(find(societyJdbc.current(), meetingId));
        if (!LocalDateTime.now().isBefore(m.meetsAt())) {
            throw conflict("The meeting has started");
        }
        societyJdbc.current().update(coming ? "INSERT IGNORE INTO meeting_flats (meeting_id, unit_public_id) VALUES (:m, :u)"
                : "DELETE FROM meeting_flats WHERE meeting_id = :m AND unit_public_id = :u", Map.of("m", m.id(), "u", unitId));
        return one(society, meetingId);
    }

    /** What was said and decided; readable for all residents. Saving again corrects it. */
    public MeetingResponse minutes(String meetingId, String minutes) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String text = GateRules.optional(minutes, 10_000, "Minutes");
        if (text == null) {
            throw new IllegalArgumentException("Write the minutes");
        }
        Row m = open(find(societyJdbc.current(), meetingId));
        if (LocalDateTime.now().isBefore(m.meetsAt())) {
            throw conflict("Write the minutes after the meeting");
        }
        societyJdbc.current().update("UPDATE meetings SET minutes = :t WHERE meeting_id = :m",
                new MapSqlParameterSource("m", m.id()).addValue("t", text));
        audit.record("MINUTES_SAVED", "MEETING", meetingId, m.title());
        if (m.minutes() == null) {
            tell(society, society.name() + ": minutes", "The minutes of " + m.title() + " are ready.");
        }
        return one(society, meetingId);
    }

    // ----- helpers -----

    private void tell(CurrentSociety society, String title, String message) {
        alerts.alertRoles(society.societyId(), RESIDENTS, society.userId(), title, message);
    }

    private MeetingResponse one(CurrentSociety society, String meetingId) {
        NamedParameterJdbcTemplate db = societyJdbc.current();
        return toResponses(society, db, List.of(find(db, meetingId))).get(0);
    }

    private List<MeetingResponse> toResponses(CurrentSociety society, NamedParameterJdbcTemplate db, List<Row> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now();
        MapSqlParameterSource ids = new MapSqlParameterSource("ids", rows.stream().map(Row::id).toList());
        int flats = db.queryForObject("SELECT COUNT(*) FROM units WHERE is_active = TRUE", Map.of(), Integer.class);
        Map<String, MyFlatRow> mine = new LinkedHashMap<>();
        for (SocietyMembership f : access.myFlats(society)) {
            mine.merge(f.getUnitPublicId(), new MyFlatRow(f.getUnitLabel(), f.getRole().isOwnerLike()),
                    (a, b) -> new MyFlatRow(a.label(), a.owner() || b.owner()));
        }
        Map<Long, Set<String>> coming = new HashMap<>();
        db.query("SELECT meeting_id, unit_public_id FROM meeting_flats WHERE meeting_id IN (:ids)", ids, rs -> {
            coming.computeIfAbsent(rs.getLong(1), k -> new HashSet<>()).add(rs.getString(2));
        });
        Map<Long, Map<String, String>> votes = new HashMap<>();
        db.query("SELECT v.item_id, v.unit_public_id, v.choice FROM meeting_votes v JOIN meeting_items i "
                + "ON i.item_id = v.item_id WHERE i.meeting_id IN (:ids)", ids, rs -> {
            votes.computeIfAbsent(rs.getLong(1), k -> new HashMap<>()).put(rs.getString(2), rs.getString(3));
        });
        Map<Long, Map<Long, String>> items = new HashMap<>();
        db.query("SELECT meeting_id, item_id, text FROM meeting_items WHERE meeting_id IN (:ids) ORDER BY position", ids, rs -> {
            items.computeIfAbsent(rs.getLong(1), k -> new LinkedHashMap<>()).put(rs.getLong(2), rs.getString(3));
        });
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        List<MeetingResponse> out = new ArrayList<>();
        for (Row m : rows) {
            boolean over = m.votingUntil() != null && !now.isBefore(m.votingUntil());
            Set<String> come = coming.getOrDefault(m.id(), Set.of());
            List<ItemResponse> list = new ArrayList<>();
            items.getOrDefault(m.id(), Map.of()).forEach((id, text) -> {
                Map<String, String> all = votes.getOrDefault(id, Map.of());
                Map<String, String> own = new HashMap<>(all);
                own.keySet().retainAll(mine.keySet());
                list.add(new ItemResponse(id, text, all.size(), over ? count(all.values(), "YES") : null,
                        over ? count(all.values(), "NO") : null, over ? count(all.values(), "ABSTAIN") : null, own));
            });
            out.add(new MeetingResponse(m.publicId(), m.title(), m.meetsAt(), m.place(), m.details(), list,
                    m.votingUntil() == null ? "NONE" : m.votingOpen(now) ? "OPEN" : "OVER", m.votingUntil(), m.minutes(),
                    m.cancelledAt() != null, come.size(), flats, mine.entrySet().stream()
                    .map(e -> new MyFlat(e.getKey(), e.getValue().label(), e.getValue().owner(), come.contains(e.getKey())))
                    .toList(), admin));
        }
        return out;
    }

    private record MyFlatRow(String label, boolean owner) {
    }

    private static int count(Collection<String> choices, String wanted) {
        return (int) choices.stream().filter(wanted::equals).count();
    }

    private static MapSqlParameterSource values(MeetingRequest r) {
        String title = GateRules.optional(r.title(), 100, "Title");
        String place = GateRules.optional(r.place(), 120, "Place");
        if (title == null || place == null) {
            throw new IllegalArgumentException("Write the title and the place");
        }
        LocalDateTime now = LocalDateTime.now();
        if (r.meetsAt() == null || !r.meetsAt().isAfter(now) || r.meetsAt().isAfter(now.plusYears(1))) {
            throw new IllegalArgumentException("Choose a date and time within the next year");
        }
        return new MapSqlParameterSource("title", title).addValue("at", r.meetsAt()).addValue("place", place)
                .addValue("details", GateRules.optional(r.details(), 1000, "Text"));
    }

    private static List<String> items(List<String> items) {
        List<String> clean = new ArrayList<>();
        for (String item : items == null ? List.<String>of() : items) {
            String text = GateRules.optional(item, 200, "Line");
            if (text != null) {
                clean.add(text);
            }
        }
        if (clean.size() > 15) {
            throw new IllegalArgumentException("At most 15 things to decide");
        }
        return clean;
    }

    private static void insertItems(NamedParameterJdbcTemplate db, long meetingId, List<String> items) {
        for (int i = 0; i < items.size(); i++) {
            db.update("INSERT INTO meeting_items (meeting_id, position, text) VALUES (:m, :p, :t)",
                    new MapSqlParameterSource("m", meetingId).addValue("p", i + 1).addValue("t", items.get(i)));
        }
    }

    private static Row open(Row m) {
        if (m.cancelledAt() != null) {
            throw conflict("This meeting is cancelled");
        }
        return m;
    }

    private static Row find(NamedParameterJdbcTemplate db, String meetingId) {
        return find(db, meetingId, "");
    }

    private static Row lock(NamedParameterJdbcTemplate db, String meetingId) {
        return find(db, meetingId, " FOR UPDATE");
    }

    private static Row find(NamedParameterJdbcTemplate db, String meetingId, String lock) {
        return db.query("SELECT * FROM meetings WHERE public_id = :id" + lock, new MapSqlParameterSource("id", meetingId), ROW)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meeting not found"));
    }

    private static String when(LocalDateTime utc) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).format(WHEN);
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}

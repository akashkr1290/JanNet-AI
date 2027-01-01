package com.jannetai.backend.society.community;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.community.CommunityStore.NoticeRow;
import com.jannetai.backend.society.community.CommunityStore.PostRow;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.OfficeFiles;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Notices of the Society Admin: for everybody, some flats, only owners, flats with late bills or the staff; now or at a
 * chosen time; with a PDF or photo. Only the people it was sent to can read it. The app reports who opened it, and the
 * Society Admin sees the number and can remind the rest.
 */
@Service
public class NoticeService {

    static final Set<String> AUDIENCES = Set.of("ALL", "UNITS", "OWNERS", "LATE", "STAFF");
    private static final Set<SocietyRole> STAFF = Set.of(SocietyRole.GUARD, SocietyRole.WORKER, SocietyRole.MAINTENANCE);

    private final SocietyJdbc societyJdbc;
    private final CommunityStore store;
    private final CommunityService board;
    private final GateAccess access;
    private final SocietyMembershipRepository membershipRepository;
    private final OfficeFiles files;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public NoticeService(SocietyJdbc societyJdbc, CommunityStore store, CommunityService board, GateAccess access,
                         SocietyMembershipRepository membershipRepository, OfficeFiles files, SocietyAlerts alerts,
                         SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.board = board;
        this.access = access;
        this.membershipRepository = membershipRepository;
        this.files = files;
        this.alerts = alerts;
        this.audit = audit;
    }

    public PostResponse create(String title, String body, String audience, String unitIds, boolean urgent,
                               LocalDateTime sendAt, MultipartFile file) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String cleanTitle = GateRules.optional(title, 140, "Title");
        String cleanBody = GateRules.optional(body, 2000, "Text");
        if (cleanTitle == null || cleanBody == null) {
            throw new IllegalArgumentException("A notice needs a title and text");
        }
        if (!AUDIENCES.contains(audience)) {
            throw new IllegalArgumentException("Choose who gets the notice");
        }
        LocalDateTime now = LocalDateTime.now();
        if (sendAt != null && (sendAt.isBefore(now) || sendAt.isAfter(now.plusDays(90)))) {
            throw new IllegalArgumentException("Choose a time in the next 90 days");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String units = null;
        String label = null;
        if ("UNITS".equals(audience)) {
            Map<String, String> chosen = units(db, unitIds);
            if (chosen.isEmpty()) {
                throw new IllegalArgumentException("Choose at least one flat");
            }
            units = String.join(",", chosen.keySet());
            label = label(chosen);
        }
        Set<Long> people = people(db, society.societyId(), audience, units);
        people.remove(society.userId());
        if (people.isEmpty() && sendAt == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nobody would get this notice");
        }
        String id = UUID.randomUUID().toString();
        String key = null;
        String fileName = null;
        if (file != null && !file.isEmpty()) {
            OfficeFiles.Stored stored = files.store(file, "society/" + society.publicId() + "/notices/" + id);
            key = stored.key();
            fileName = stored.pdf() ? "PDF" : "Photo";
        }
        PostRow row = new PostRow(0, id, "NOTICE", cleanTitle, cleanBody, society.userId(),
                access.personName(society.userId()), null, sendAt == null ? "VISIBLE" : "PLANNED", null, true, null, null,
                null, 0, now);
        String[] details = {units, label, key, fileName};
        societyJdbc.inTransaction(tx -> {
            long postId = store.insertPost(tx, row);
            store.noticeFor(tx, postId, audience, details[0], details[1], urgent, sendAt, details[2], details[3]);
            if (sendAt == null) {
                store.noticePeople(tx, postId, people);
            }
            return null;
        });
        audit.record(sendAt == null ? "NOTICE_POSTED" : "NOTICE_PLANNED", "POST", id, cleanTitle);
        if (sendAt == null) {
            tell(society.name(), people, urgent, cleanTitle);
        }
        return board.toResponses(society, db, List.of(store.post(db, id).orElseThrow())).get(0);
    }

    /** For the job: sends the planned notices of one society whose time has come. */
    public int sendDue(long societyId, String societyName, String dbName, LocalDateTime now) {
        NamedParameterJdbcTemplate db = societyJdbc.forDatabase(dbName);
        int sent = 0;
        for (Map.Entry<String, String> due : store.due(db, now).entrySet()) {
            PostRow post = store.post(db, due.getKey()).orElseThrow();
            NoticeRow notice = store.notices(db, List.of(post.id())).get(post.id());
            Set<Long> people = people(db, societyId, notice.audience(), due.getValue());
            people.remove(post.authorUserId());
            boolean published = societyJdbc.inTransaction(dbName, tx -> {
                if (!store.publish(tx, post.id(), now)) {
                    return false;
                }
                store.noticePeople(tx, post.id(), people);
                return true;
            });
            if (published) {
                tell(societyName, people, notice.urgent(), post.title());
                sent++;
            }
        }
        return sent;
    }

    public void seen(List<String> postIds) {
        CurrentSociety society = SocietyContext.require();
        if (postIds != null && postIds.size() <= 200) {
            store.seen(societyJdbc.current(), postIds, society.userId(), LocalDateTime.now());
        }
    }

    public int remind(String postId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = notice(society, db, postId);
        List<Long> people = store.notSeen(db, post.id());
        if (people.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Everybody has opened it");
        }
        if (!store.remindedNow(db, post.id(), LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You can remind once in 24 hours");
        }
        alerts.alertUsers(people, society.name() + ": please read", post.title());
        return people.size();
    }

    public String file(String postId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = notice(society, db, postId);
        String key = store.notices(db, List.of(post.id())).get(post.id()).fileKey();
        if (key == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This notice has no file");
        }
        return files.url(key);
    }

    // ----- helpers -----

    private PostRow notice(CurrentSociety society, NamedParameterJdbcTemplate db, String postId) {
        PostRow post = board.visiblePost(society, db, postId);
        if (!"NOTICE".equals(post.kind())) {
            throw CommunityService.postNotFound();
        }
        return post;
    }

    private void tell(String societyName, Set<Long> people, boolean urgent, String title) {
        alerts.alertUsers(people, societyName + (urgent ? ": URGENT notice" : ": notice"), title);
    }

    private Set<Long> people(NamedParameterJdbcTemplate db, long societyId, String audience, String units) {
        Set<String> flats = switch (audience) {
            case "UNITS" -> Set.of(units.split(","));
            case "LATE" -> new HashSet<>(db.queryForList("SELECT DISTINCT unit_public_id FROM bills WHERE status = 'DUE' "
                            + "AND due_on < :today", new MapSqlParameterSource("today", GateRules.indianDate(LocalDateTime.now())),
                    String.class));
            default -> Set.of();
        };
        return membershipRepository.findInSociety(societyId, MembershipStatus.APPROVED).stream().filter(m -> switch (audience) {
            case "ALL" -> true;
            case "OWNERS" -> m.getRole().isOwnerLike();
            case "STAFF" -> STAFF.contains(m.getRole());
            default -> m.getUnitPublicId() != null && flats.contains(m.getUnitPublicId());
        }).map(m -> m.getUser().getUserId()).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Active units among the ids, id to label. */
    private static Map<String, String> units(NamedParameterJdbcTemplate db, String ids) {
        List<String> wanted = ids == null ? List.of()
                : Arrays.stream(ids.split(",")).map(String::strip).filter(s -> !s.isEmpty()).distinct().toList();
        return wanted.isEmpty() ? Map.of() : db.query("SELECT public_id, label FROM units WHERE is_active = TRUE "
                        + "AND public_id IN (:ids) ORDER BY label", new MapSqlParameterSource("ids", wanted),
                (rs, i) -> Map.entry(rs.getString(1), rs.getString(2))).stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    /** "A-101, A-102, A-103 +12" */
    private static String label(Map<String, String> units) {
        String first = units.values().stream().limit(3).collect(Collectors.joining(", "));
        return GateRules.truncate(units.size() > 3 ? first + " +" + (units.size() - 3) : first, 120);
    }
}

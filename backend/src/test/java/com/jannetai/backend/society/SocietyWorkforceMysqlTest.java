package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.society.audit.SocietyAuditService;
import com.jannetai.backend.society.community.CommunityStore;
import com.jannetai.backend.society.community.CommunityStore.CommentRow;
import com.jannetai.backend.society.community.CommunityStore.PostRow;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.household.HouseholdMoves;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore;
import com.jannetai.backend.society.workforce.WorkforceStore.DutyRow;
import com.jannetai.backend.society.workforce.WorkforceStore.GatePassRow;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import com.jannetai.backend.society.workforce.WorkforceStore.LocationRow;
import com.jannetai.backend.society.workforce.WorkforceSweep;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Section 5 and 7 SQL (society migrations V4 and V5) against a real society database, as the society's own
 * MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyWorkforceMysqlTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private WorkforceStore store;
    private CommunityStore community;
    private NamedParameterJdbcTemplate db;
    private String dbName;
    private final String unit = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(), "SOCIETY_PROVISIONER_USERNAME not set: society MySQL test skipped");
        SocietyProperties properties = new SocietyProperties();
        properties.setDbHost(env("DB_HOST", "localhost"));
        properties.setDbPort(Integer.parseInt(env("DB_PORT", "3306")));
        properties.setProvisionerUsername(user);
        properties.setProvisionerPassword(env("SOCIETY_PROVISIONER_PASSWORD", ""));
        properties.setCredentialSecret(SECRET);
        SocietyCredentials credentials = new SocietyCredentials(properties);
        provisioner = new SocietyProvisioner(properties, credentials);
        registry = new SocietyDataSourceRegistry(properties, credentials);
        jdbc = new SocietyJdbc(registry);
        store = new WorkforceStore();
        community = new CommunityStore();
        dbName = SocietyNames.dbNameFor("it_w_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.destroy();
        }
        if (provisioner != null) {
            provisioner.dropForTests(dbName);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @Test
    void settingsAreUpserted() {
        store.putSetting(db, "geofence.radius_m", "300", 1L);
        store.putSetting(db, "geofence.radius_m", "450", 2L);
        assertThat(store.setting(db, "geofence.radius_m")).contains("450");
        assertThat(store.setting(db, "missing")).isEmpty();
    }

    @Test
    void dutyLocationsAndTheSweep() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        store.insertDuty(db, new DutyRow(0, UUID.randomUUID().toString(), 9L, "m-9", "Ramesh", "WORKER",
                now.minusHours(20), "SELF", "Ramesh", null, null, null));
        DutyRow old = store.openDuty(db, 9L).orElseThrow();
        store.insertLocation(db, new LocationRow(old.id(), 9L, 26.8467, 80.9462, 8, now.minusHours(30)));
        store.insertDuty(db, new DutyRow(0, UUID.randomUUID().toString(), 10L, "m-10", "Suresh", "WORKER",
                now.minusHours(1), "GUARD", "Gopal", null, null, null));
        DutyRow fresh = store.openDuty(db, 10L).orElseThrow();
        store.insertLocation(db, new LocationRow(fresh.id(), 10L, 26.8470, 80.9465, null, now.minusMinutes(3)));
        store.insertLocation(db, new LocationRow(fresh.id(), 10L, 26.8471, 80.9466, 5, now.minusMinutes(1)));

        assertThat(store.openDuties(db)).hasSize(2);
        assertThat(store.latestOnDuty(db).get(10L).latitude()).isEqualTo(26.8471);
        assertThat(store.dutiesBetween(db, 10L, now.minusDays(1), now.plusMinutes(1))).hasSize(1);

        WorkforceSweep sweep = new WorkforceSweep(jdbc, store, community, 400);
        WorkforceSweep.Result r = sweep.run(dbName, now);
        assertThat(r.dutiesEnded()).isEqualTo(1);
        assertThat(r.locationsDeleted()).isEqualTo(1);
        assertThat(store.openDuty(db, 9L)).isEmpty();
        assertThat(store.endDuty(db, fresh.id(), now, "SELF", "Suresh")).isTrue();
        assertThat(store.endDuty(db, fresh.id(), now, "SELF", "Suresh")).as("only once").isFalse();
        assertThat(store.deleteLocationsOfDuty(db, fresh.id())).isEqualTo(2);
    }

    @Test
    void dailyHelpIsSharedByFlatsAndVisitsAreCounted() {
        long id = store.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), "Sunita Devi", "9876543210",
                "MAID", "527318", "ACTIVE", 7L, null));
        assertThat(store.linkUnit(db, id, unit, "A-101", 7L)).isTrue();
        assertThat(store.linkUnit(db, id, unit, "A-101", 7L)).as("already linked").isFalse();
        String other = UUID.randomUUID().toString();
        store.linkUnit(db, id, other, "B-204", 8L);
        assertThat(store.helperByPhone(db, "9876543210")).isPresent();
        assertThat(store.activeHelperByCode(db, "527318")).isPresent();
        assertThat(store.searchActiveHelpers(db, "Dev")).hasSize(1);
        assertThat(store.searchActiveHelpers(db, "100%")).isEmpty();
        assertThat(store.helpersForUnits(db, Set.of(unit))).hasSize(1);
        assertThat(store.helperUnits(db, List.of(id)).get(id)).hasSize(2);
        assertThat(store.unitCount(db, unit)).isEqualTo(1);
        assertThat(store.gateCodeInUse(db, "527318")).isTrue();
        assertThat(store.setNotify(db, id, unit, false)).isTrue();

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        store.insertVisit(db, id, now.minusHours(15), "Gopal");
        assertThat(store.openVisits(db)).hasSize(1);
        assertThat(store.closeStaleVisits(db, now.minusHours(14), 14)).isEqualTo(1);
        store.insertVisit(db, id, now.minusHours(1), "Gopal");
        var open = store.openVisit(db, id).orElseThrow();
        assertThat(store.closeVisit(db, open.id(), now, "Gopal")).isTrue();
        assertThat(store.visitsBetween(db, List.of(id), now.minusDays(1), now.plusMinutes(1))).hasSize(2);

        assertThat(store.unlinkUnit(db, id, other)).isTrue();
        assertThat(store.linkedUnitCount(db, id)).isEqualTo(1);
        store.unlinkUnit(db, id, unit);
        store.removeHelper(db, id);
        assertThat(store.activeHelperByCode(db, "527318")).isEmpty();
        assertThat(store.gateCodeInUse(db, "527318")).as("code freed").isFalse();
        store.reactivateHelper(db, id, "Sunita", "COOK", "111222");
        assertThat(store.helperByPhone(db, "9876543210").orElseThrow().kind()).isEqualTo("COOK");
    }

    @Test
    void ratingsAndGatePasses() {
        long id = store.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), "Sunita Devi", "9876543210",
                "MAID", "527318", "ACTIVE", 7L, null));
        store.linkUnit(db, id, unit, "A-101", 7L);
        store.rate(db, id, 7L, 5);
        store.rate(db, id, 7L, 3);
        store.rate(db, id, 8L, 4);
        var rating = store.ratings(db, List.of(id), 7L).get(id);
        assertThat(rating.average()).isEqualTo(3.5);
        assertThat(rating.count()).isEqualTo(2);
        assertThat(rating.mine()).isEqualTo(3);
        assertThat(store.ratings(db, List.of(id), 9L).get(id).mine()).isNull();

        LocalDate today = LocalDate.now();
        for (LocalDate day : List.of(today, today, today.plusDays(1))) {
            store.insertGatePass(db, new GatePassRow(0, UUID.randomUUID().toString(), id, unit, "A-101", "2 bags", day,
                    "Asha"), 7L);
        }
        var open = store.openGatePasses(db, List.of(id), today);
        assertThat(open).hasSize(3);
        assertThat(store.cancelGatePass(db, open.get(0).publicId(), Set.of("other"))).isFalse();
        assertThat(store.cancelGatePass(db, open.get(0).publicId(), Set.of(unit))).isTrue();
        assertThat(store.useGatePasses(db, id, today, LocalDateTime.now(), "Gopal")).isEqualTo(1);
        assertThat(store.openGatePasses(db, List.of(id), today)).extracting(GatePassRow::validOn)
                .containsExactly(today.plusDays(1));
    }

    @Test
    void whenATenantLeavesTheirCodesVehiclesAndDailyHelpGoToo() {
        long shared = store.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), "Sunita", "9876543210",
                "MAID", "527318", "ACTIVE", 9L, null));
        store.linkUnit(db, shared, unit, "A-101", 9L);
        store.linkUnit(db, shared, UUID.randomUUID().toString(), "B-204", 8L);
        long onlyHere = store.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), "Ravi", "9876543211",
                "DRIVER", "111111", "ACTIVE", 9L, null));
        store.linkUnit(db, onlyHere, unit, "A-101", 9L);
        store.insertGatePass(db, new GatePassRow(0, UUID.randomUUID().toString(), shared, unit, "A-101", "2 bags",
                LocalDate.now(), "Dev"), 9L);
        db.update("INSERT INTO visitor_passes (public_id, code, unit_public_id, unit_label, created_by_user_id, "
                + "created_by_name, guest_name, valid_from, valid_until) VALUES (UUID(), '123456', :u, 'A-101', 9, 'Dev', "
                + "'Guest', NOW(), DATE_ADD(NOW(), INTERVAL 5 HOUR))", new MapSqlParameterSource("u", unit));
        db.update("INSERT INTO resident_vehicles (public_id, unit_public_id, unit_label, plate, vehicle_type, "
                + "added_by_user_id) VALUES (UUID(), :u, 'A-101', 'UP32AB1234', 'CAR', 9)",
                new MapSqlParameterSource("u", unit));

        SocietyMembershipRepository memberships = mock(SocietyMembershipRepository.class);
        when(memberships.findInSocietyForUnits(any(), any(), any())).thenReturn(List.of());
        SocietyMembership tenant = SocietyMembership.builder().publicId("t").role(SocietyRole.TENANT)
                .status(MembershipStatus.APPROVED).unitPublicId(unit).user(User.builder().userId(9L).build())
                .society(Society.builder().societyId(1L).dbName(dbName).build()).build();
        new HouseholdMoves(memberships, mock(SocietyInvitationRepository.class), jdbc).moveOut(tenant, null);

        assertThat(count("visitor_passes WHERE status = 'CANCELLED'")).isEqualTo(1);
        assertThat(count("gate_passes WHERE status = 'CANCELLED'")).isEqualTo(1);
        assertThat(count("resident_vehicles")).isZero();
        assertThat(store.activeHelperByCode(db, "527318")).as("still works in B-204").isPresent();
        assertThat(store.activeHelperByCode(db, "111111")).isEmpty();
        assertThat(store.helpersForUnits(db, Set.of(unit))).isEmpty();
    }

    private int count(String from) {
        return db.queryForObject("SELECT COUNT(*) FROM " + from, new MapSqlParameterSource(), Integer.class);
    }

    @Test
    void postsPollsVotesAndComments() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        String pollId = UUID.randomUUID().toString();
        long poll = community.insertPost(db, new PostRow(0, pollId, "POLL", "Which day?", "", 7L, "Asha", "B-204",
                "VISIBLE", null, false, now.plusDays(3), null, null, 0, now));
        community.insertOption(db, poll, 1, "31 Dec");
        community.insertOption(db, poll, 2, "1 Jan");
        var options = community.options(db, List.of(poll)).get(poll);
        community.vote(db, poll, 7L, options.get(0).id());
        community.vote(db, poll, 7L, options.get(1).id());
        community.vote(db, poll, 8L, options.get(1).id());
        assertThat(community.voteCounts(db, List.of(poll)).get(options.get(1).id())).isEqualTo(2);
        assertThat(community.myVotes(db, List.of(poll), 7L)).containsEntry(poll, options.get(1).id());

        String heldId = UUID.randomUUID().toString();
        community.insertPost(db, new PostRow(0, heldId, "POST", null, "you idiot", 8L, "Rahul", null, "HELD",
                "Held: abusive words", false, null, null, null, 0, now.plusSeconds(1)));
        assertThat(community.feed(db, null, 7L, false, 0, 30)).extracting(PostRow::publicId).containsExactly(pollId);
        assertThat(community.feed(db, null, 8L, false, 0, 30)).hasSize(2);
        String eventId = UUID.randomUUID().toString();
        LocalDateTime eventAt = LocalDateTime.now().plusDays(3).truncatedTo(ChronoUnit.SECONDS);
        long event = community.insertPost(db, new PostRow(0, eventId, "EVENT", "Lohri", "", 7L, "Asha", null,
                "VISIBLE", null, false, null, eventAt, "Main lawn", 0, LocalDateTime.now().minusDays(1)));
        community.setComing(db, event, 7L, true);
        community.setComing(db, event, 7L, true);
        community.setComing(db, event, 8L, true);
        assertThat(community.guestCounts(db, List.of(event))).containsEntry(event, 2);
        community.setComing(db, event, 7L, false);
        assertThat(community.myEvents(db, List.of(event), 7L)).isEmpty();
        assertThat(community.myEvents(db, List.of(event), 8L)).containsExactly(event);
        assertThat(community.feed(db, "EVENT", 7L, false, 0, 30)).extracting(PostRow::eventAt).containsExactly(eventAt);
        assertThat(community.updatePost(db, event, Set.of("VISIBLE"), "status = 'DELETED'", new MapSqlParameterSource()))
                .isTrue();

        assertThat(community.held(db, 10)).hasSize(1);
        assertThat(community.updatePost(db, poll, Set.of("VISIBLE"), "pinned = :pin",
                new MapSqlParameterSource("pin", true))).isTrue();
        assertThat(community.feed(db, "POLL", 7L, false, 0, 30).get(0).pinned()).isTrue();

        community.insertComment(db, new CommentRow(0, UUID.randomUUID().toString(), poll, 8L, "Rahul", null, "31st please",
                "VISIBLE", now));
        String heldComment = UUID.randomUUID().toString();
        community.insertComment(db, new CommentRow(0, heldComment, poll, 8L, "Rahul", null, "bc", "HELD", now));
        community.refreshCommentCount(db, poll);
        assertThat(community.post(db, pollId).orElseThrow().commentCount()).isEqualTo(1);
        assertThat(community.comments(db, poll)).hasSize(2);
        assertThat(community.heldComments(db, 10)).hasSize(1);
        long heldCommentId = community.comment(db, heldComment).orElseThrow().id();
        assertThat(community.updateComment(db, heldCommentId, Set.of("HELD"), "HIDDEN")).isTrue();
        assertThat(community.commentsByAuthorSince(db, 8L, now.minusMinutes(1))).isEqualTo(2);
        assertThat(community.postsByAuthorSince(db, 7L, now.minusMinutes(1))).isEqualTo(1);
    }

    @Test
    void theAuditLogIsWrittenAndTrimmed() {
        db.update("INSERT INTO society_audit_log (actor_user_id, actor_name, actor_role, action, target_type, target_id, "
                        + "detail, created_at) VALUES (1, 'Admin', 'SOCIETY_ADMIN', 'BLOCK_ADDED', 'BLOCK', 'b-1', 'x', :at)",
                new MapSqlParameterSource("at", LocalDateTime.now().minusDays(500)));
        db.update("INSERT INTO society_audit_log (actor_user_id, actor_name, actor_role, action, target_type) "
                + "VALUES (1, 'Admin', 'SOCIETY_ADMIN', 'POST_HIDDEN', 'POST')", new MapSqlParameterSource());
        assertThat(SocietyAuditService.deleteOlderThan(db, LocalDateTime.now().minusDays(400))).isEqualTo(1);
        Integer left = db.queryForObject("SELECT COUNT(*) FROM society_audit_log", new MapSqlParameterSource(), Integer.class);
        assertThat(left).isEqualTo(1);
    }
}

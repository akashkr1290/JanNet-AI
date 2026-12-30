package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateMedia;
import com.jannetai.backend.society.gate.GateService;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateSweep;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.guard.GuardDeskService;
import com.jannetai.backend.society.guard.GuardStore;
import com.jannetai.backend.society.guard.RoundService;
import com.jannetai.backend.society.guard.dto.GuardDtos.RoundResponse;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.DutyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The guard's tools (society migration V10) against a real society database, as the society's own MySQL user.
 * Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyGuardMysqlTest {

    private static final long ADMIN = 1L;
    private static final long GUARD = 5L;
    private static final long NEXT = 6L;

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private NamedParameterJdbcTemplate db;
    private String dbName;
    private final String a101 = UUID.randomUUID().toString();
    private final String b204 = UUID.randomUUID().toString();
    private final SocietyAlerts alerts = mock(SocietyAlerts.class);
    private final DutyService duty = mock(DutyService.class);
    private final GateMedia media = mock(GateMedia.class);
    private GateService gate;
    private GuardDeskService desk;
    private RoundService rounds;

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(), "SOCIETY_PROVISIONER_USERNAME not set: society MySQL test skipped");
        SocietyProperties properties = new SocietyProperties();
        properties.setDbHost(env("DB_HOST", "localhost"));
        properties.setDbPort(Integer.parseInt(env("DB_PORT", "3306")));
        properties.setProvisionerUsername(user);
        properties.setProvisionerPassword(env("SOCIETY_PROVISIONER_PASSWORD", ""));
        properties.setCredentialSecret("test-only-society-credential-secret-32-bytes-plus");
        SocietyCredentials credentials = new SocietyCredentials(properties);
        provisioner = new SocietyProvisioner(properties, credentials);
        registry = new SocietyDataSourceRegistry(properties, credentials);
        jdbc = new SocietyJdbc(registry);
        dbName = SocietyNames.dbNameFor("it_u_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);
        db.update("INSERT INTO blocks (public_id, name) VALUES (:id, 'A')", new MapSqlParameterSource("id", UUID.randomUUID().toString()));
        unit(a101, "A-101");
        unit(b204, "B-204");

        UserRepository users = mock(UserRepository.class);
        when(users.findById(any())).thenAnswer(i -> Optional.of(User.builder().userId(i.getArgument(0))
                .fullName("Person " + i.getArgument(0)).mobileNumber("9800000000").build()));
        GateAccess access = new GateAccess(mock(SocietyMembershipRepository.class), users);
        GateStore gateStore = new GateStore();
        GuardStore store = new GuardStore();
        SocietyAudit audit = mock(SocietyAudit.class);
        gate = new GateService(jdbc, gateStore, media, access, alerts);
        desk = new GuardDeskService(jdbc, store, gateStore, gate, access, media, duty, alerts, audit,
                mock(SocietyRateLimiter.class));
        rounds = new RoundService(jdbc, store, access, audit);
        enterAs(GUARD, SocietyRole.GUARD);
    }

    private void unit(String id, String label) {
        db.update("INSERT INTO units (public_id, block_id, label) SELECT :id, MIN(block_id), :label FROM blocks",
                new MapSqlParameterSource("id", id).addValue("label", label));
    }

    @AfterEach
    void tearDown() {
        SocietyContext.clear();
        if (registry != null) {
            registry.destroy();
        }
        if (provisioner != null) {
            provisioner.dropForTests(dbName);
        }
    }

    private void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "s", "Demo Greens", dbName, userId, Set.of(roles)));
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private List<GateEntryResponse> rohanFor(String... flats) {
        return gate.logVisitors("DELIVERY", "Rohan", "9876543210", 1, "UP32AB1234", "BIKE", "Swiggy", List.of(flats), null);
    }

    @Test
    void oneDeliveryForTwoFlatsIsAskedTwiceAndGoesOutOnce() {
        List<GateEntryResponse> both = rohanFor(a101, b204, a101);
        assertThat(both).extracting(GateEntryResponse::unitLabel).containsExactly("A-101", "B-204");
        both.forEach(e -> gate.guardDecision(e.entryId(), "LET_IN", "Said yes"));
        assertThat(desk.shift().inToday()).isEqualTo(1);
        gate.markExit(both.get(0).entryId());
        assertThat(gate.desk().inside()).isEmpty();
        assertThat(desk.shift().outToday()).isEqualTo(1);
        assertThatThrownBy(() -> gate.logVisitors("GUEST", "Ravi", null, 1, null, null, null, List.of(a101, b204), null))
                .hasMessageContaining("several flats");
        assertThatThrownBy(() -> gate.logVisitors("DELIVERY", "Ravi", null, 1, null, null, null, List.of(), null))
                .hasMessageContaining("Choose the flat");
    }

    @Test
    void aVisitorWhoCameBeforeIsKnownByTheMobileNumber() {
        assertThat(desk.known("98765 43210").found()).isFalse();
        rohanFor(a101);
        var known = desk.known("+91 9876543210");
        assertThat(known.visitorName()).isEqualTo("Rohan");
        assertThat(known.company()).isEqualTo("Swiggy");
        assertThat(known.unitLabel()).isEqualTo("A-101");
        assertThat(known.blockedReason()).isNull();
    }

    @Test
    void searchFindsFlatNameMobileAndVehicle() {
        rohanFor(b204);
        db.update("INSERT INTO resident_vehicles (public_id, unit_public_id, unit_label, plate, vehicle_type, added_by_user_id, "
                + "created_at) VALUES (UUID(), :u, 'A-101', 'DL3CAF0001', 'CAR', 7, NOW())", new MapSqlParameterSource("u", a101));
        for (String text : List.of("b-20", "roh", "swig", "65432", "up 32 ab")) {
            assertThat(desk.search(text).entries()).as(text).hasSize(1);
        }
        assertThat(desk.search("3caf").vehicles()).hasSize(1);
        assertThat(desk.search("a-101").vehicles()).hasSize(1);
        assertThat(desk.search("100%").entries()).isEmpty();
        assertThat(desk.search("%%").entries()).isEmpty();
        assertThatThrownBy(() -> desk.search("a")).hasMessageContaining("at least 2");
    }

    @Test
    void theNextGuardReadsTheHandoverOnce() {
        rohanFor(a101);
        var note = desk.handOver("Lift B is stopped");
        assertThat(note.waiting()).isEqualTo(1);
        verify(duty).end();
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.GUARD)), eq(GUARD), any(), contains("Lift B is stopped"));
        assertThat(desk.shift().handover()).isNull(); // my own note
        enterAs(NEXT, SocietyRole.GUARD);
        assertThat(desk.shift().handover().note()).isEqualTo("Lift B is stopped");
        assertThat(desk.seen(note.handoverId()).handover()).isNull();
        assertThat(desk.handovers().get(0).seenByName()).isEqualTo("Person 6");
    }

    @Test
    void theAdminIsToldAboutAReportAndClosesIt() {
        var report = desk.report("Back gate", "The lock is broken", null);
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(GUARD), any(), contains("lock is broken"));
        assertThat(report.canClose()).isFalse();
        assertThatThrownBy(() -> desk.closeReport(report.reportId(), null)).isInstanceOf(ResponseStatusException.class);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(desk.reports().get(0).canClose()).isTrue();
        assertThat(desk.closeReport(report.reportId(), "New lock").status()).isEqualTo("DONE");
        verify(alerts).alertUser(eq(GUARD), any(), contains("New lock"));
        assertThatThrownBy(() -> desk.closeReport(report.reportId(), null)).hasMessageContaining("already done");
        desk.handOver(null);
        verify(duty, never()).end(); // the admin has no duty
    }

    @Test
    void aRoundStartsWithTheFirstPointAndEndsWithTheLast() {
        assertThatThrownBy(() -> rounds.addPoint("Back gate")).isInstanceOf(ResponseStatusException.class);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(rounds::sheetLink).hasMessageContaining("Add a point first");
        rounds.addPoint("Back gate");
        rounds.addPoint("Pump room");
        assertThatThrownBy(() -> rounds.addPoint("back GATE")).hasMessageContaining("already");
        String page = rounds.openSheet(rounds.sheetLink().path().replace(RoundService.PUBLIC_PATH, ""));
        assertThat(page).contains("Back gate", "Pump room", "<svg");
        assertThatThrownBy(() -> rounds.openSheet("nope")).hasMessageContaining("expired");
        List<String> codes = db.queryForList("SELECT token FROM round_points ORDER BY point_id",
                new MapSqlParameterSource(), String.class).stream().map(t -> "MYNIVJAN-P:" + t).toList();

        enterAs(GUARD, SocietyRole.GUARD);
        assertThat(rounds.current().roundId()).isNull();
        assertThat(rounds.current().total()).isEqualTo(2);
        RoundResponse first = rounds.scan(codes.get(1));
        assertThat(first.done()).isEqualTo(1);
        assertThat(first.endedAt()).isNull();
        assertThatThrownBy(() -> rounds.scan(codes.get(1))).hasMessageContaining("already done");
        assertThatThrownBy(() -> rounds.scan("482913")).hasMessageContaining("not a round point");
        assertThat(rounds.scan(codes.get(0)).endedAt()).isNotNull();
        assertThat(rounds.current().roundId()).isNull();

        rounds.scan(codes.get(0));
        rounds.end();
        assertThat(rounds.history()).extracting(RoundResponse::done).containsExactly(1, 2);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        rounds.removePoint(rounds.points().get(0).pointId());
        assertThat(rounds.points()).hasSize(1);
        assertThat(rounds.history().get(1).points()).hasSize(2);
    }

    @Test
    void residentsCannotUseTheTools() {
        enterAs(9L, SocietyRole.OWNER);
        assertThatThrownBy(() -> desk.search("rohan")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> desk.known("9876543210")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(rounds::history).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void oldNotesRoundsAndDoneReportsAreDeleted() {
        desk.report(null, "Still open", null);
        var done = desk.report(null, "Done long ago", null);
        desk.handOver(null);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        desk.closeReport(done.reportId(), null);
        new GateSweep(jdbc, new GateStore(), media, 90, 30).run(dbName, LocalDateTime.now().plusDays(91));
        assertThat(desk.reports()).hasSize(1);
        assertThat(desk.handovers()).isEmpty();
    }
}

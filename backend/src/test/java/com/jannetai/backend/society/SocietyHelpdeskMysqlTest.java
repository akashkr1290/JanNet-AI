package com.jannetai.backend.society;

import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.HelpdeskCategoryService;
import com.jannetai.backend.society.helpdesk.HelpdeskStatus;
import com.jannetai.backend.society.helpdesk.HelpdeskStore;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.ComplaintRow;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.NewComplaint;
import com.jannetai.backend.society.helpdesk.HelpdeskSweep;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import com.jannetai.backend.society.helpdesk.dto.SaveCategoryRequest;
import com.jannetai.backend.storage.StoredObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

/**
 * Helpdesk SQL (society migration V2) against a real society database, as the
 * society's own MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyHelpdeskMysqlTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private HelpdeskStore store;
    private NamedParameterJdbcTemplate db;
    private String dbName;

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(),
                "SOCIETY_PROVISIONER_USERNAME not set: society MySQL test skipped");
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
        store = new HelpdeskStore();
        dbName = SocietyNames.dbNameFor("it_h_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);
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

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private long file(long userId, HelpdeskStatus status, String category, LocalDateTime createdAt, LocalDateTime dueAt) {
        return store.insertComplaint(db, new NewComplaint(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "A-101", "FLAT", userId, UUID.randomUUID().toString(), "Asha", "Kitchen tap leaking", status, category,
                category == null ? null : "AI", category, new BigDecimal("0.910"), "Tap leaks", null, dueAt, createdAt));
    }

    private ComplaintRow byId(long id) {
        String publicId = db.queryForObject("SELECT public_id FROM complaints WHERE complaint_id = :id",
                new MapSqlParameterSource("id", id), String.class);
        return store.findByPublicId(db, publicId).orElseThrow();
    }

    @Test
    void defaultCategoriesAreSeededWithTimeLimits() {
        assertThat(store.categories(db)).extracting(c -> c.code())
                .containsExactly("PLUMBING", "ELECTRICAL", "LIFT", "CLEANING", "SECURITY", "PARKING", "WATER", "OTHER");
        assertThat(store.category(db, "LIFT")).hasValueSatisfying(c -> assertThat(c.slaHours()).isEqualTo(8));
    }

    @Test
    void complaintRoundTripsWithPhotosHistoryAndGuardedUpdates() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        long id = file(7L, HelpdeskStatus.OPEN, "PLUMBING", now, now.plusHours(24));
        ComplaintRow row = byId(id);
        assertThat(row.categoryName()).isEqualTo("Plumbing");
        assertThat(row.aiConfidence()).isEqualByComparingTo("0.910");
        assertThat(row.createdAt()).isEqualTo(now);

        store.insertMedia(db, id, "BEFORE", new StoredObject("society/s/helpdesk/x/a.jpg", "image/jpeg", 1234), 7L, now);
        store.insertEvent(db, id, 7L, "RESIDENT", "FILED", null, HelpdeskStatus.OPEN, null, now);
        assertThat(store.media(db, id)).singleElement().satisfies(m -> assertThat(m.kind()).isEqualTo("BEFORE"));
        assertThat(store.events(db, id)).singleElement().satisfies(e -> assertThat(e.toStatus()).isEqualTo("OPEN"));

        boolean assigned = store.update(db, id, EnumSet.of(HelpdeskStatus.OPEN),
                "status = 'ASSIGNED', assigned_worker_membership_id = :m, assigned_worker_user_id = :u, "
                        + "assigned_worker_name = :n, assigned_at = :now, updated_at = :now",
                new MapSqlParameterSource("m", "w-1").addValue("u", 55L).addValue("n", "Ramesh").addValue("now", now));
        assertThat(assigned).isTrue();
        boolean again = store.update(db, id, EnumSet.of(HelpdeskStatus.OPEN), "status = 'CANCELLED'",
                new MapSqlParameterSource());
        assertThat(again).as("guarded by the expected status").isFalse();

        assertThat(store.listFiledBy(db, 7L, HelpdeskStatus.ACTIVE)).hasSize(1);
        assertThat(store.listFiledBy(db, 8L, HelpdeskStatus.ACTIVE)).isEmpty();
        assertThat(store.listForWorker(db, 55L, HelpdeskStatus.WITH_WORKER)).hasSize(1);
        assertThat(store.openJobCounts(db)).containsEntry("w-1", 1);
    }

    @Test
    void queuePutsNeedsCategoryFirstAndTradesAreReplaced() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        long open = file(7L, HelpdeskStatus.OPEN, "LIFT", now.minusHours(2), now.plusHours(6));
        long needs = file(8L, HelpdeskStatus.NEEDS_CATEGORY, null, now, null);
        List<ComplaintRow> queue = store.listByStatus(db, HelpdeskStatus.ACTIVE, false);
        assertThat(queue).extracting(ComplaintRow::id).containsExactly(needs, open);
        assertThat(store.listByStatus(db, HelpdeskStatus.ACTIVE, true)).isEmpty();

        store.replaceTrades(db, "w-1", List.of("PLUMBING", "WATER"));
        store.replaceTrades(db, "w-1", List.of("LIFT"));
        assertThat(store.trades(db)).containsEntry("w-1", List.of("LIFT"));
    }

    @Test
    void sweepEscalatesOverdueOnceAndClosesOldFixes() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        long late = file(7L, HelpdeskStatus.OPEN, "LIFT", now.minusHours(10), now.minusHours(2));
        long fixed = file(7L, HelpdeskStatus.OPEN, "PLUMBING", now.minusDays(5), now.plusHours(1));
        store.update(db, fixed, EnumSet.of(HelpdeskStatus.OPEN), "status = 'RESOLVED', resolved_at = :t",
                new MapSqlParameterSource("t", now.minusDays(4)));

        HelpdeskSweep sweep = new HelpdeskSweep(jdbc, store, 3);
        HelpdeskSweep.Result first = sweep.run(dbName, now);
        assertThat(first.escalated()).extracting(ComplaintRow::id).containsExactly(late);
        assertThat(first.autoClosed()).extracting(ComplaintRow::id).containsExactly(fixed);
        assertThat(byId(fixed).status()).isEqualTo(HelpdeskStatus.CLOSED);
        assertThat(byId(fixed).closedBy()).isEqualTo("AUTO");
        assertThat(byId(late).escalatedAt()).isEqualTo(now);
        assertThat(store.listByStatus(db, HelpdeskStatus.ACTIVE, true)).extracting(ComplaintRow::id).containsExactly(late);

        HelpdeskSweep.Result second = sweep.run(dbName, now.plusMinutes(15));
        assertThat(second.escalated()).isEmpty();
        assertThat(second.autoClosed()).isEmpty();
    }

    private HelpdeskCategoryService categoryService() {
        SocietyContext.set(new SocietyContext.CurrentSociety(1L, "s", "Demo Greens", dbName, 3L,
                Set.of(SocietyRole.SOCIETY_ADMIN)));
        return new HelpdeskCategoryService(jdbc, store, mock(SocietyAudit.class));
    }

    private static void assertConflict(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void theAdminAddsChangesAndRemovesCategories() {
        HelpdeskCategoryService service = categoryService();
        String code = service.add(new SaveCategoryRequest(" Pest  control ", 48)).code();
        assertThat(code).matches("C_[0-9A-F]{12}");
        assertThat(store.categories(db)).extracting(c -> c.name()).endsWith("Water supply", "Pest control", "Other");
        assertConflict(() -> service.add(new SaveCategoryRequest("pest CONTROL", 24)));
        assertConflict(() -> service.change("LIFT", new SaveCategoryRequest("Pest control", 8)));

        service.change("LIFT", new SaveCategoryRequest("Lift and escalator", 6));
        assertThat(store.category(db, "LIFT")).contains(new HelpdeskCategoryResponse("LIFT", "Lift and escalator", 6));
        store.replaceTrades(db, "w-1", List.of(code, "LIFT"));
        assertThat(store.trades(db)).containsEntry("w-1", List.of("LIFT", code));
        assertThat(store.tradeNames(db)).containsEntry("w-1", List.of("Lift and escalator", "Pest control"));

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        long id = file(7L, HelpdeskStatus.OPEN, code, now, now.plusHours(48));
        assertConflict(() -> service.remove(code));
        store.update(db, id, EnumSet.of(HelpdeskStatus.OPEN), "status = 'CANCELLED'", new MapSqlParameterSource());
        service.remove(code);
        assertThat(store.category(db, code)).isEmpty();
        assertThat(store.trades(db)).containsEntry("w-1", List.of("LIFT"));
        assertThat(byId(id).categoryName()).as("old complaints keep their category").isEqualTo("Pest control");

        assertThat(service.add(new SaveCategoryRequest("Pest control", 24)).code()).as("switched on again").isEqualTo(code);
        assertThat(store.category(db, code)).hasValueSatisfying(c -> assertThat(c.slaHours()).isEqualTo(24));
    }

    @Test
    void otherStaysAndTheListHasALimit() {
        HelpdeskCategoryService service = categoryService();
        assertConflict(() -> service.remove("OTHER"));
        assertConflict(() -> service.change("OTHER", new SaveCategoryRequest("Anything", 72)));
        assertThat(service.change("OTHER", new SaveCategoryRequest("Other", 96)).slaHours()).isEqualTo(96);
        assertThatThrownBy(() -> service.add(new SaveCategoryRequest("12 / 3", 24)))
                .isInstanceOf(IllegalArgumentException.class);
        for (int i = 9; i <= 20; i++) {
            service.add(new SaveCategoryRequest("Work type " + i, 24));
        }
        assertConflict(() -> service.add(new SaveCategoryRequest("One too many", 24)));

        SocietyContext.set(new SocietyContext.CurrentSociety(1L, "s", "Demo Greens", dbName, 4L,
                Set.of(SocietyRole.MAINTENANCE)));
        assertThatThrownBy(() -> service.remove("LIFT")).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}

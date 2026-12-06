package com.jannetai.backend.society;

import com.jannetai.backend.society.gate.GateMedia;
import com.jannetai.backend.society.gate.GateStatus;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.BlockRow;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.gate.GateStore.SosRow;
import com.jannetai.backend.society.gate.GateStore.VehicleRow;
import com.jannetai.backend.society.gate.GateSweep;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

/**
 * Gate SQL (society migration V3) against a real society database, as the
 * society's own MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyGateMysqlTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private GateStore store;
    private NamedParameterJdbcTemplate db;
    private String dbName;
    private String unit;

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
        store = new GateStore();
        dbName = SocietyNames.dbNameFor("it_g_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);
        unit = UUID.randomUUID().toString();
        db.update("INSERT INTO units (public_id, label) VALUES (:id, 'A-101')", new MapSqlParameterSource("id", unit));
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

    private String log(GateStatus status, String plate, String photoKey, LocalDateTime at) {
        String id = UUID.randomUUID().toString();
        store.insertEntry(db, new NewEntry(id, "DELIVERY", "Ravi", "9123456780", 1, plate, plate == null ? null : "BIKE",
                "Swiggy", unit, "A-101", status, status == GateStatus.INSIDE ? "RESIDENT" : null, null, photoKey, 5L,
                "Gopal", status == GateStatus.INSIDE ? at : null, at));
        return id;
    }

    @Test
    void flatsAreFoundByTheirId() {
        assertThat(store.unit(db, unit)).hasValueSatisfying(u -> assertThat(u.label()).isEqualTo("A-101"));
        assertThat(store.unit(db, UUID.randomUUID().toString())).isEmpty();
    }

    @Test
    void registerRowsRoundTripAndOnlyOneAnswerWins() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        String id = log(GateStatus.WAITING, "UP32AB1234", null, now);
        EntryRow row = store.findEntry(db, id).orElseThrow();
        assertThat(row.status()).isEqualTo(GateStatus.WAITING);
        assertThat(row.createdAt()).isEqualTo(now);
        assertThat(row.company()).isEqualTo("Swiggy");

        boolean approved = store.updateEntry(db, row.id(), EnumSet.of(GateStatus.WAITING),
                "status = 'INSIDE', approved_via = 'RESIDENT', entered_at = :now, decided_by_user_id = :by, "
                        + "decided_by_name = :name, decided_at = :now, updated_at = :now",
                new MapSqlParameterSource("now", now).addValue("by", 7L).addValue("name", "Asha"));
        assertThat(approved).isTrue();
        boolean denied = store.updateEntry(db, row.id(), EnumSet.of(GateStatus.WAITING), "status = 'DENIED'",
                new MapSqlParameterSource());
        assertThat(denied).as("guarded by the expected status").isFalse();

        assertThat(store.insideWithPlate(db, "UP32AB1234")).hasValueSatisfying(e -> assertThat(e.id()).isEqualTo(row.id()));
        assertThat(store.entriesWithStatus(db, GateStatus.OPEN, 10)).hasSize(1);
        assertThat(store.entriesBetween(db, now.minusMinutes(1), now.plusMinutes(1), 10)).hasSize(1);
        assertThat(store.entriesForUnits(db, Set.of(unit), EnumSet.of(GateStatus.WAITING), now.minusDays(1), 10)).isEmpty();
        assertThat(store.entriesForUnits(db, Set.of(unit), null, now.minusDays(1), 10)).hasSize(1);
        assertThat(store.entriesForUnits(db, Set.of(), null, now.minusDays(1), 10)).isEmpty();
    }

    @Test
    void codesAreUsedOnce() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        PassRow pass = new PassRow(0, UUID.randomUUID().toString(), "048213", unit, "A-101", 7L, "Asha", "Meera",
                "GUEST", 2, null, now, now.plusHours(3), "ACTIVE", null, now);
        long passId = store.insertPass(db, pass);
        assertThat(store.activePassesWithCode(db, "048213")).singleElement()
                .satisfies(p -> assertThat(p.code()).isEqualTo("048213"));
        assertThat(store.countActivePassesBy(db, 7L)).isEqualTo(1);
        assertThat(store.updateActivePass(db, passId, "status = 'USED', used_at = :now",
                new MapSqlParameterSource("now", now))).isTrue();
        assertThat(store.updateActivePass(db, passId, "status = 'USED', used_at = :now",
                new MapSqlParameterSource("now", now))).isFalse();
        assertThat(store.activePassesWithCode(db, "048213")).isEmpty();
        assertThat(store.passesBy(db, 7L, now.minusDays(1), 10)).singleElement()
                .satisfies(p -> assertThat(p.status()).isEqualTo("USED"));
    }

    @Test
    void aPlateIsListedOnceInTheSociety() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        VehicleRow car = new VehicleRow(0, UUID.randomUUID().toString(), unit, "A-101", "UP32AB1234", "CAR", "White Swift",
                7L, now);
        assertThat(store.insertVehicle(db, car)).isTrue();
        VehicleRow again = new VehicleRow(0, UUID.randomUUID().toString(), unit, "A-101", "UP32AB1234", "CAR", null, 8L, now);
        assertThat(store.insertVehicle(db, again)).isFalse();
        assertThat(store.findVehicleByPlate(db, "UP32AB1234")).isPresent();
        assertThat(store.vehiclesForUnits(db, List.of(unit))).hasSize(1);
        store.deleteVehicle(db, store.findVehicle(db, car.publicId()).orElseThrow().id());
        assertThat(store.allVehicles(db, 10)).isEmpty();
    }

    @Test
    void blocksMatchByPhoneOrPlate() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        BlockRow block = new BlockRow(0, UUID.randomUUID().toString(), "Raju", "9123456780", null, "Stole a cycle", 1L, now);
        store.insertBlock(db, block);
        assertThat(store.matchingBlock(db, "9123456780", null)).isPresent();
        assertThat(store.matchingBlock(db, "9123456780", "UP32AB1234")).isPresent();
        assertThat(store.matchingBlock(db, null, "UP32AB1234")).isEmpty();
        assertThat(store.matchingBlock(db, null, null)).isEmpty();
        store.removeBlock(db, store.findActiveBlock(db, block.publicId()).orElseThrow().id(), now);
        assertThat(store.matchingBlock(db, "9123456780", null)).isEmpty();
        assertThat(store.activeBlocks(db)).isEmpty();
    }

    @Test
    void sosIsGuardedByStatus() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        SosRow alert = new SosRow(0, UUID.randomUUID().toString(), 7L, "Asha", "OWNER", "A-101", "Smoke", "OPEN",
                null, null, null, null, null, now);
        store.insertSos(db, alert);
        long id = store.findSos(db, alert.publicId()).orElseThrow().id();
        assertThat(store.updateSos(db, id, Set.of("OPEN"), "status = 'ACKNOWLEDGED', acknowledged_by_name = :n, "
                + "acknowledged_at = :now", new MapSqlParameterSource("n", "Gopal").addValue("now", now))).isTrue();
        assertThat(store.updateSos(db, id, Set.of("OPEN"), "status = 'ACKNOWLEDGED'", new MapSqlParameterSource())).isFalse();
        assertThat(store.sosWithStatus(db, Set.of("OPEN", "ACKNOWLEDGED"), 10)).hasSize(1);
        assertThat(store.sosBy(db, 7L, 10)).hasSize(1);
    }

    @Test
    void sweepMarksUnansweredExpiresCodesAndDeletesOldRows() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        String unanswered = log(GateStatus.WAITING, null, null, now.minusMinutes(45));
        String fresh = log(GateStatus.WAITING, null, null, now.minusMinutes(5));
        String old = log(GateStatus.LEFT, null, null, now.minusDays(91));
        String oldWithPhoto = log(GateStatus.LEFT, null, "society/s/gate/x/p.jpg", now.minusDays(95));
        store.insertPass(db, new PassRow(0, UUID.randomUUID().toString(), "111111", unit, "A-101", 7L, "Asha", "Meera",
                "GUEST", 1, null, now.minusHours(5), now.minusHours(1), "ACTIVE", null, now.minusHours(5)));

        GateMedia media = mock(GateMedia.class);
        org.mockito.Mockito.when(media.delete("society/s/gate/x/p.jpg")).thenReturn(true);
        GateSweep.Result r = new GateSweep(jdbc, store, media, 90, 30).run(dbName, now);

        assertThat(r.noAnswer()).isEqualTo(1);
        assertThat(r.expiredPasses()).isEqualTo(1);
        assertThat(r.photosDeleted()).isEqualTo(1);
        assertThat(r.entriesDeleted()).isEqualTo(2);
        assertThat(store.findEntry(db, unanswered)).hasValueSatisfying(e -> assertThat(e.status()).isEqualTo(GateStatus.NO_ANSWER));
        assertThat(store.findEntry(db, fresh)).hasValueSatisfying(e -> assertThat(e.status()).isEqualTo(GateStatus.WAITING));
        assertThat(store.findEntry(db, old)).isEmpty();
        assertThat(store.findEntry(db, oldWithPhoto)).isEmpty();
        assertThat(store.activePassesWithCode(db, "111111")).isEmpty();
    }
}

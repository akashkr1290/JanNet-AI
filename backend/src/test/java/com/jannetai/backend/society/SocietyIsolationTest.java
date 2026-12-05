package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.SocietyRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * JanNet Society release gate: one society can never reach another society's
 * data, nor the platform database, nor change any schema.
 *
 * <p>Runs against a real MySQL 8 with an account that may create databases
 * and users. CI sets SOCIETY_PROVISIONER_USERNAME / SOCIETY_PROVISIONER_PASSWORD
 * (backend-ci.yml); on a laptop:
 * <pre>
 * SOCIETY_PROVISIONER_USERNAME=root SOCIETY_PROVISIONER_PASSWORD=&lt;MYSQL_ROOT_PASSWORD&gt; \
 *   DB_HOST=127.0.0.1 DB_PORT=3307 mvn -q test -Dtest=SocietyIsolationTest
 * </pre>
 * Without those variables the test is skipped (reported as skipped, not passed).
 * It creates two throw-away society databases and drops them afterwards.
 */
class SocietyIsolationTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProperties properties;
    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private String dbA;
    private String dbB;

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(),
                "SOCIETY_PROVISIONER_USERNAME not set: society isolation test skipped");
        properties = new SocietyProperties();
        properties.setDbHost(env("DB_HOST", "localhost"));
        properties.setDbPort(Integer.parseInt(env("DB_PORT", "3306")));
        properties.setProvisionerUsername(user);
        properties.setProvisionerPassword(env("SOCIETY_PROVISIONER_PASSWORD", ""));
        properties.setCredentialSecret(SECRET);
        SocietyCredentials credentials = new SocietyCredentials(properties);
        provisioner = new SocietyProvisioner(properties, credentials);
        registry = new SocietyDataSourceRegistry(properties, credentials);
        jdbc = new SocietyJdbc(registry);

        String run = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        dbA = SocietyNames.dbNameFor("it_a_" + run);
        dbB = SocietyNames.dbNameFor("it_b_" + run);
        provisioner.provisionNew(dbA);
        provisioner.provisionNew(dbB);
    }

    @AfterEach
    void tearDown() {
        SocietyContext.clear();
        if (registry != null) {
            registry.destroy();
        }
        if (provisioner != null) {
            provisioner.dropForTests(dbA);
            provisioner.dropForTests(dbB);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static void addBlock(NamedParameterJdbcTemplate db, String name) {
        db.update("INSERT INTO blocks (public_id, name) VALUES (:id, :name)",
                new MapSqlParameterSource(Map.of("id", UUID.randomUUID().toString(), "name", name)));
    }

    private static int blockCount(NamedParameterJdbcTemplate db) {
        Integer count = db.queryForObject("SELECT COUNT(*) FROM blocks", Map.of(), Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    void schemaIsCreatedInEverySocietyDatabase() {
        assertThat(blockCount(jdbc.forDatabase(dbA))).isZero();
        Integer units = jdbc.forDatabase(dbB).queryForObject("SELECT COUNT(*) FROM units", Map.of(), Integer.class);
        assertThat(units).isZero();
    }

    @Test
    void dataWrittenInOneSocietyIsInvisibleInAnother() {
        addBlock(jdbc.forDatabase(dbA), "Tower A");
        assertThat(blockCount(jdbc.forDatabase(dbA))).isEqualTo(1);
        assertThat(blockCount(jdbc.forDatabase(dbB))).isZero();
    }

    @Test
    void requestContextDecidesWhichDatabaseIsUsed() {
        addBlock(jdbc.forDatabase(dbA), "Tower A");
        SocietyContext.set(new CurrentSociety(1L, "a", "A", dbA, 7L, Set.of(SocietyRole.OWNER)));
        assertThat(blockCount(jdbc.current())).isEqualTo(1);
        SocietyContext.set(new CurrentSociety(2L, "b", "B", dbB, 7L, Set.of(SocietyRole.OWNER)));
        assertThat(blockCount(jdbc.current())).isZero();
    }

    @Test
    void societyUserCannotReadAnotherSocietyDatabaseEvenByName() {
        addBlock(jdbc.forDatabase(dbB), "Tower B");
        assertThatThrownBy(() -> jdbc.forDatabase(dbA)
                .queryForObject("SELECT COUNT(*) FROM `" + dbB + "`.blocks", Map.of(), Integer.class))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("denied");
    }

    @Test
    void societyUserCannotReadThePlatformDatabase() {
        String platformDb = env("DB_NAME", "jannet_ai");
        assertThatThrownBy(() -> jdbc.forDatabase(dbA)
                .queryForObject("SELECT COUNT(*) FROM `" + platformDb + "`.users", Map.of(), Integer.class))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("denied");
    }

    @Test
    void societyUserCannotChangeTheSchema() {
        assertThatThrownBy(() -> jdbc.forDatabase(dbA).getJdbcTemplate()
                .execute("CREATE TABLE sneaky (id INT)"))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("denied");
        assertThatThrownBy(() -> jdbc.forDatabase(dbA).getJdbcTemplate()
                .execute("DROP TABLE blocks"))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("denied");
    }

    @Test
    void societyUserCannotTouchMigrationHistory() {
        assertThatThrownBy(() -> jdbc.forDatabase(dbA).getJdbcTemplate()
                .update("DELETE FROM " + SocietyProvisioner.HISTORY_TABLE))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("denied");
    }

    @Test
    void newSocietyNeverAdoptsAnExistingDatabase() {
        assertThatThrownBy(() -> provisioner.provisionNew(dbA))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void provisioningAgainIsSafe() {
        addBlock(jdbc.forDatabase(dbA), "Tower A");
        assertThat(provisioner.provision(dbA)).isZero();
        assertThat(blockCount(jdbc.forDatabase(dbA))).isEqualTo(1);
    }
}

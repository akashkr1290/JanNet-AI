package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.CreateUnitRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.entity.SocietyRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Blocks and units against a real society database, as the society's own
 * MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyStructureMysqlTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyStructureService service;
    private String db;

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
        service = new SocietyStructureService(new SocietyJdbc(registry));
        db = SocietyNames.dbNameFor("it_s_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(db);
        SocietyContext.set(new CurrentSociety(1L, "s", "Test", db, 7L, Set.of(SocietyRole.SOCIETY_ADMIN)));
    }

    @AfterEach
    void tearDown() {
        SocietyContext.clear();
        if (registry != null) {
            registry.destroy();
        }
        if (provisioner != null) {
            provisioner.dropForTests(db);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @Test
    void generatorCreatesFlatsAndSkipsExistingOnes() {
        var block = service.createBlock(new CreateBlockRequest("Tower A", null));
        var first = service.generate(new GenerateUnitsRequest(UnitLabelGenerator.Mode.FLOORS, block.blockId(), "A-",
                1, 2, 2, null, null, null));
        assertThat(first.created()).isEqualTo(4);
        var again = service.generate(new GenerateUnitsRequest(UnitLabelGenerator.Mode.FLOORS, block.blockId(), "A-",
                1, 3, 2, null, null, null));
        assertThat(again.created()).isEqualTo(2);
        assertThat(again.skipped()).isEqualTo(4);
        assertThat(service.units(block.blockId(), null)).extracting(u -> u.label())
                .containsExactly("A-101", "A-102", "A-201", "A-202", "A-301", "A-302");
        assertThat(service.blocks()).singleElement().satisfies(b -> assertThat(b.unitCount()).isEqualTo(6));
    }

    @Test
    void csvImportCreatesMissingBlocksInOneTransaction() {
        var result = service.importCsv(new ImportUnitsRequest("""
                label,block,type,floor
                B-101,Tower B,FLAT,1
                B-102,Tower B,FLAT,1
                V-1,,VILLA,
                """));
        assertThat(result.created()).isEqualTo(3);
        assertThat(result.blocksCreated()).isEqualTo(1);
        assertThat(service.units(null, "V-")).singleElement().satisfies(u -> {
            assertThat(u.unitType()).isEqualTo("VILLA");
            assertThat(u.blockName()).isNull();
        });
    }

    @Test
    void duplicateBlockOrFlatIsAConflict() {
        service.createBlock(new CreateBlockRequest("Tower A", "TOWER"));
        assertThatThrownBy(() -> service.createBlock(new CreateBlockRequest("Tower A", "TOWER")))
                .isInstanceOf(ResponseStatusException.class);
        service.createUnit(new CreateUnitRequest(null, "G-1", "SHOP", 0));
        assertThatThrownBy(() -> service.createUnit(new CreateUnitRequest(null, "g-1", "SHOP", 0)))
                .isInstanceOf(ResponseStatusException.class);
    }
}

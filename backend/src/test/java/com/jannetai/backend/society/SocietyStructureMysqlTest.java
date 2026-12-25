package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.CreateUnitRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.dto.UpdateBlockRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Blocks and units against a real society database, as the society's own
 * MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyStructureMysqlTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyStructureService service;
    private SocietyJdbc jdbc;
    private SocietyMembershipRepository memberships;
    private SocietyAudit audit;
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
        jdbc = new SocietyJdbc(registry);
        memberships = mock(SocietyMembershipRepository.class);
        audit = mock(SocietyAudit.class);
        service = new SocietyStructureService(jdbc, memberships, audit);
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

    @Test
    void aNewFlatNumberIsShownInTheListsInUse() {
        var tower = service.createBlock(new CreateBlockRequest("Tower A", null));
        var flat = service.createUnit(new CreateUnitRequest(null, "A-11", "FLAT", 1));
        service.createUnit(new CreateUnitRequest(null, "A-102", "FLAT", 1));
        addVehicleAndCode(flat.unitId(), "A-11");

        service.updateUnit(flat.unitId(), new UpdateUnitRequest(tower.blockId(), " A-101 ", "SHOP", 0));

        assertThat(service.units(tower.blockId(), null)).singleElement().satisfies(u -> {
            assertThat(u.label()).isEqualTo("A-101");
            assertThat(u.unitType()).isEqualTo("SHOP");
            assertThat(u.floor()).isZero();
            assertThat(u.residents()).isZero();
        });
        assertThat(service.units("none", null)).extracting(u -> u.label()).containsExactly("A-102");
        assertThat(texts("SELECT unit_label FROM resident_vehicles")).containsExactly("A-101");
        assertThat(texts("SELECT unit_label FROM visitor_passes")).containsExactly("A-101");
        verify(memberships).changeUnitLabel(1L, flat.unitId(), "A-101");
        verify(audit).record("UNIT_CHANGED", "UNIT", flat.unitId(), "A-11 -> A-101");

        assertThatThrownBy(() -> service.updateUnit(flat.unitId(), new UpdateUnitRequest(null, "a-102", "FLAT", 1)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("already exists");
        assertThatThrownBy(() -> service.updateUnit(UUID.randomUUID().toString(),
                new UpdateUnitRequest(null, "A-103", "FLAT", 1)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Unit not found");
    }

    @Test
    void aFlatIsDeletedOnlyWhenNobodyLivesInItOrAskedToJoin() {
        var flat = service.createUnit(new CreateUnitRequest(null, "A-101", "FLAT", 1));
        addVehicleAndCode(flat.unitId(), "A-101");

        when(memberships.countBySociety_SocietyIdAndUnitPublicIdAndStatus(1L, flat.unitId(), MembershipStatus.APPROVED))
                .thenReturn(2L);
        assertThatThrownBy(() -> service.deleteUnit(flat.unitId())).hasMessageContaining("Somebody lives in this unit");
        when(memberships.countBySociety_SocietyIdAndUnitPublicIdAndStatus(1L, flat.unitId(), MembershipStatus.APPROVED))
                .thenReturn(0L);
        when(memberships.countBySociety_SocietyIdAndUnitPublicIdAndStatus(1L, flat.unitId(), MembershipStatus.PENDING))
                .thenReturn(1L);
        assertThatThrownBy(() -> service.deleteUnit(flat.unitId())).hasMessageContaining("Decide the request first");
        assertThat(service.units(null, null)).hasSize(1);
        assertThat(texts("SELECT plate FROM resident_vehicles")).hasSize(1);
        verify(audit, never()).record(eq("UNIT_DELETED"), anyString(), anyString(), any());

        when(memberships.countBySociety_SocietyIdAndUnitPublicIdAndStatus(1L, flat.unitId(), MembershipStatus.PENDING))
                .thenReturn(0L);
        service.deleteUnit(flat.unitId());
        assertThat(service.units(null, null)).isEmpty();
        assertThat(texts("SELECT plate FROM resident_vehicles")).isEmpty();
        assertThat(texts("SELECT status FROM visitor_passes")).containsExactly("CANCELLED");
        verify(audit).record("UNIT_DELETED", "UNIT", flat.unitId(), "A-101");
    }

    @Test
    void aBlockIsRenamedAndDeletedOnlyWhenEmpty() {
        var block = service.createBlock(new CreateBlockRequest("Tower A", "TOWER"));
        service.createBlock(new CreateBlockRequest("Tower B", "TOWER"));
        var flat = service.createUnit(new CreateUnitRequest(block.blockId(), "A-101", "FLAT", 1));

        assertThatThrownBy(() -> service.updateBlock(block.blockId(), new UpdateBlockRequest("Tower B", "TOWER")))
                .hasMessageContaining("already exists");
        service.updateBlock(block.blockId(), new UpdateBlockRequest("Lane 1", "LANE"));
        assertThat(service.blocks()).extracting(b -> b.name()).containsExactly("Lane 1", "Tower B");

        assertThatThrownBy(() -> service.deleteBlock(block.blockId())).hasMessageContaining("still has units");
        service.deleteUnit(flat.unitId());
        service.deleteBlock(block.blockId());
        assertThat(service.blocks()).extracting(b -> b.name()).containsExactly("Tower B");
    }

    private void addVehicleAndCode(String unitId, String label) {
        jdbc.current().update("INSERT INTO resident_vehicles (public_id, unit_public_id, unit_label, plate, "
                + "added_by_user_id) VALUES (UUID(), :u, :l, 'UP32AB1234', 7)", Map.of("u", unitId, "l", label));
        jdbc.current().update("INSERT INTO visitor_passes (public_id, code, unit_public_id, unit_label, "
                + "created_by_user_id, created_by_name, guest_name, valid_from, valid_until) VALUES (UUID(), '123456', "
                + ":u, :l, 7, 'Asha', 'Ravi', NOW(), NOW() + INTERVAL 1 DAY)", Map.of("u", unitId, "l", label));
    }

    private java.util.List<String> texts(String sql) {
        return jdbc.current().queryForList(sql, Map.of(), String.class);
    }
}

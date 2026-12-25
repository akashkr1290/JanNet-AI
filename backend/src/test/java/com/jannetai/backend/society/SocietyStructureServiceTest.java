package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.dto.UpdateBlockRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Permission and validation rules; the SQL itself is exercised against MySQL in SocietyIsolationTest. */
@ExtendWith(MockitoExtension.class)
class SocietyStructureServiceTest {

    @Mock private SocietyJdbc societyJdbc;
    @Mock private SocietyMembershipRepository membershipRepository;
    @Mock private SocietyAudit audit;

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    private static void enterAs(SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "s", "Demo Greens", "jn_soc_demo_greens", 7L, Set.of(roles)));
    }

    @Test
    void withoutASocietyTokenNothingIsReadable() {
        SocietyStructureService service = new SocietyStructureService(societyJdbc, membershipRepository, audit);
        assertThatThrownBy(service::blocks)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(societyJdbc);
    }

    @Test
    void residentsCannotAddBlocksOrUnits() {
        enterAs(SocietyRole.OWNER, SocietyRole.GUARD);
        SocietyStructureService service = new SocietyStructureService(societyJdbc, membershipRepository, audit);
        assertThatThrownBy(() -> service.createBlock(new CreateBlockRequest("Tower A", null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.importCsv(new ImportUnitsRequest("A-101")))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(societyJdbc);
    }

    @Test
    void onlyTheSocietyAdminChangesOrDeletes() {
        enterAs(SocietyRole.OWNER, SocietyRole.MAINTENANCE);
        SocietyStructureService service = new SocietyStructureService(societyJdbc, membershipRepository, audit);
        for (Runnable call : List.<Runnable>of(
                () -> service.updateBlock("b", new UpdateBlockRequest("Tower A", "TOWER")),
                () -> service.deleteBlock("b"),
                () -> service.updateUnit("u", new UpdateUnitRequest(null, "A-101", "FLAT", 1)),
                () -> service.deleteUnit("u"))) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        }
        verifyNoInteractions(societyJdbc, membershipRepository, audit);
    }

    @Test
    void badCsvSavesNothingAndListsTheProblems() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        SocietyStructureService service = new SocietyStructureService(societyJdbc, membershipRepository, audit);
        var result = service.importCsv(new ImportUnitsRequest("A-101,Tower A,HOUSE,1"));
        assertThat(result.created()).isZero();
        assertThat(result.errors()).containsExactly("Line 1: type must be FLAT, VILLA, SHOP or OTHER");
        verify(societyJdbc, never()).inTransaction(any());
    }

    @Test
    void generatorNeedsItsNumbers() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        SocietyStructureService service = new SocietyStructureService(societyJdbc, membershipRepository, audit);
        GenerateUnitsRequest missing = new GenerateUnitsRequest(UnitLabelGenerator.Mode.FLOORS, null, "A-",
                1, null, 4, null, null, null);
        assertThatThrownBy(() -> service.generate(missing)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("To floor is required");
        verifyNoInteractions(societyJdbc);
    }
}

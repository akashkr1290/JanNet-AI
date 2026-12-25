package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.dto.ComplaintActions;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HelpdeskRulesTest {

    @Test
    void numberIsPaddedToFourDigits() {
        assertThat(HelpdeskRules.number(42)).isEqualTo("HD-0042");
        assertThat(HelpdeskRules.number(12345)).isEqualTo("HD-12345");
    }

    @Test
    void titleIsTheFirstLineCutAtEightyCharacters() {
        assertThat(HelpdeskRules.title("  Tap leaking\nsince morning ")).isEqualTo("Tap leaking");
        String longText = "x".repeat(100);
        assertThat(HelpdeskRules.title(longText)).hasSize(80).endsWith("...");
    }

    @Test
    void descriptionMustBeFiveToTwoThousandCharacters() {
        assertThat(HelpdeskRules.cleanDescription("  नल टपक रहा है  ")).isEqualTo("नल टपक रहा है");
        assertThatThrownBy(() -> HelpdeskRules.cleanDescription("tap")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HelpdeskRules.cleanDescription(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HelpdeskRules.cleanDescription("y".repeat(2001)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void locationIsFlatOrCommon() {
        assertThat(HelpdeskRules.cleanLocation(" flat ")).isEqualTo("FLAT");
        assertThat(HelpdeskRules.cleanLocation("COMMON")).isEqualTo("COMMON");
        assertThatThrownBy(() -> HelpdeskRules.cleanLocation("ROOF")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void wrongStatusIsAConflict() {
        assertThatThrownBy(() -> HelpdeskRules.requireStatus(HelpdeskStatus.CLOSED,
                EnumSet.of(HelpdeskStatus.RESOLVED), "close"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void onlyTheResidentWhoFiledItClosesOrReopensAResolvedComplaint() {
        Set<SocietyRole> admin = Set.of(SocietyRole.SOCIETY_ADMIN);
        ComplaintActions forAdmin = HelpdeskRules.actionsFor(HelpdeskStatus.RESOLVED, false, false, admin);
        assertThat(forAdmin.canClose()).isFalse();
        assertThat(forAdmin.canReopen()).isFalse();
        ComplaintActions forResident = HelpdeskRules.actionsFor(HelpdeskStatus.RESOLVED, true, false,
                Set.of(SocietyRole.OWNER));
        assertThat(forResident.canClose()).isTrue();
        assertThat(forResident.canReopen()).isTrue();
        assertThat(forResident.canAssign()).isFalse();
    }

    @Test
    void staffAssignsAndWorkerStartsAndResolves() {
        Set<SocietyRole> maintenance = Set.of(SocietyRole.MAINTENANCE);
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.NEEDS_CATEGORY, false, false, maintenance).canSetCategory()).isTrue();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.NEEDS_CATEGORY, false, false, maintenance).canAssign()).isFalse();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.OPEN, false, false, maintenance).canAssign()).isTrue();
        Set<SocietyRole> worker = Set.of(SocietyRole.WORKER);
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.ASSIGNED, false, true, worker).canStart()).isTrue();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.IN_PROGRESS, false, true, worker).canResolve()).isTrue();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.IN_PROGRESS, false, false, worker).canResolve()).isFalse();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.OPEN, true, false, Set.of(SocietyRole.TENANT)).canCancel()).isTrue();
        assertThat(HelpdeskRules.actionsFor(HelpdeskStatus.ASSIGNED, true, false, Set.of(SocietyRole.TENANT)).canCancel()).isFalse();
    }

    @Test
    void rightTradeWithFewestOpenJobsIsSuggested() {
        var options = HelpdeskRules.rankWorkers(List.of(
                new HelpdeskRules.WorkerCandidate("w-suresh", "Suresh", List.of("PLUMBING", "WATER"), List.of(), 2),
                new HelpdeskRules.WorkerCandidate("w-anil", "Anil", List.of("ELECTRICAL"), List.of(), 0),
                new HelpdeskRules.WorkerCandidate("w-ramesh", "Ramesh", List.of("PLUMBING"), List.of(), 0),
                new HelpdeskRules.WorkerCandidate("w-imran", "Imran", List.of("PLUMBING"), List.of(), 1)), "PLUMBING");
        assertThat(options).extracting(o -> o.name()).containsExactly("Ramesh", "Imran", "Suresh", "Anil");
        assertThat(options).filteredOn(o -> o.suggested()).singleElement()
                .satisfies(o -> assertThat(o.membershipId()).isEqualTo("w-ramesh"));
        assertThat(options.get(3).matchesCategory()).isFalse();
    }

    @Test
    void nobodyIsSuggestedWhenNoWorkerHasTheTrade() {
        var options = HelpdeskRules.rankWorkers(List.of(
                new HelpdeskRules.WorkerCandidate("w-anil", "Anil", List.of("ELECTRICAL"), List.of(), 0)), "LIFT");
        assertThat(options).singleElement().satisfies(o -> assertThat(o.suggested()).isFalse());
        assertThat(HelpdeskRules.rankWorkers(List.of(), "LIFT")).isEmpty();
    }
}

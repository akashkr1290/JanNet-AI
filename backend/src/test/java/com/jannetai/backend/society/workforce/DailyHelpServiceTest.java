package com.jannetai.backend.society.workforce;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.BlockRow;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperUnitRow;
import com.jannetai.backend.society.workforce.WorkforceStore.VisitRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DailyHelpServiceTest {

    static final long OWNER = 7L;
    static final long OTHER = 8L;
    static final long GUARD = 5L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String OTHER_UNIT = "22222222-2222-2222-2222-222222222222";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock WorkforceStore store;
    @Mock GateStore gateStore;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAlerts alerts;
    @Mock SocietyAudit audit;
    @Mock SocietyRateLimiter rateLimiter;

    DailyHelpService service;
    HelperRow sunita = new HelperRow(4L, "h-1", "Sunita Devi", "9876543210", "MAID", "527318", "ACTIVE", OWNER,
            LocalDateTime.now());

    @BeforeEach
    void setUp() {
        service = new DailyHelpService(societyJdbc, store, gateStore, new GateAccess(membershipRepository, userRepository),
                alerts, audit, rateLimiter);
        when(societyJdbc.current()).thenReturn(db);
        User owner = User.builder().userId(OWNER).fullName("Asha").build();
        User other = User.builder().userId(OTHER).fullName("Rahul").build();
        when(userRepository.findById(GUARD)).thenReturn(Optional.of(User.builder().userId(GUARD).fullName("Gopal").build()));
        SocietyMembership ownerFlat = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").user(owner).build();
        SocietyMembership otherFlat = SocietyMembership.builder().publicId("m-2").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(OTHER_UNIT).unitLabel("B-204").user(other).build();
        when(membershipRepository.findForUserInSociety(OWNER, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(ownerFlat));
        when(membershipRepository.findForUserInSociety(OTHER, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(otherFlat));
        when(membershipRepository.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(UNIT)))
                .thenReturn(List.of(ownerFlat));
        when(gateStore.matchingBlock(any(), any(), any())).thenReturn(Optional.empty());
        when(store.helper(db, "h-1")).thenReturn(Optional.of(sunita));
        when(store.helpersByIds(eq(db), anyCollection())).thenReturn(List.of(sunita));
        when(store.helperUnits(eq(db), anyCollection())).thenReturn(Map.of(4L, List.of(new HelperUnitRow(4L, UNIT, "A-101", true))));
        when(store.visitsBetween(eq(db), anyCollection(), any(), any())).thenReturn(List.of());
        when(store.openVisit(eq(db), anyLong())).thenReturn(Optional.empty());
        when(store.gateCodeInUse(eq(db), anyString())).thenReturn(false);
        when(store.linkUnit(eq(db), anyLong(), anyString(), anyString(), anyLong())).thenReturn(true);
        when(store.insertHelper(eq(db), any())).thenReturn(4L);
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc", "Demo Greens", "jn_soc_demo_greens", userId, Set.of(roles)));
    }

    @Test
    void aNewPersonGetsAGateCodeAndIsLinkedToTheFlat() {
        enterAs(OWNER, SocietyRole.OWNER);
        when(store.helperByPhone(db, "9876543210")).thenReturn(Optional.empty());

        var added = service.add(UNIT, "Sunita Devi", "+91 98765 43210", "maid");

        ArgumentCaptor<HelperRow> row = ArgumentCaptor.forClass(HelperRow.class);
        verify(store).insertHelper(eq(db), row.capture());
        assertThat(row.getValue().phone()).isEqualTo("9876543210");
        assertThat(row.getValue().kind()).isEqualTo("MAID");
        assertThat(row.getValue().gateCode()).matches("[0-9]{6}");
        verify(store).linkUnit(db, 4L, UNIT, "A-101", OWNER);
        verify(rateLimiter).check(SocietyRateLimiter.Action.DAILY_HELP_ADD);
        assertThat(added.flats()).extracting(f -> f.unitLabel()).containsExactly("A-101");
        assertThat(added.gateCode()).isEqualTo("527318");
    }

    @Test
    void theSameMobileNumberIsLinkedNotAddedTwice() {
        enterAs(OWNER, SocietyRole.OWNER);
        when(store.helperByPhone(db, "9876543210")).thenReturn(Optional.of(sunita));
        service.add(UNIT, "Sunita", "9876543210", "MAID");
        verify(store, never()).insertHelper(any(), any());
        verify(store).linkUnit(db, 4L, UNIT, "A-101", OWNER);

        when(store.linkUnit(eq(db), anyLong(), anyString(), anyString(), anyLong())).thenReturn(false);
        assertThatThrownBy(() -> service.add(UNIT, "Sunita", "9876543210", "MAID"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Already added");
    }

    @Test
    void blockedNumbersAndOtherFlatsAreRefused() {
        enterAs(OWNER, SocietyRole.OWNER);
        when(gateStore.matchingBlock(db, "9876543210", null)).thenReturn(Optional.of(
                new BlockRow(1L, "b-1", null, "9876543210", null, "Theft complaint", 1L, LocalDateTime.now())));
        assertThatThrownBy(() -> service.add(UNIT, "Sunita", "9876543210", "MAID"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Theft complaint");
        assertThatThrownBy(() -> service.add(OTHER_UNIT, "Sunita", "9876543210", "MAID"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void markingInTellsTheFlatsThatWantIt() {
        enterAs(GUARD, SocietyRole.GUARD);
        service.markIn("h-1");
        verify(store).insertVisit(eq(db), eq(4L), any(), eq("Gopal"));
        ArgumentCaptor<Collection<Long>> users = ArgumentCaptor.forClass(Collection.class);
        verify(alerts).alertUsers(users.capture(), anyString(), anyString());
        assertThat(users.getValue()).containsExactly(OWNER);
        verify(audit).record(eq("DAILY_HELP_IN"), eq("DAILY_HELP"), eq("h-1"), anyString());

        when(store.openVisit(db, 4L)).thenReturn(Optional.of(new VisitRow(9L, 4L, LocalDateTime.now(), "Gopal", null, null)));
        assertThatThrownBy(() -> service.markIn("h-1")).hasMessageContaining("already inside");
    }

    @Test
    void starsAndGatePassesAreForThePeopleOfTheFlat() {
        enterAs(OWNER, SocietyRole.OWNER);
        service.rate("h-1", 4);
        verify(store).rate(db, 4L, OWNER, 4);
        assertThatThrownBy(() -> service.rate("h-1", 6)).isInstanceOf(IllegalArgumentException.class);
        service.addPass("h-1", UNIT, "2 bags of old clothes", null);
        verify(store).insertGatePass(eq(db), any(), eq(OWNER));
        assertThatThrownBy(() -> service.addPass("h-1", UNIT, "TV", LocalDate.now().plusDays(20)))
                .isInstanceOf(IllegalArgumentException.class);

        enterAs(OTHER, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.rate("h-1", 1)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.addPass("h-1", OTHER_UNIT, "TV", null)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void residentsCannotMarkPeopleIn() {
        enterAs(OWNER, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.markIn("h-1")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void theGuardFindsByCodeOrName() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.activeHelperByCode(db, "527318")).thenReturn(Optional.of(sunita));
        assertThat(service.lookup("527 318")).singleElement()
                .satisfies(h -> assertThat(h.flats()).containsExactly("A-101"));
        service.lookup("Sun");
        verify(store).searchActiveHelpers(db, "Sun");
        assertThatThrownBy(() -> service.lookup("S")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void attendanceIsOnlyForLinkedFlatsAndTheDesk() {
        enterAs(OTHER, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.attendance("h-1", "2026-12")).isInstanceOf(ResponseStatusException.class);

        enterAs(OWNER, SocietyRole.OWNER);
        LocalDateTime dec5 = LocalDateTime.of(2026, 12, 5, 2, 35);
        when(store.visitsBetween(eq(db), anyCollection(), any(), any())).thenReturn(List.of(
                new VisitRow(2L, 4L, dec5, "Gopal", dec5.plusHours(3), "Gopal"),
                new VisitRow(1L, 4L, dec5.minusDays(1), "Gopal", null, null)));
        var month = service.attendance("h-1", "2026-12");
        assertThat(month.daysPresent()).isEqualTo(2);
        assertThat(month.month()).isEqualTo("2026-12");
        assertThatThrownBy(() -> service.attendance("h-1", "Dec")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void removingFromTheLastFlatRemovesTheCode() {
        enterAs(OWNER, SocietyRole.OWNER);
        when(store.unlinkUnit(db, 4L, UNIT)).thenReturn(true);
        when(store.linkedUnitCount(db, 4L)).thenReturn(0);
        service.removeFromFlat("h-1", UNIT);
        verify(store).removeHelper(db, 4L);
        verify(audit).record(eq("DAILY_HELP_REMOVED"), eq("DAILY_HELP"), eq("h-1"), anyString());
    }

    @Test
    void aFlatHasAtMostTenDailyHelp() {
        enterAs(OWNER, SocietyRole.OWNER);
        when(store.unitCount(db, UNIT)).thenReturn(10);
        assertThatThrownBy(() -> service.add(UNIT, "Kamla", "9123456780", "COOK"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("at most 10");
        verify(store, never()).insertHelper(any(), any());
    }
}

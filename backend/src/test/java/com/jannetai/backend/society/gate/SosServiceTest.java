package com.jannetai.backend.society.gate;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.SosRow;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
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
class SosServiceTest {

    static final long GUARD = 5L;
    static final long RESIDENT = 7L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String ALERT = "77777777-7777-7777-7777-777777777777";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAlerts alerts;
    @Mock SocietyRateLimiter rateLimiter;

    SosService service;

    @BeforeEach
    void setUp() {
        service = new SosService(societyJdbc, store, new GateAccess(membershipRepository, userRepository), alerts,
                rateLimiter);
        when(societyJdbc.current()).thenReturn(db);
        User resident = new User();
        resident.setFullName("Asha Kumari");
        when(userRepository.findById(RESIDENT)).thenReturn(Optional.of(resident));
        User guard = new User();
        guard.setFullName("Gopal Singh");
        when(userRepository.findById(GUARD)).thenReturn(Optional.of(guard));
        SocietyMembership owner = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(owner));
        when(store.findSos(eq(db), anyString())).thenAnswer(inv -> Optional.of(alert("OPEN")));
        when(store.updateSos(eq(db), anyLong(), anyCollection(), anyString(), any())).thenReturn(true);
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static SosRow alert(String status) {
        return new SosRow(8L, ALERT, RESIDENT, "Asha Kumari", "OWNER", "A-101", "Smoke in the corridor", status,
                null, null, null, null, null, LocalDateTime.now());
    }

    @Test
    void residentRaisesAnSosAndTheGateIsAlerted() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        service.raise(" Smoke in the corridor ");
        ArgumentCaptor<SosRow> saved = ArgumentCaptor.forClass(SosRow.class);
        verify(store).insertSos(eq(db), saved.capture());
        assertThat(saved.getValue().unitLabel()).isEqualTo("A-101");
        assertThat(saved.getValue().raisedByRole()).isEqualTo("OWNER");
        assertThat(saved.getValue().message()).isEqualTo("Smoke in the corridor");
        verify(alerts).alertRoles(eq(1L), eq(GateRules.DESK), eq(RESIDENT), eq("Demo Greens: SOS"),
                eq("SOS from Asha Kumari at A-101: Smoke in the corridor. Open MyNivjan and respond now."));
    }

    @Test
    void thePeopleOfTheHomeAreToldToo() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        User son = new User();
        son.setUserId(9L);
        User tenant = new User();
        tenant.setUserId(10L);
        when(membershipRepository.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(UNIT))).thenReturn(List.of(
                SocietyMembership.builder().role(SocietyRole.FAMILY).familyOf(com.jannetai.backend.society.entity.HouseSide.OWNER)
                        .user(son).unitPublicId(UNIT).build(),
                SocietyMembership.builder().role(SocietyRole.TENANT).user(tenant).unitPublicId(UNIT).build()));
        service.raise(null);
        verify(alerts).alertUsers(List.of(9L), "Demo Greens: SOS", "SOS from Asha Kumari at A-101. The guards are told too.");
    }

    @Test
    void pressingAgainReturnsTheOpenAlert() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.sosBy(db, RESIDENT, 5)).thenReturn(List.of(alert("ACKNOWLEDGED")));
        var r = service.raise(null);
        verify(store, never()).insertSos(any(), any());
        verify(alerts, never()).alertRoles(anyLong(), anyCollection(), anyLong(), anyString(), anyString());
        assertThat(r.status()).isEqualTo("ACKNOWLEDGED");
        assertThat(r.mine()).isTrue();
    }

    @Test
    void guardAcknowledgesAndTheResidentIsTold() {
        enterAs(GUARD, SocietyRole.GUARD);
        service.acknowledge(ALERT);
        verify(alerts).alertUser(RESIDENT, "Demo Greens: help is coming", "Gopal Singh saw your SOS and is on the way.");
    }

    @Test
    void secondResponseIsAConflict() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.updateSos(eq(db), anyLong(), anyCollection(), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.acknowledge(ALERT))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void residentsCannotResolve() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.resolve(ALERT, "ok"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void guardsSeeOpenAlertsResidentsOnlyTheirOwn() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.sosWithStatus(db, SosService.ACTIVE, 100)).thenReturn(List.of(alert("OPEN")));
        var forGuard = service.list();
        assertThat(forGuard).singleElement().satisfies(a -> {
            assertThat(a.canAcknowledge()).isTrue();
            assertThat(a.mine()).isFalse();
        });

        SocietyContext.clear();
        enterAs(RESIDENT, SocietyRole.OWNER);
        service.list();
        verify(store).sosBy(db, RESIDENT, 20);
    }
}

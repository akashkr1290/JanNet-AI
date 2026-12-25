package com.jannetai.backend.society.workforce;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.helpdesk.HelpdeskStore;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import com.jannetai.backend.society.workforce.WorkforceStore.DutyRow;
import com.jannetai.backend.society.workforce.WorkforceStore.LocationRow;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.LocationAck;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.WorkersLiveResponse;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DutyServiceTest {

    static final long WORKER = 9L;
    static final long GUARD = 5L;
    static final long RESIDENT = 7L;
    static final double LAT = 26.8467;
    static final double LNG = 80.9462;

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock WorkforceStore store;
    @Mock HelpdeskStore helpdeskStore;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock SocietyRepository societyRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAudit audit;

    DutyService service;
    SocietyMembership workerMembership;

    @BeforeEach
    void setUp() {
        service = new DutyService(societyJdbc, store, helpdeskStore, membershipRepository, societyRepository,
                new GateAccess(membershipRepository, userRepository), audit);
        when(societyJdbc.current()).thenReturn(db);
        User worker = User.builder().userId(WORKER).fullName("Ramesh Kumar").build();
        when(userRepository.findById(WORKER)).thenReturn(Optional.of(worker));
        when(userRepository.findById(GUARD)).thenReturn(Optional.of(User.builder().userId(GUARD).fullName("Gopal").build()));
        workerMembership = SocietyMembership.builder().publicId("m-worker").role(SocietyRole.WORKER)
                .status(MembershipStatus.APPROVED).user(worker).build();
        when(membershipRepository.findForUserInSociety(WORKER, 1L, MembershipStatus.APPROVED))
                .thenReturn(List.of(workerMembership));
        when(membershipRepository.findInSociety(1L, MembershipStatus.APPROVED)).thenReturn(List.of(workerMembership));
        Society society = Society.builder().societyId(1L).latitude(BigDecimal.valueOf(LAT)).longitude(BigDecimal.valueOf(LNG)).build();
        when(societyRepository.findById(1L)).thenReturn(Optional.of(society));
        when(store.setting(eq(db), anyString())).thenReturn(Optional.empty());
        when(store.openDuty(eq(db), anyLong())).thenReturn(Optional.empty());
        when(store.dutiesBetween(eq(db), anyLong(), any(), any())).thenReturn(List.of());
        when(helpdeskStore.openJobCounts(db)).thenReturn(Map.of("m-worker", 2));
        when(helpdeskStore.trades(db)).thenReturn(Map.of("m-worker", List.of("PLUMBING")));
        when(helpdeskStore.tradeNames(db)).thenReturn(Map.of("m-worker", List.of("Plumbing")));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc", "Demo Greens", "jn_soc_demo_greens", userId, Set.of(roles)));
    }

    static DutyRow openDuty(LocalDateTime startedAt) {
        return new DutyRow(3L, "d-1", WORKER, "m-worker", "Ramesh Kumar", "WORKER", startedAt, "SELF", "Ramesh Kumar",
                null, null, null);
    }

    @Test
    void startingDutyOutsideTheSocietyIsRefused() {
        enterAs(WORKER, SocietyRole.WORKER);
        assertThatThrownBy(() -> service.start(LAT + 0.01, LNG, 10d))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.start(null, null, null)).isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).insertDuty(any(), any());
    }

    @Test
    void startingDutyInsideRecordsItAndTheFirstPoint() {
        enterAs(WORKER, SocietyRole.WORKER);
        DutyRow started = openDuty(LocalDateTime.now());
        when(store.openDuty(db, WORKER)).thenReturn(Optional.empty(), Optional.of(started));
        when(store.dutiesBetween(eq(db), eq(WORKER), any(), any())).thenReturn(List.of(started));

        var status = service.start(LAT, LNG, 8d);

        ArgumentCaptor<DutyRow> duty = ArgumentCaptor.forClass(DutyRow.class);
        verify(store).insertDuty(eq(db), duty.capture());
        assertThat(duty.getValue().startedVia()).isEqualTo("SELF");
        assertThat(duty.getValue().membershipId()).isEqualTo("m-worker");
        verify(store).insertLocation(eq(db), any(LocationRow.class));
        assertThat(status.onDuty()).isTrue();
        assertThat(status.openJobs()).isEqualTo(2);
        assertThat(status.locationSharing()).isTrue();
    }

    @Test
    void residentsDoNotGoOnDuty() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of());
        assertThatThrownBy(() -> service.me()).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void locationIsKeptOnlyOnDutyInsideAndOnceAMinute() {
        enterAs(WORKER, SocietyRole.WORKER);
        LocationAck offDuty = service.reportLocation(LAT, LNG, 5d);
        assertThat(offDuty.stored()).isFalse();

        when(store.openDuty(db, WORKER)).thenReturn(Optional.of(openDuty(LocalDateTime.now().minusHours(1))));
        assertThat(service.reportLocation(LAT + 0.01, LNG, 5d).stored()).as("outside").isFalse();

        when(store.lastLocation(db, WORKER)).thenReturn(Optional.of(new LocationRow(3L, WORKER, LAT, LNG, 5,
                LocalDateTime.now().minusSeconds(20))));
        LocationAck tooSoon = service.reportLocation(LAT, LNG, 5d);
        assertThat(tooSoon.stored()).isFalse();
        assertThat(tooSoon.inside()).isTrue();

        when(store.lastLocation(db, WORKER)).thenReturn(Optional.of(new LocationRow(3L, WORKER, LAT, LNG, 5,
                LocalDateTime.now().minusMinutes(2))));
        assertThat(service.reportLocation(LAT, LNG, 5d).stored()).isTrue();
        verify(store).insertLocation(eq(db), any(LocationRow.class));
    }

    @Test
    void endingDutyDeletesItsPoints() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.openDuty(db, WORKER)).thenReturn(Optional.of(openDuty(LocalDateTime.now().minusHours(2))));
        service.end();
        verify(store).endDuty(eq(db), eq(3L), any(), eq("SELF"), eq("Ramesh Kumar"));
        verify(store).deleteLocationsOfDuty(db, 3L);
    }

    @Test
    void theGuardMarksStaffInAndItIsAudited() {
        enterAs(GUARD, SocietyRole.GUARD);
        service.guardMarkIn("m-worker");
        ArgumentCaptor<DutyRow> duty = ArgumentCaptor.forClass(DutyRow.class);
        verify(store).insertDuty(eq(db), duty.capture());
        assertThat(duty.getValue().startedVia()).isEqualTo("GUARD");
        assertThat(duty.getValue().startedByName()).isEqualTo("Gopal");
        verify(audit).record(eq("STAFF_IN"), eq("STAFF"), eq("m-worker"), anyString());

        assertThatThrownBy(() -> service.guardMarkIn("someone-else")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void theLiveMapShowsOnlyFreshPointsOfWorkersOnDuty() {
        enterAs(2L, SocietyRole.MAINTENANCE);
        when(store.openDuties(db)).thenReturn(List.of(openDuty(LocalDateTime.now().minusHours(1))));
        when(store.latestOnDuty(db)).thenReturn(Map.of(WORKER, new LocationRow(3L, WORKER, LAT, LNG, 6,
                LocalDateTime.now().minusMinutes(1))));

        WorkersLiveResponse live = service.workersLive();

        assertThat(live.onDuty()).isEqualTo(1);
        assertThat(live.workers()).singleElement().satisfies(w -> {
            assertThat(w.live()).isTrue();
            assertThat(w.latitude()).isEqualTo(LAT);
            assertThat(w.trades()).containsExactly("PLUMBING");
            assertThat(w.tradeNames()).containsExactly("Plumbing");
            assertThat(w.openJobs()).isEqualTo(2);
        });

        when(store.latestOnDuty(db)).thenReturn(Map.of(WORKER, new LocationRow(3L, WORKER, LAT, LNG, 6,
                LocalDateTime.now().minusMinutes(40))));
        assertThat(service.workersLive().workers().get(0).latitude()).as("stale point is not drawn").isNull();

        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.workersLive()).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void onlyTheSocietyAdminSetsTheBoundary() {
        enterAs(GUARD, SocietyRole.GUARD);
        assertThatThrownBy(() -> service.setGeofence(LAT, LNG, 300)).isInstanceOf(ResponseStatusException.class);

        enterAs(1L, SocietyRole.SOCIETY_ADMIN);
        service.setGeofence(LAT, LNG, 400);
        verify(store).putSetting(db, WorkforceRules.KEY_RADIUS, "400", 1L);
        verify(audit).record(eq("GEOFENCE_CHANGED"), eq("SOCIETY"), eq("soc"), anyString());
    }

    @Test
    void theAdminsBoundaryWinsOverTheSocietyLocation() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.setting(db, WorkforceRules.KEY_LAT)).thenReturn(Optional.of("26.9"));
        when(store.setting(db, WorkforceRules.KEY_LNG)).thenReturn(Optional.of("81.0"));
        when(store.setting(db, WorkforceRules.KEY_RADIUS)).thenReturn(Optional.of("500"));
        var fence = service.geofence();
        assertThat(fence.setByAdmin()).isTrue();
        assertThat(fence.radiusM()).isEqualTo(500);
        assertThat(fence.latitude()).isEqualTo(26.9);
    }
}

package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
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
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.COMPLAINT;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.ME;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.enterAs;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Maintenance team: queue, category, worker suggestion and assignment; Society Admin: worker trades. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HelpdeskMaintenanceServiceTest {

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock HelpdeskStore store;
    @Mock HelpdeskMedia media;
    @Mock HelpdeskCategorizer categorizer;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyNotifier notifier;

    HelpdeskService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new HelpdeskService(societyJdbc, store, media, categorizer, membershipRepository, userRepository,
                notifier);
        when(societyJdbc.current()).thenReturn(db);
        when(societyJdbc.inTransaction(any())).thenAnswer(inv ->
                ((Function<NamedParameterJdbcTemplate, Object>) inv.getArgument(0)).apply(db));
        when(store.categories(db)).thenReturn(List.of(new HelpdeskCategoryResponse("PLUMBING", "Plumbing", 24),
                new HelpdeskCategoryResponse("LIFT", "Lift", 8)));
        when(store.category(eq(db), anyString())).thenAnswer(inv -> store.categories(db).stream()
                .filter(c -> c.code().equals(inv.getArgument(1))).findFirst());
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);
        User ramesh = new User();
        ramesh.setUserId(55L);
        ramesh.setFullName("Ramesh");
        SocietyMembership worker = SocietyMembership.builder().publicId("w-1").role(SocietyRole.WORKER)
                .status(MembershipStatus.APPROVED).user(ramesh).build();
        SocietyMembership guard = SocietyMembership.builder().publicId("g-1").role(SocietyRole.GUARD)
                .status(MembershipStatus.APPROVED).user(new User()).build();
        when(membershipRepository.findInSociety(1L, MembershipStatus.APPROVED)).thenReturn(List.of(worker, guard));
        when(store.trades(db)).thenReturn(Map.of("w-1", List.of("PLUMBING")));
        when(store.tradeNames(db)).thenReturn(Map.of("w-1", List.of("Plumbing")));
        when(store.openJobCounts(db)).thenReturn(Map.of());
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    @Test
    void residentsAndWorkersCannotSeeTheQueue() {
        enterAs(ME, SocietyRole.OWNER, SocietyRole.WORKER);
        assertThatThrownBy(() -> service.queue(null, false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.assign(COMPLAINT, "w-1")).isInstanceOf(ResponseStatusException.class);
        verify(store, never()).update(any(), anyLong(), any(), anyString(), any());
    }

    @Test
    void teamPicksTheCategoryAndTheComplaintOpens() {
        enterAs(3L, SocietyRole.MAINTENANCE);
        var row = row(HelpdeskStatus.NEEDS_CATEGORY, ME, null);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row));

        service.setCategory(COMPLAINT, "lift");

        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(store).update(eq(db), eq(42L), any(), anyString(), params.capture());
        assertThat(params.getValue().getValue("to")).isEqualTo("OPEN");
        assertThat(params.getValue().getValue("code")).isEqualTo("LIFT");
        assertThat(params.getValue().getValue("due")).isEqualTo(row.createdAt().plusHours(8));
        verify(store).insertEvent(eq(db), eq(42L), eq(3L), eq("STAFF"), eq("CATEGORY_SET"),
                eq(HelpdeskStatus.NEEDS_CATEGORY), eq(HelpdeskStatus.OPEN), eq("Lift"), any());
    }

    @Test
    void unknownCategoryIsRefused() {
        enterAs(3L, SocietyRole.SOCIETY_ADMIN);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        assertThatThrownBy(() -> service.setCategory(COMPLAINT, "ROADS")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void jobGoesToAnApprovedWorkerOfThisSocietyOnly() {
        enterAs(3L, SocietyRole.MAINTENANCE);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        assertThatThrownBy(() -> service.assign(COMPLAINT, "g-1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.assign(COMPLAINT, "someone-else")).isInstanceOf(IllegalArgumentException.class);

        service.assign(COMPLAINT, "w-1");
        verify(store).update(eq(db), eq(42L), any(), anyString(), argThat(p ->
                Long.valueOf(55L).equals(p.getValue("u")) && "Ramesh".equals(p.getValue("name"))));
        verify(store).insertEvent(eq(db), eq(42L), eq(3L), eq("STAFF"), eq("ASSIGNED"), eq(HelpdeskStatus.OPEN),
                eq(HelpdeskStatus.ASSIGNED), eq("Ramesh"), any());
        verify(notifier).notifyUser(55L, "Demo Greens: new job HD-0042 at A-101 (Plumbing).");
        verify(notifier).notifyUser(ME, "Demo Greens: HD-0042 is assigned to Ramesh.");
    }

    @Test
    void closedComplaintCannotBeAssigned() {
        enterAs(3L, SocietyRole.MAINTENANCE);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.CLOSED, ME, null)));
        assertThatThrownBy(() -> service.assign(COMPLAINT, "w-1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void workersForAComplaintSuggestTheRightTrade() {
        enterAs(3L, SocietyRole.MAINTENANCE);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        assertThat(service.workersFor(COMPLAINT)).singleElement().satisfies(w -> {
            assertThat(w.name()).isEqualTo("Ramesh");
            assertThat(w.suggested()).isTrue();
        });
    }

    @Test
    void onlyTheSocietyAdminSetsTradesAndOnlyKnownOnes() {
        enterAs(3L, SocietyRole.MAINTENANCE);
        assertThatThrownBy(() -> service.setTrades("w-1", List.of("LIFT")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        SocietyContext.clear();

        enterAs(4L, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> service.setTrades("w-1", List.of("ROADS"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setTrades("g-1", List.of("LIFT"))).isInstanceOf(ResponseStatusException.class);
        service.setTrades("w-1", List.of("lift", "PLUMBING", "LIFT"));
        verify(store).replaceTrades(eq(db), eq("w-1"), argThat(c -> c.size() == 2 && c.contains("LIFT")));
    }
}

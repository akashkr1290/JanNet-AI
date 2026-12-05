package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.ComplaintRow;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.NewComplaint;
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
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Helpdesk rules for residents; the SQL itself runs against MySQL in HelpdeskMysqlTest. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HelpdeskServiceTest {

    static final long ME = 7L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String COMPLAINT = "22222222-2222-2222-2222-222222222222";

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
        when(store.categories(db)).thenReturn(List.of(
                new HelpdeskCategoryResponse("PLUMBING", "Plumbing", 24),
                new HelpdeskCategoryResponse("OTHER", "Other", 72)));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static ComplaintRow row(HelpdeskStatus status, long filedBy, Long worker) {
        return new ComplaintRow(42L, COMPLAINT, UNIT, "A-101", "FLAT", filedBy, "m-1", "Asha", "Tap leaking",
                status, "PLUMBING", "Plumbing", "AI", "PLUMBING", new BigDecimal("0.910"), "Tap leaks", null,
                worker == null ? null : "w-1", worker, worker == null ? null : "Ramesh", null, null, null, null,
                null, null, LocalDateTime.now().plusHours(20), null, 0, null, null, LocalDateTime.now());
    }

    private void iOwnTheFlat() {
        SocietyMembership mine = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findForUserInSociety(ME, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(mine));
        User me = new User();
        me.setFullName("Asha Kumari");
        when(userRepository.findById(ME)).thenReturn(Optional.of(me));
    }

    @Test
    void residentFilesForOwnFlatAndAiRoutesIt() {
        enterAs(ME, SocietyRole.OWNER);
        iOwnTheFlat();
        when(media.validate(any(), eq(false))).thenReturn(List.of());
        when(categorizer.categorize(eq("Kitchen tap leaking"), eq("FLAT"), any(), any())).thenReturn(
                new HelpdeskCategorizer.Outcome("PLUMBING", "PLUMBING", new BigDecimal("0.910"), "Tap leaks", null));
        when(store.insertComplaint(eq(db), any())).thenReturn(42L);
        when(store.findByPublicId(eq(db), anyString())).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));

        var detail = service.file(UNIT, "flat", "  Kitchen tap leaking ", List.of());

        ArgumentCaptor<NewComplaint> saved = ArgumentCaptor.forClass(NewComplaint.class);
        verify(store).insertComplaint(eq(db), saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(HelpdeskStatus.OPEN);
        assertThat(saved.getValue().categoryCode()).isEqualTo("PLUMBING");
        assertThat(saved.getValue().categorySource()).isEqualTo("AI");
        assertThat(saved.getValue().unitLabel()).isEqualTo("A-101");
        assertThat(saved.getValue().raisedByName()).isEqualTo("Asha Kumari");
        assertThat(saved.getValue().dueAt()).isAfter(saved.getValue().createdAt().plusHours(23));
        verify(store).insertEvent(eq(db), eq(42L), eq(ME), eq("RESIDENT"), eq("FILED"), eq(null),
                eq(HelpdeskStatus.OPEN), anyString(), any());
        assertThat(detail.number()).isEqualTo("HD-0042");
        assertThat(detail.raisedByName()).isNull(); // residents do not get names back
        verify(notifier).notifyRoles(eq(1L), eq(HelpdeskService.TEAM), eq(ME),
                eq("Demo Greens: new complaint HD-0042 (Plumbing) at A-101."));
    }

    @Test
    void unsureAiLeavesTheCategoryToTheTeam() {
        enterAs(ME, SocietyRole.TENANT);
        SocietyMembership tenant = SocietyMembership.builder().publicId("m-2").role(SocietyRole.TENANT)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findForUserInSociety(ME, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(tenant));
        when(userRepository.findById(ME)).thenReturn(Optional.empty());
        when(media.validate(any(), eq(false))).thenReturn(List.of());
        when(categorizer.categorize(any(), any(), any(), any())).thenReturn(
                new HelpdeskCategorizer.Outcome(null, "OTHER", new BigDecimal("0.300"), null, "LOW_CONFIDENCE"));
        when(store.insertComplaint(eq(db), any())).thenReturn(43L);
        when(store.findByPublicId(eq(db), anyString())).thenReturn(Optional.of(row(HelpdeskStatus.NEEDS_CATEGORY, ME, null)));

        service.file(UNIT, "COMMON", "Something smells near the stairs", null);

        ArgumentCaptor<NewComplaint> saved = ArgumentCaptor.forClass(NewComplaint.class);
        verify(store).insertComplaint(eq(db), saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(HelpdeskStatus.NEEDS_CATEGORY);
        assertThat(saved.getValue().categoryCode()).isNull();
        assertThat(saved.getValue().dueAt()).isNull();
        assertThat(saved.getValue().aiCategory()).isEqualTo("OTHER");
    }

    @Test
    void nobodyFilesForAFlatThatIsNotTheirs() {
        enterAs(ME, SocietyRole.OWNER, SocietyRole.SOCIETY_ADMIN);
        when(membershipRepository.findForUserInSociety(ME, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(
                SocietyMembership.builder().publicId("m-9").role(SocietyRole.SOCIETY_ADMIN)
                        .status(MembershipStatus.APPROVED).build()));
        assertThatThrownBy(() -> service.file(UNIT, "FLAT", "Kitchen tap leaking", List.of()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(store, never()).insertComplaint(any(), any());
    }

    @Test
    void otherResidentsSeeNotFound() {
        enterAs(99L, SocietyRole.OWNER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        assertThatThrownBy(() -> service.detail(COMPLAINT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void staffSeeTheNameAndAWorkerSeesOnlyTheirOwnJob() {
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.ASSIGNED, ME, 55L)));
        enterAs(3L, SocietyRole.MAINTENANCE);
        var forStaff = service.detail(COMPLAINT);
        assertThat(forStaff.raisedByName()).isEqualTo("Asha");
        assertThat(forStaff.actions().canAssign()).isTrue();
        SocietyContext.clear();

        enterAs(55L, SocietyRole.WORKER);
        var forWorker = service.detail(COMPLAINT);
        assertThat(forWorker.raisedByName()).isNull();
        assertThat(forWorker.actions().canStart()).isTrue();
        SocietyContext.clear();

        enterAs(56L, SocietyRole.WORKER);
        assertThatThrownBy(() -> service.detail(COMPLAINT)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void residentCancelsOnlyBeforeAssignment() {
        enterAs(ME, SocietyRole.OWNER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.ASSIGNED, ME, 55L)));
        assertThatThrownBy(() -> service.cancel(COMPLAINT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);
        service.cancel(COMPLAINT);
        verify(store).insertEvent(eq(db), eq(42L), eq(ME), eq("RESIDENT"), eq("CANCELLED"), eq(HelpdeskStatus.OPEN),
                eq(HelpdeskStatus.CANCELLED), eq(null), any());
    }

    @Test
    void staffCannotCancelForTheResident() {
        enterAs(3L, SocietyRole.SOCIETY_ADMIN);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        assertThatThrownBy(() -> service.cancel(COMPLAINT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void someoneElseChangedItFirstIsAConflict() {
        enterAs(ME, SocietyRole.OWNER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.OPEN, ME, null)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.cancel(COMPLAINT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void myListUsesTheRequestedGroup() {
        enterAs(ME, SocietyRole.OWNER);
        when(store.listFiledBy(eq(db), eq(ME), any())).thenReturn(List.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        var list = service.mine("resolved");
        assertThat(list).singleElement().satisfies(s -> {
            assertThat(s.status()).isEqualTo("RESOLVED");
            assertThat(s.workerName()).isEqualTo("Ramesh");
        });
        assertThatThrownBy(() -> service.mine("everything")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyTheResidentClosesAFixedComplaintWithARating() {
        enterAs(ME, SocietyRole.OWNER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.close(COMPLAINT, 6, null)).isInstanceOf(IllegalArgumentException.class);

        service.close(COMPLAINT, 4, " Good work ");
        verify(store).update(eq(db), eq(42L), any(), anyString(), org.mockito.ArgumentMatchers.argThat(p ->
                Integer.valueOf(4).equals(p.getValue("rating")) && "Good work".equals(p.getValue("comment"))));
        verify(store).insertEvent(eq(db), eq(42L), eq(ME), eq("RESIDENT"), eq("CLOSED"), eq(HelpdeskStatus.RESOLVED),
                eq(HelpdeskStatus.CLOSED), eq("Rating 4/5"), any());
    }

    @Test
    void workerOrStaffCannotCloseForTheResident() {
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        enterAs(55L, SocietyRole.WORKER);
        assertThatThrownBy(() -> service.close(COMPLAINT, null, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        SocietyContext.clear();
        enterAs(3L, SocietyRole.MAINTENANCE);
        assertThatThrownBy(() -> service.close(COMPLAINT, null, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(store, never()).update(any(), anyLong(), any(), anyString(), any());
    }

    @Test
    void reopenGoesBackToTheSameWorkerWithANewTimeLimit() {
        enterAs(ME, SocietyRole.OWNER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        when(store.category(db, "PLUMBING")).thenReturn(Optional.of(new HelpdeskCategoryResponse("PLUMBING", "Plumbing", 24)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.reopen(COMPLAINT, " ")).isInstanceOf(IllegalArgumentException.class);

        service.reopen(COMPLAINT, "Still dripping");
        verify(store).update(eq(db), eq(42L), any(), anyString(), org.mockito.ArgumentMatchers.argThat(p ->
                "ASSIGNED".equals(p.getValue("to"))
                        && ((LocalDateTime) p.getValue("due")).isAfter(LocalDateTime.now().plusHours(23))));
        verify(store).insertEvent(eq(db), eq(42L), eq(ME), eq("RESIDENT"), eq("REOPENED"), eq(HelpdeskStatus.RESOLVED),
                eq(HelpdeskStatus.ASSIGNED), eq("Still dripping"), any());
    }

    @Test
    void reopenIsLimited() {
        enterAs(ME, SocietyRole.OWNER);
        ComplaintRow r = row(HelpdeskStatus.RESOLVED, ME, 55L);
        ComplaintRow thrice = new ComplaintRow(r.id(), r.publicId(), r.unitPublicId(), r.unitLabel(), r.locationType(),
                r.raisedByUserId(), r.raisedByMembershipId(), r.raisedByName(), r.description(), r.status(),
                r.categoryCode(), r.categoryName(), r.categorySource(), r.aiCategory(), r.aiConfidence(), r.aiSummary(),
                r.aiFallbackReason(), r.workerMembershipId(), r.workerUserId(), r.workerName(), r.assignedAt(),
                r.startedAt(), r.resolvedAt(), r.resolutionNote(), r.closedAt(), r.closedBy(), r.dueAt(),
                r.escalatedAt(), 3, r.rating(), r.ratingComment(), r.createdAt());
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(thrice));
        assertThatThrownBy(() -> service.reopen(COMPLAINT, "Still broken"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
}

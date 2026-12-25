package com.jannetai.backend.society.community;

import com.jannetai.backend.client.ai.AiModerationResult;
import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.community.CommunityStore.CommentRow;
import com.jannetai.backend.society.community.CommunityStore.OptionRow;
import com.jannetai.backend.society.community.CommunityStore.PostRow;
import com.jannetai.backend.society.community.dto.CommunityDtos.BoardSettings;
import com.jannetai.backend.society.community.dto.CommunityDtos.CreatePostRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore;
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
class CommunityServiceTest {

    static final long ADMIN = 1L;
    static final long ASHA = 7L;
    static final long RAHUL = 8L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock CommunityStore store;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock AiServiceClient aiServiceClient;
    @Mock SocietyAlerts alerts;
    @Mock SocietyAudit audit;
    @Mock SocietyRateLimiter rateLimiter;
    @Mock WorkforceStore settings;

    CommunityService service;

    @BeforeEach
    void setUp() {
        service = new CommunityService(societyJdbc, store, new GateAccess(membershipRepository, userRepository),
                aiServiceClient, alerts, audit, rateLimiter, settings);
        when(societyJdbc.current()).thenReturn(db);
        when(userRepository.findById(ASHA)).thenReturn(Optional.of(User.builder().userId(ASHA).fullName("Asha").build()));
        when(userRepository.findById(ADMIN)).thenReturn(Optional.of(User.builder().userId(ADMIN).fullName("Admin").build()));
        SocietyMembership flat = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("B-204").build();
        when(membershipRepository.findForUserInSociety(ASHA, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(flat));
        when(aiServiceClient.moderateText(anyString())).thenReturn(new AiModerationResult("ALLOW", List.of(), null, "RULES", null));
        when(store.post(eq(db), anyString())).thenAnswer(inv -> Optional.of(post(inv.getArgument(1), "POST", "VISIBLE", ASHA)));
        when(store.options(eq(db), anyCollection())).thenReturn(Map.of());
        when(store.voteCounts(eq(db), anyCollection())).thenReturn(Map.of());
        when(settings.setting(eq(db), anyString())).thenReturn(Optional.empty());
        when(store.myVotes(eq(db), anyCollection(), anyLong())).thenReturn(Map.of());
        when(store.updatePost(eq(db), anyLong(), anyCollection(), anyString(), any())).thenReturn(true);
        when(store.updateComment(eq(db), anyLong(), anyCollection(), anyString())).thenReturn(true);
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc", "Demo Greens", "jn_soc_demo_greens", userId, Set.of(roles)));
    }

    static PostRow post(String id, String kind, String status, long author) {
        return new PostRow(5L, id, kind, "POLL".equals(kind) ? "Which day?" : null, "Lift in Tower B is fixed", author,
                "Asha", "B-204", status, "HELD".equals(status) ? "Held: abusive words" : null, false,
                "POLL".equals(kind) ? LocalDateTime.now().plusDays(1) : null, null, null, 0, LocalDateTime.now());
    }

    @Test
    void aMemberCannotPostANotice() {
        enterAs(ASHA, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(new CreatePostRequest("NOTICE", "Water", "No water on Sunday", null, null, null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void aNoticeAlertsEveryoneAndIsPinnedWithoutTheCheck() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        service.create(new CreatePostRequest("notice", "Water tank cleaning", "No water from 10 to 2 on Sunday", null, null, null, null));
        ArgumentCaptor<PostRow> row = ArgumentCaptor.forClass(PostRow.class);
        verify(store).insertPost(eq(db), row.capture());
        assertThat(row.getValue().pinned()).isTrue();
        assertThat(row.getValue().status()).isEqualTo("VISIBLE");
        verify(aiServiceClient, never()).moderateText(anyString());
        verify(alerts).alertRoles(eq(1L), anyCollection(), eq(ADMIN), anyString(), eq("Water tank cleaning"));
        verify(audit).record(eq("NOTICE_POSTED"), eq("POST"), anyString(), eq("Water tank cleaning"));
    }

    @Test
    void aFlaggedPostIsHeldAndTheAdminIsTold() {
        enterAs(ASHA, SocietyRole.OWNER);
        when(aiServiceClient.moderateText(anyString())).thenReturn(
                new AiModerationResult("HOLD", List.of("ABUSE"), "Held: abusive words", "RULES", null));
        service.create(new CreatePostRequest("POST", null, "you idiot", null, null, null, null));
        ArgumentCaptor<PostRow> row = ArgumentCaptor.forClass(PostRow.class);
        verify(store).insertPost(eq(db), row.capture());
        assertThat(row.getValue().status()).isEqualTo("HELD");
        assertThat(row.getValue().moderationReason()).isEqualTo("Held: abusive words");
        assertThat(row.getValue().authorUnitLabel()).isEqualTo("B-204");
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(ASHA), anyString(), anyString());
        verify(rateLimiter).check(SocietyRateLimiter.Action.POST);
    }

    @Test
    void whenTheCheckIsDownThePostIsShown() {
        enterAs(ASHA, SocietyRole.OWNER);
        when(aiServiceClient.moderateText(anyString())).thenThrow(new AiServiceCallException("AI_SERVICE_UNREACHABLE", "down"));
        service.create(new CreatePostRequest("POST", null, "Lost keys near Tower C", null, null, null, null));
        ArgumentCaptor<PostRow> row = ArgumentCaptor.forClass(PostRow.class);
        verify(store).insertPost(eq(db), row.capture());
        assertThat(row.getValue().status()).isEqualTo("VISIBLE");
    }

    @Test
    void pollsNeedAQuestionTwoToSixOptionsAndASensibleCloseTime() {
        enterAs(ASHA, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(new CreatePostRequest("POLL", null, null, List.of("A", "B"), null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(new CreatePostRequest("POLL", "Which day?", null, List.of("A", "a"), null, null, null)))
                .hasMessageContaining("2 to 6");
        assertThatThrownBy(() -> service.create(new CreatePostRequest("POLL", "Which day?", null, List.of("A", "B"), LocalDateTime.now().plusDays(40), null, null)))
                .hasMessageContaining("30 days");
        when(store.insertPost(eq(db), any())).thenReturn(5L);
        service.create(new CreatePostRequest("POLL", "Which day?", null, List.of("31 Dec", "1 Jan", " 31 dec "), null, null, null));
        verify(store).insertOption(db, 5L, 1, "31 Dec");
        verify(store).insertOption(db, 5L, 2, "1 Jan");
        verify(store, never()).insertOption(db, 5L, 3, "31 dec");
    }

    @Test
    void votingNeedsAnOpenPollAndOneOfItsOptions() {
        enterAs(RAHUL, SocietyRole.TENANT);
        when(store.post(db, "p-poll")).thenReturn(Optional.of(post("p-poll", "POLL", "VISIBLE", ASHA)));
        when(store.options(eq(db), anyCollection())).thenReturn(Map.of(5L, List.of(new OptionRow(11L, 5L, 1, "31 Dec"),
                new OptionRow(12L, 5L, 2, "1 Jan"))));
        service.vote("p-poll", 12L);
        verify(store).vote(db, 5L, RAHUL, 12L);
        assertThatThrownBy(() -> service.vote("p-poll", 99L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.vote("p-post", 12L)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void heldPostsAreHiddenFromOthers() {
        enterAs(RAHUL, SocietyRole.TENANT);
        when(store.post(db, "p-held")).thenReturn(Optional.of(post("p-held", "POST", "HELD", ASHA)));
        assertThatThrownBy(() -> service.detail("p-held")).isInstanceOf(ResponseStatusException.class);

        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(service.detail("p-held").post().moderationNote()).isEqualTo("Held: abusive words");
        assertThatThrownBy(() -> service.comment("p-held", "hello")).hasMessageContaining("Comments open");
    }

    @Test
    void onlyTheAuthorOrTheAdminDeletesAndTheAdminIsAudited() {
        enterAs(RAHUL, SocietyRole.TENANT);
        assertThatThrownBy(() -> service.deletePost("p-1")).isInstanceOf(ResponseStatusException.class);

        enterAs(ASHA, SocietyRole.OWNER);
        service.deletePost("p-1");
        verify(audit, never()).record(eq("POST_DELETED"), anyString(), anyString(), anyString());

        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        service.deletePost("p-1");
        verify(audit).record(eq("POST_DELETED"), eq("POST"), eq("p-1"), anyString());
    }

    @Test
    void theAdminApprovesAHeldPostAndTheAuthorIsTold() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        when(store.post(db, "p-held")).thenReturn(Optional.of(post("p-held", "POST", "HELD", ASHA)));
        service.moderatePost("p-held", "approve");
        verify(store).updatePost(eq(db), eq(5L), eq(Set.of("HELD")), anyString(), any());
        verify(audit).record(eq("POST_APPROVED"), eq("POST"), eq("p-held"), anyString());
        verify(alerts).alertUser(eq(ASHA), anyString(), eq("Your post is now shown to everyone."));
        assertThatThrownBy(() -> service.moderatePost("p-held", "delete")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCommentTellsThePostAuthor() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        when(store.comment(eq(db), anyString())).thenAnswer(inv -> Optional.of(new CommentRow(3L, inv.getArgument(1), 5L,
                ADMIN, "Admin", null, "Thanks", "VISIBLE", LocalDateTime.now())));
        var c = service.comment("p-1", "Thanks");
        assertThat(c.mine()).isTrue();
        verify(store).refreshCommentCount(db, 5L);
        verify(alerts).alertUser(eq(ASHA), anyString(), anyString());
        verify(rateLimiter).check(SocietyRateLimiter.Action.COMMENT);
    }

    private PostRow saved() {
        ArgumentCaptor<PostRow> row = ArgumentCaptor.forClass(PostRow.class);
        verify(store).insertPost(eq(db), row.capture());
        return row.getValue();
    }

    @Test
    void whenEveryPostNeedsApprovalMembersWaitAndTheAdminDoesNot() {
        when(settings.setting(db, CommunityService.APPROVE_EVERY_POST)).thenReturn(Optional.of("1"));
        enterAs(ASHA, SocietyRole.OWNER);
        service.create(new CreatePostRequest("POST", null, "Selling a study table", null, null, null, null));
        assertThat(saved().status()).isEqualTo("HELD");
        assertThat(saved().moderationReason()).isEqualTo(CommunityService.WAITS);
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(ASHA), anyString(), anyString());
    }

    @Test
    void theAdminsOwnPostNeverWaits() {
        when(settings.setting(db, CommunityService.APPROVE_EVERY_POST)).thenReturn(Optional.of("1"));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        service.create(new CreatePostRequest("POST", null, "Welcome", null, null, null, null));
        assertThat(saved().status()).isEqualTo("VISIBLE");
    }

    @Test
    void theAdminCanKeepPollsToThemselves() {
        when(settings.setting(db, CommunityService.RESIDENT_POLLS)).thenReturn(Optional.of("0"));
        CreatePostRequest poll = new CreatePostRequest("POLL", "Which day?", null, List.of("A", "B"), null, null, null);
        enterAs(ASHA, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(poll)).hasMessageContaining("Only the Society Admin can start a poll");
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        service.create(poll);
        assertThat(saved().kind()).isEqualTo("POLL");
    }

    @Test
    void onlyTheAdminMakesAnEventInTheNextYearAndEverybodyIsTold() {
        LocalDateTime soon = LocalDateTime.now().plusDays(18);
        CreatePostRequest event = new CreatePostRequest("EVENT", "Lohri evening", null, null, null, soon, " Main lawn ");
        enterAs(ASHA, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(event)).hasMessageContaining("Only the Society Admin");
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        for (LocalDateTime wrong : new LocalDateTime[]{null, LocalDateTime.now().minusHours(1), LocalDateTime.now().plusDays(400)}) {
            assertThatThrownBy(() -> service.create(
                    new CreatePostRequest("EVENT", "Lohri", null, null, null, wrong, null)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        service.create(event);
        assertThat(saved().eventAt()).isEqualTo(soon);
        assertThat(saved().eventPlace()).isEqualTo("Main lawn");
        assertThat(saved().pinned()).isFalse();
        verify(alerts).alertRoles(eq(1L), anyCollection(), eq(ADMIN), anyString(), eq("Lohri evening"));
        verify(audit).record(eq("EVENT_POSTED"), eq("POST"), anyString(), eq("Lohri evening"));
    }

    @Test
    void peopleComeToAnEventUntilItStarts() {
        enterAs(ASHA, SocietyRole.OWNER);
        when(store.post(db, "p-e")).thenReturn(Optional.of(event(LocalDateTime.now().plusHours(2))));
        when(store.guestCounts(eq(db), anyCollection())).thenReturn(Map.of(5L, 18));
        when(store.myEvents(eq(db), anyCollection(), eq(ASHA))).thenReturn(Set.of(5L));
        var shown = service.coming("p-e", null);
        verify(store).setComing(db, 5L, ASHA, true);
        assertThat(shown.coming()).isEqualTo(18);
        assertThat(shown.iCome()).isTrue();
        assertThat(shown.eventOpen()).isTrue();

        when(store.post(db, "p-e")).thenReturn(Optional.of(event(LocalDateTime.now().minusMinutes(1))));
        assertThatThrownBy(() -> service.coming("p-e", true)).hasMessageContaining("already started");
        assertThatThrownBy(() -> service.coming("p-post", true)).hasMessageContaining("not an event");
    }

    private static PostRow event(LocalDateTime at) {
        return new PostRow(5L, "p-e", "EVENT", "Lohri evening", "", ADMIN, "Admin", null, "VISIBLE", null, false, null,
                at, "Main lawn", 0, LocalDateTime.now());
    }

    @Test
    void onlyTheAdminChangesTheBoardSettings() {
        BoardSettings wanted = new BoardSettings(true, false);
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(service.settings()).isEqualTo(new BoardSettings(false, true));
        assertThatThrownBy(() -> service.changeSettings(wanted)).isInstanceOf(ResponseStatusException.class);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        service.changeSettings(wanted);
        verify(settings).putSetting(db, CommunityService.APPROVE_EVERY_POST, "1", ADMIN);
        verify(settings).putSetting(db, CommunityService.RESIDENT_POLLS, "0", ADMIN);
        verify(audit).record(eq("BOARD_SETTINGS"), eq("SOCIETY"), anyString(), anyString());
    }
}

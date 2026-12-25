package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.dto.InviteStaffRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A staff link works once, for one mobile number, for 48 hours. */
@ExtendWith(MockitoExtension.class)
class SocietyInvitationServiceTest {

    private static final long SOCIETY_ID = 5L;
    private static final long ADMIN = 7L;
    private static final String MOBILE = "9876543210";
    private static final String CODE = "7K4M-Q2XP-9DTR";

    @Mock private SocietyInvitationRepository invitations;
    @Mock private SocietyMembershipRepository memberships;
    @Mock private SocietyRepository societies;
    @Mock private UserRepository users;
    @Mock private SocietyNotifier notifier;
    @Mock private SocietyRateLimiter rateLimiter;
    @Mock private AuditService auditService;

    private final Society society = Society.builder().societyId(SOCIETY_ID).publicId("s").name("Demo Greens")
            .status(SocietyStatus.ACTIVE).build();
    private SocietyInvitationService service;

    @BeforeEach
    void setUp() {
        service = service("", "https://web.example, https://other.example");
        lenient().when(users.findById(ADMIN)).thenReturn(Optional.of(user(ADMIN, "9000000001")));
        lenient().when(societies.getReferenceById(SOCIETY_ID)).thenReturn(society);
        lenient().when(invitations.save(any(SocietyInvitation.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(memberships.save(any(SocietyMembership.class))).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    private SocietyInvitationService service(String webBaseUrl, String origins) {
        return new SocietyInvitationService(invitations, memberships, societies, users, notifier, rateLimiter,
                auditService, webBaseUrl, origins);
    }

    private static User user(long id, String mobile) {
        return User.builder().userId(id).role(Role.CITIZEN).fullName("Person " + id).mobileNumber(mobile).build();
    }

    private static void enterAs(SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(SOCIETY_ID, "s", "Demo Greens", "jn_soc_demo_greens", ADMIN,
                Set.of(roles)));
    }

    private SocietyInvitation invitation() {
        return SocietyInvitation.builder().invitationId(3L).publicId("i").society(society).role(SocietyRole.WORKER)
                .mobileNumber(MOBILE).expiresAt(LocalDateTime.now().plusHours(1)).build();
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(status));
    }

    @Test
    void theAdminGetsALinkAndOnlyTheHashIsStored() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        var made = service.invite(new InviteStaffRequest(MOBILE, SocietyRole.GUARD));

        ArgumentCaptor<SocietyInvitation> saved = ArgumentCaptor.forClass(SocietyInvitation.class);
        verify(invitations).save(saved.capture());
        assertThat(made.code()).matches("([2-9A-HJKMNP-Z]{4}-){2}[2-9A-HJKMNP-Z]{4}");
        assertThat(made.link()).isEqualTo("https://web.example/#/join/" + made.code());
        assertThat(made.shareText()).contains(made.link(), "Demo Greens", "guard", "3210").doesNotContain(MOBILE);
        assertThat(saved.getValue().getCodeHash()).isEqualTo(InvitationCode.hash(made.code())).hasSize(64);
        assertThat(saved.getValue().getExpiresAt()).isBetween(LocalDateTime.now().plusHours(47),
                LocalDateTime.now().plusHours(48).plusMinutes(1));
        verify(invitations).cancelEarlier(eq(SOCIETY_ID), eq(MOBILE), eq(SocietyRole.GUARD), any());
    }

    @Test
    void theWebAddressSettingWins() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        var made = service("https://www.nagrik.example/", "https://web.example")
                .invite(new InviteStaffRequest(MOBILE, SocietyRole.GUARD));
        assertThat(made.link()).startsWith("https://www.nagrik.example/#/join/");
    }

    @Test
    void onlyTheAdminInvitesAndOnlyStaffRoles() {
        enterAs(SocietyRole.OWNER, SocietyRole.MAINTENANCE);
        assertStatus(() -> service.invite(new InviteStaffRequest(MOBILE, SocietyRole.GUARD)), HttpStatus.FORBIDDEN);
        assertStatus(service::open, HttpStatus.FORBIDDEN);
        assertStatus(() -> service.cancel("i"), HttpStatus.FORBIDDEN);

        enterAs(SocietyRole.SOCIETY_ADMIN);
        for (SocietyRole role : List.of(SocietyRole.SOCIETY_ADMIN, SocietyRole.OWNER)) {
            assertThatThrownBy(() -> service.invite(new InviteStaffRequest(MOBILE, role)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verify(invitations, never()).save(any());
    }

    @Test
    void somebodyWithTheRoleIsNotInvitedAgain() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(users.findByMobileNumber(MOBILE)).thenReturn(Optional.of(user(9L, MOBILE)));
        when(memberships.findForUserInSociety(9L, SOCIETY_ID, MembershipStatus.APPROVED)).thenReturn(List.of(
                SocietyMembership.builder().role(SocietyRole.GUARD).build()));
        assertStatus(() -> service.invite(new InviteStaffRequest(MOBILE, SocietyRole.GUARD)), HttpStatus.CONFLICT);
    }

    @Test
    void theInvitedPersonJoinsOnceHoweverTheCodeIsTyped() {
        SocietyInvitation invitation = invitation();
        when(invitations.findByCodeHash(InvitationCode.hash(CODE))).thenReturn(Optional.of(invitation));
        when(invitations.accept(eq(3L), any(User.class), any())).thenReturn(1, 0);

        assertThat(service.info(CODE).mobileLast4()).isEqualTo("3210");
        var joined = service.accept(user(9L, MOBILE), " 7k4m q2xp 9dtr ");
        assertThat(joined.role()).isEqualTo(SocietyRole.WORKER);
        assertThat(joined.status()).isEqualTo(MembershipStatus.APPROVED);
        verify(notifier).notifyRoles(eq(SOCIETY_ID), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(9L),
                contains("joined as worker"));

        assertStatus(() -> service.accept(user(9L, MOBILE), CODE), HttpStatus.NOT_FOUND);
    }

    @Test
    void anotherMobileNumberCannotUseTheLink() {
        when(invitations.findByCodeHash(anyString())).thenReturn(Optional.of(invitation()));
        assertStatus(() -> service.accept(user(8L, "9999999999"), CODE), HttpStatus.FORBIDDEN);
        verify(invitations, never()).accept(any(), any(), any());
        verify(memberships, never()).save(any());
    }

    @Test
    void anExpiredCancelledOrUsedLinkAndAClosedSocietyGiveTheSameAnswer() {
        SocietyInvitation expired = invitation();
        expired.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        SocietyInvitation cancelled = invitation();
        cancelled.setCancelledAt(LocalDateTime.now());
        SocietyInvitation used = invitation();
        used.setAcceptedAt(LocalDateTime.now());
        SocietyInvitation closed = invitation();
        closed.setSociety(Society.builder().societyId(6L).status(SocietyStatus.SUSPENDED).build());
        for (SocietyInvitation i : List.of(expired, cancelled, used, closed)) {
            when(invitations.findByCodeHash(anyString())).thenReturn(Optional.of(i));
            assertStatus(() -> service.info(CODE), HttpStatus.NOT_FOUND);
            assertStatus(() -> service.accept(user(9L, MOBILE), CODE), HttpStatus.NOT_FOUND);
        }
    }
}

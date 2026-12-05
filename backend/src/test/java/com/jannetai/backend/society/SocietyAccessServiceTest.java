package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.security.JwtService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocietyAccessServiceTest {

    private static final String SOCIETY = "society-public-id";

    @Mock private SocietyRepository societyRepository;
    @Mock private SocietyMembershipRepository membershipRepository;
    @Mock private JwtService jwtService;

    private SocietyProperties properties;
    private SocietyAccessService service;

    @BeforeEach
    void setUp() {
        properties = new SocietyProperties();
        properties.setProvisionerUsername("root");
        properties.setCredentialSecret("test-only-society-credential-secret-32-bytes-plus");
        service = new SocietyAccessService(societyRepository, membershipRepository, jwtService, properties);
    }

    private static Society society(SocietyStatus status) {
        return Society.builder().societyId(5L).publicId(SOCIETY).name("Demo Greens").slug("demo_greens")
                .dbName("jn_soc_demo_greens").status(status).build();
    }

    private static SocietyMembership membership(SocietyRole role) {
        return SocietyMembership.builder().role(role).status(MembershipStatus.APPROVED).build();
    }

    private static User user() {
        return User.builder().userId(7L).role(Role.CITIZEN).mobileNumber("+919999999999").build();
    }

    @Test
    void approvedMemberOfActiveSocietyGetsAllTheirRoles() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(membershipRepository.findForUserInSociety(7L, 5L, MembershipStatus.APPROVED))
                .thenReturn(List.of(membership(SocietyRole.OWNER), membership(SocietyRole.SOCIETY_ADMIN)));

        CurrentSociety current = service.resolve(7L, SOCIETY).orElseThrow();

        assertThat(current.dbName()).isEqualTo("jn_soc_demo_greens");
        assertThat(current.roles()).containsExactlyInAnyOrder(SocietyRole.OWNER, SocietyRole.SOCIETY_ADMIN);
    }

    @Test
    void suspendedOrProvisioningSocietyCannotBeEntered() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.SUSPENDED)));
        assertThat(service.resolve(7L, SOCIETY)).isEmpty();
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.PROVISIONING)));
        assertThat(service.resolve(7L, SOCIETY)).isEmpty();
    }

    @Test
    void personWithoutApprovedMembershipIsRefused() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(membershipRepository.findForUserInSociety(7L, 5L, MembershipStatus.APPROVED)).thenReturn(List.of());

        assertThatThrownBy(() -> service.enter(user(), SOCIETY))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(jwtService, never()).generateSocietyAccessToken(any(), any());
    }

    @Test
    void unknownSocietyLooksTheSameAsNotAMember() {
        when(societyRepository.findByPublicId("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.enter(user(), "nope"))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).isEqualTo(SocietyAccessService.NOT_A_MEMBER);
                });
    }

    @Test
    void enteringIssuesASocietyToken() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(membershipRepository.findForUserInSociety(7L, 5L, MembershipStatus.APPROVED))
                .thenReturn(List.of(membership(SocietyRole.TENANT)));
        when(jwtService.generateSocietyAccessToken(any(User.class), eq(SOCIETY))).thenReturn("token");
        when(jwtService.accessTokenExpiryMinutes()).thenReturn(30L);

        var entry = service.enter(user(), SOCIETY);

        assertThat(entry.accessToken()).isEqualTo("token");
        assertThat(entry.roles()).containsExactly(SocietyRole.TENANT);
        assertThat(entry.societyName()).isEqualTo("Demo Greens");
    }

    @Test
    void notConfiguredServerAnswers503() {
        properties.setProvisionerUsername("");
        assertThat(service.resolve(7L, SOCIETY)).isEmpty();
        assertThatThrownBy(() -> service.enter(user(), SOCIETY))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}

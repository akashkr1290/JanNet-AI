package com.jannetai.backend.security;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.entity.enums.UserStatus;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAccessService;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.SocietyRole;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** JanNet Society: society tokens set the society for the request, and only while membership is valid. */
@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterSocietyTest {

    private static final String SOCIETY = "6f1c2a8e-0d4b-4a57-9a43-2b7c1d9e5f10";

    @Mock private JwtService jwtService;
    @Mock private UserRepository userRepository;
    @Mock private SocietyAccessService societyAccessService;
    @Mock private FilterChain filterChain;

    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthenticationFilter(jwtService, userRepository, societyAccessService);
        SecurityContextHolder.clearContext();
        SocietyContext.clear();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        SocietyContext.clear();
    }

    private static User activeUser() {
        return User.builder().userId(7L).role(Role.CITIZEN).status(UserStatus.ACTIVE)
                .fullName("Resident").mobileNumber("+919999999999").build();
    }

    private static Claims claims(String societyId) {
        Claims claims = mock(Claims.class);
        when(claims.get(eq("uid"), eq(Long.class))).thenReturn(7L);
        when(claims.get(eq(JwtService.CLAIM_SOCIETY_ID), eq(String.class))).thenReturn(societyId);
        // V41: no session claim, as in tokens issued before it
        org.mockito.Mockito.lenient().when(claims.get(eq(JwtService.CLAIM_SESSION_ID), eq(String.class))).thenReturn(null);
        return claims;
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer society-token");
        return request;
    }

    @Test
    void approvedMemberRunsInTheSocietyAndContextIsClearedAfterwards() throws Exception {
        Claims claims = claims(SOCIETY);
        when(jwtService.parseAccessToken("society-token")).thenReturn(claims);
        when(userRepository.findById(7L)).thenReturn(Optional.of(activeUser()));
        CurrentSociety society = new CurrentSociety(1L, SOCIETY, "Demo Greens", "jn_soc_demo_greens", 7L,
                Set.of(SocietyRole.OWNER));
        when(societyAccessService.resolve(7L, SOCIETY)).thenReturn(Optional.of(society));
        AtomicReference<CurrentSociety> seenInsideChain = new AtomicReference<>();
        doAnswer(invocation -> {
            seenInsideChain.set(SocietyContext.current().orElse(null));
            return null;
        }).when(filterChain).doFilter(any(), any());

        filter.doFilter(request(), new MockHttpServletResponse(), filterChain);

        assertThat(seenInsideChain.get()).isEqualTo(society);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SocietyContext.current()).isEmpty();
    }

    @Test
    void removedMemberOrSuspendedSocietyIsNotAuthenticated() throws Exception {
        Claims claims = claims(SOCIETY);
        when(jwtService.parseAccessToken("society-token")).thenReturn(claims);
        when(userRepository.findById(7L)).thenReturn(Optional.of(activeUser()));
        when(societyAccessService.resolve(7L, SOCIETY)).thenReturn(Optional.empty());

        filter.doFilter(request(), new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(SocietyContext.current()).isEmpty();
    }

    @Test
    void filterWithoutSocietySupportRefusesSocietyTokens() throws Exception {
        JwtAuthenticationFilter plain = new JwtAuthenticationFilter(jwtService, userRepository);
        Claims claims = claims(SOCIETY);
        when(jwtService.parseAccessToken("society-token")).thenReturn(claims);
        when(userRepository.findById(7L)).thenReturn(Optional.of(activeUser()));

        plain.doFilter(request(), new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void normalTokenNeverSetsASociety() throws Exception {
        Claims claims = claims(null);
        when(jwtService.parseAccessToken("society-token")).thenReturn(claims);
        when(userRepository.findById(7L)).thenReturn(Optional.of(activeUser()));
        AtomicReference<Boolean> hadSociety = new AtomicReference<>();
        doAnswer(invocation -> {
            hadSociety.set(SocietyContext.current().isPresent());
            return null;
        }).when(filterChain).doFilter(any(), any());

        filter.doFilter(request(), new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(hadSociety.get()).isFalse();
    }
}

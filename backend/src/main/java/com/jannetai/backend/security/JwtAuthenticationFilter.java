package com.jannetai.backend.security;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAccessService;
import com.jannetai.backend.society.SocietyContext;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Stateless bearer-token authentication (SRS 27.1). On a missing/invalid
 * token this filter simply leaves the SecurityContext empty and continues
 * the chain - SecurityConfig's authorizeHttpRequests rules (backed by
 * Spring Security's own entry point) are what turn "no authentication" into
 * a 401/403, keeping this filter free of response-writing logic.
 *
 * <p>JanNet Society: a token with a society claim ({@code sid}) also sets
 * {@link SocietyContext} for the request, after a live check that the society
 * is ACTIVE and the person still holds an APPROVED membership. If that check
 * fails the request stays unauthenticated (401), so the app enters again.
 * The society context is always cleared when the request ends.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    /** Null only in unit tests that build the filter without society support; society tokens are then refused. */
    private final SocietyAccessService societyAccessService;

    @Autowired
    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository,
                                   SocietyAccessService societyAccessService) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.societyAccessService = societyAccessService;
    }

    /** Without society support (existing unit tests). */
    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        this(jwtService, userRepository, null);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                     @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain) throws ServletException, IOException {
        // A society must never leak from an earlier request on this thread.
        SocietyContext.clear();
        try {
            authenticate(request);
            filterChain.doFilter(request, response);
        } finally {
            SocietyContext.clear();
        }
    }

    private void authenticate(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header != null && header.startsWith(PREFIX) && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(PREFIX.length());
            try {
                // Audit GAP-001: parseAccessToken (not parseAndValidate) so an
                // MFA-pending token can never authenticate an API request.
                Claims claims = jwtService.parseAccessToken(token);
                Long userId = claims.get("uid", Long.class);
                Optional<User> user = userRepository.findById(userId);
                if (user.isPresent() && !isActiveSession(claims, user.get())) {
                    // V41: signed out, or the account was opened on another device.
                    if (user.get().getActiveSessionId() != null) {
                        request.setAttribute(RestAuthenticationEntryPoint.SESSION_REPLACED, Boolean.TRUE);
                    }
                } else if (user.isPresent()) {
                    UserPrincipal principal = new UserPrincipal(user.get());
                    // isEnabled/isAccountNonLocked reflect live status/lock state on
                    // every request, not just at token-issue time (SRS: suspended
                    // accounts and locked-out accounts must be rejected immediately).
                    if (principal.isEnabled() && principal.isAccountNonLocked()
                            && societyAllowed(claims, userId)) {
                        var authToken = new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities());
                        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                    }
                }
            } catch (JwtException | IllegalArgumentException ex) {
                // Invalid/expired/tampered token: leave unauthenticated, let
                // SecurityConfig's access rules produce the 401/403.
                SocietyContext.clear();
            }
        }
    }

    /**
     * V41: the token belongs to the device that is signed in now. A token
     * without a session (issued before V41) is accepted only while no newer
     * sign-in has taken the account.
     */
    private static boolean isActiveSession(Claims claims, User user) {
        return Objects.equals(claims.get(JwtService.CLAIM_SESSION_ID, String.class), user.getActiveSessionId());
    }

    /**
     * True for a normal token. For a society token, sets SocietyContext and
     * returns true only if the person may be in that society right now.
     */
    private boolean societyAllowed(Claims claims, Long userId) {
        String societyId = claims.get(JwtService.CLAIM_SOCIETY_ID, String.class);
        if (societyId == null) {
            return true;
        }
        if (societyAccessService == null) {
            return false;
        }
        var society = societyAccessService.resolve(userId, societyId);
        society.ifPresent(SocietyContext::set);
        return society.isPresent();
    }
}

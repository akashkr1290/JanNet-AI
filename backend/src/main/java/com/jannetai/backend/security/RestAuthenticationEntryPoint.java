package com.jannetai.backend.security;

import com.jannetai.backend.exception.SessionReplacedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jannetai.backend.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Ensures unauthenticated 401s use the same standard ErrorResponse shape
 * (PROJECT_INTEGRATION.md Section 2) as every other error in this backend,
 * instead of Spring Security's default HTML/plain-text response.
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    /** V41: request attribute set by JwtAuthenticationFilter when a newer sign-in took this session. */
    static final String SESSION_REPLACED = RestAuthenticationEntryPoint.class.getName() + ".sessionReplaced";

    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                          AuthenticationException authException) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        boolean replaced = Boolean.TRUE.equals(request.getAttribute(SESSION_REPLACED));
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(),
                replaced ? SessionReplacedException.CODE : "UNAUTHORIZED",
                replaced ? SessionReplacedException.MESSAGE : "Authentication is required to access this resource",
                request.getRequestURI());
        objectMapper.writeValue(response.getWriter(), body);
    }
}

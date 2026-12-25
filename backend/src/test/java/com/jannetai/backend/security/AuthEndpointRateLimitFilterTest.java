package com.jannetai.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class AuthEndpointRateLimitFilterTest {

    private final AuthEndpointRateLimitFilter filter =
            new AuthEndpointRateLimitFilter(new ObjectMapper().registerModule(new JavaTimeModule()), "", 2);

    private int call(String uri, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void tryingDifferentInvitationCodesCountsTogether() throws Exception {
        String path = "/api/v1/public/society-invitations/";
        assertThat(call(path + "AAAA-AAAA-AAAA", "10.0.0.1")).isEqualTo(200);
        assertThat(call(path + "BBBB-BBBB-BBBB", "10.0.0.1")).isEqualTo(200);
        assertThat(call(path + "CCCC-CCCC-CCCC", "10.0.0.1")).isEqualTo(429);
        assertThat(call(path + "CCCC-CCCC-CCCC", "10.0.0.2")).isEqualTo(200);
        assertThat(call("/api/v1/auth/login", "10.0.0.1")).isEqualTo(200);
    }
}

package com.jannetai.backend.security;

import com.jannetai.backend.config.JwtProperties;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JanNet Society: society tokens are ordinary access tokens plus the society claim. */
class JwtServiceSocietyTokenTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("this-is-a-test-secret-key-that-is-long-enough-for-hs256");
        properties.setAccessTokenExpiryMinutes(30);
        properties.setRefreshTokenExpiryDays(7);
        jwtService = new JwtService(properties);
        ReflectionTestUtils.setField(jwtService, "issuer", "jannet-ai-test");
        ReflectionTestUtils.invokeMethod(jwtService, "init");
    }

    private static User user() {
        return User.builder().userId(42L).mobileNumber("+911234567890").role(Role.CITIZEN)
                .fullName("Resident").build();
    }

    @Test
    void societyTokenAuthenticatesAndCarriesTheSociety() {
        String token = jwtService.generateSocietyAccessToken(user(), "society-public-id");
        Claims claims = jwtService.parseAccessToken(token);
        assertThat(claims.get(JwtService.CLAIM_SOCIETY_ID, String.class)).isEqualTo("society-public-id");
        assertThat(claims.get("uid", Long.class)).isEqualTo(42L);
        assertThat(claims.get("role", String.class)).isEqualTo("CITIZEN");
    }

    @Test
    void normalAccessTokenHasNoSociety() {
        Claims claims = jwtService.parseAccessToken(jwtService.generateAccessToken(user()));
        assertThat(claims.get(JwtService.CLAIM_SOCIETY_ID, String.class)).isNull();
    }

    @Test
    void societyIsRequired() {
        assertThatThrownBy(() -> jwtService.generateSocietyAccessToken(user(), " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

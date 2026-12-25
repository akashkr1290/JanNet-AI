package com.jannetai.backend.security;

import com.jannetai.backend.config.JwtProperties;
import com.jannetai.backend.entity.RefreshToken;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.exception.InvalidRefreshTokenException;
import com.jannetai.backend.exception.SessionReplacedException;
import com.jannetai.backend.repository.RefreshTokenRepository;
import com.jannetai.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** V41: one account, one device - and the older rule that a reused refresh token ends its family. */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock private RefreshTokenRepository tokens;
    @Mock private UserRepository users;

    private RefreshTokenService service;
    private User user;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setRefreshTokenExpiryDays(7);
        service = new RefreshTokenService(tokens, users, properties);
        user = User.builder().userId(1L).build();
        lenient().when(tokens.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void present(String family, LocalDateTime revokedAt) {
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.of(RefreshToken.builder().user(user)
                .familyId(family).expiresAt(LocalDateTime.now().plusDays(1)).revokedAt(revokedAt).build()));
    }

    @Test
    void newSignInBecomesTheOnlyDevice() {
        RefreshTokenService.IssuedToken issued = service.issueNewFamily(user, "device", "ip");

        String family = issued.entity().getFamilyId();
        verify(tokens).revokeOtherFamilies(eq(1L), eq(family), any());
        verify(users).setActiveSession(1L, family);
        assertThat(user.getActiveSessionId()).isEqualTo(family);
    }

    @Test
    void activeDeviceRenewsItsSession() {
        user.setActiveSessionId("phone");
        present("phone", null);

        assertThat(service.validateAndRotate("raw", "device", "ip").entity().getFamilyId()).isEqualTo("phone");
        verify(users, never()).setActiveSession(any(), any());
    }

    @Test
    void replacedDeviceIsToldWhyEvenThoughItsTokenIsAlreadyRevoked() {
        user.setActiveSessionId("laptop");
        present("phone", LocalDateTime.now().minusMinutes(5));

        assertThatThrownBy(() -> service.validateAndRotate("raw", "device", "ip"))
                .isInstanceOf(SessionReplacedException.class);
        verify(users, never()).clearActiveSession(any(), any());
    }

    @Test
    void firstDeviceToRenewAfterTheUpdateBecomesActive() {
        present("phone", null);

        service.validateAndRotate("raw", "device", "ip");

        verify(users).setActiveSession(1L, "phone");
        verify(tokens).revokeOtherFamilies(eq(1L), eq("phone"), any());
    }

    @Test
    void reusedTokenOfTheActiveDeviceSignsItOut() {
        user.setActiveSessionId("phone");
        present("phone", LocalDateTime.now().minusMinutes(5));

        assertThatThrownBy(() -> service.validateAndRotate("raw", "device", "ip"))
                .isInstanceOf(InvalidRefreshTokenException.class).isNotInstanceOf(SessionReplacedException.class);
        verify(tokens).revokeFamily(eq("phone"), any());
        verify(users).clearActiveSession(1L, "phone");
    }

    private void presentRotated(LocalDateTime revokedAt) {
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.of(RefreshToken.builder().user(user)
                .familyId("phone").expiresAt(LocalDateTime.now().plusDays(1)).revokedAt(revokedAt)
                .replacedByTokenId(9L).build()));
    }

    @Test
    void renewingTwiceBecauseTheAnswerWasLostDoesNotSignOut() {
        user.setActiveSessionId("phone");
        presentRotated(LocalDateTime.now().minusSeconds(10));

        assertThat(service.validateAndRotate("raw", "device", "ip").entity().getFamilyId()).isEqualTo("phone");
        verify(tokens, never()).revokeFamily(any(), any());
    }

    @Test
    void replacedTokenStillEndsTheSessionLater() {
        user.setActiveSessionId("phone");
        presentRotated(LocalDateTime.now().minusMinutes(2));

        assertThatThrownBy(() -> service.validateAndRotate("raw", "device", "ip"))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(tokens).revokeFamily(eq("phone"), any());
    }

    @Test
    void replacedTokenDoesNotWorkAfterSigningOut() {
        presentRotated(LocalDateTime.now().minusSeconds(10));

        assertThatThrownBy(() -> service.validateAndRotate("raw", "device", "ip"))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void signingOutEverywhereLeavesNoActiveDevice() {
        service.revokeAllForUser(1L);
        verify(users).setActiveSession(1L, null);
    }

    @Test
    void deviceNamesAreShortAndReadable() {
        assertThat(DeviceNames.of("Dart/3.5 (dart:io)")).isEqualTo("Phone app");
        assertThat(DeviceNames.of("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/140.0.0.0 Safari/537.36")).isEqualTo("Chrome on Windows");
        assertThat(DeviceNames.of("Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/140.0.0.0 Mobile Safari/537.36")).isEqualTo("Chrome on Android");
        assertThat(DeviceNames.of(null)).isEqualTo("Another device");
    }
}

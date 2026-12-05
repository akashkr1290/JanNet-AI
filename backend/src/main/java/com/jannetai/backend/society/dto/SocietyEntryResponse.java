package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyRole;

import java.util.Set;

/**
 * Result of entering a society (POST /api/v1/societies/{societyId}/enter).
 * The app sends accessToken on society requests; it expires like a normal
 * access token, after which the app refreshes the login and enters again.
 */
public record SocietyEntryResponse(
        String accessToken,
        String tokenType,
        long expiresInMinutes,
        String societyId,
        String societyName,
        Set<SocietyRole> roles) {
}

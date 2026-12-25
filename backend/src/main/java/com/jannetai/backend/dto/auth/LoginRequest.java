package com.jannetai.backend.dto.auth;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/v1/auth/login (SRS 18 table: "mobile_number/email, password").
 * identifier accepts either a mobile number or an email address.
 */
public record LoginRequest(
        @NotBlank
        String identifier,

        @NotBlank
        String password,

        /**
         * V41: what to do when the account is signed in on another device.
         * false = answer 409 SESSION_ACTIVE_ELSEWHERE so the app can ask first;
         * true or omitted (older apps) = sign in here and sign the other out.
         */
        Boolean takeOver
) {
    /** Without the V41 question: sign in here. */
    public LoginRequest(String identifier, String password) {
        this(identifier, password, null);
    }
}

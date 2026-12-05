package com.jannetai.backend.society;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * Derives each society MySQL user's password from
 * {@code app.society.credential-secret}, so no society password is stored
 * in any database or file.
 *
 * <p>password = base64url(HMAC-SHA256(secret, "jannet-society-db:v1:" + dbName)) + "-Aa1".
 * The suffix satisfies MySQL password-strength plugins (upper, lower, digit,
 * special); every character is in [A-Za-z0-9_-], so the password is also safe
 * to place inside quotes in CREATE USER / ALTER USER.
 *
 * <p>Changing the secret locks the application out of every existing society
 * database until each user's password is reset with the new value.
 */
@Component
public class SocietyCredentials {

    private static final String CONTEXT = "jannet-society-db:v1:";
    private static final String STRENGTH_SUFFIX = "-Aa1";

    private final SocietyProperties properties;

    public SocietyCredentials(SocietyProperties properties) {
        this.properties = properties;
    }

    /** The MySQL user name for a society database (same as the database name). */
    public String usernameFor(String dbName) {
        return SocietyNames.requireSocietyDbName(dbName);
    }

    public String passwordFor(String dbName) {
        SocietyNames.requireSocietyDbName(dbName);
        String secret = properties.getCredentialSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < SocietyProperties.MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "app.society.credential-secret (SOCIETY_DB_CREDENTIAL_SECRET) must be set and at least "
                            + SocietyProperties.MIN_SECRET_BYTES + " bytes long");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((CONTEXT + dbName).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + STRENGTH_SUFFIX;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA256 is not available", ex);
        }
    }
}

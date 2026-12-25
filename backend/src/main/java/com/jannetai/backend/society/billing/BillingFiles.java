package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Receipts and ledgers ready to download, so the app can open them in the browser without sending the login token.
 * The link has 256 random bits, works for a few minutes and lives only in this server's memory.
 */
@Component
public class BillingFiles {

    public static final String PUBLIC_PATH = "/api/v1/public/society-files/";
    static final Duration TTL = Duration.ofMinutes(10);
    static final int MAX_OPEN = 500;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record File(String name, byte[] pdf, Instant expiresAt) {
    }

    private final Map<String, File> files = new ConcurrentHashMap<>();

    public LinkResponse link(String name, byte[] pdf) {
        Instant now = Instant.now();
        files.values().removeIf(f -> !f.expiresAt().isAfter(now));
        if (files.size() >= MAX_OPEN) {
            throw BillingService.conflict("Many people download now. Try again in a few minutes");
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        files.put(token, new File(name, pdf, now.plus(TTL)));
        return new LinkResponse(PUBLIC_PATH + token);
    }

    public Optional<File> find(String token) {
        return Optional.ofNullable(files.get(token)).filter(f -> f.expiresAt().isAfter(Instant.now()));
    }
}

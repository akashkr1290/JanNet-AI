package com.jannetai.backend.service.complaint;

import com.jannetai.backend.client.ai.AiRelevanceResult;
import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.exception.PhotoNotRelevantException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Intake relevance gate: runs right after {@link ImageQualityGate} and BEFORE
 * ComplaintService.create, so a photo that shows no public civic problem
 * (a selfie, a room, a screenshot ...) never becomes a complaint, a stored
 * photo or an AI job.
 *
 * <ul>
 *   <li>ai-service {@code /relevance} decides (YOLOv11 detection always
 *       accepted, otherwise Gemini; a civic problem outside the six
 *       categories is accepted as GENERAL).</li>
 *   <li>If ai-service or Gemini cannot answer, the photo is ACCEPTED (team
 *       decision, Dec 2026): an outage must not stop citizens; the normal AI
 *       pipeline and the Verification Team still review the complaint.</li>
 *   <li>The app checks the photo right after it is taken
 *       ({@code POST /complaints/photo-check}); the same photo is checked again
 *       on submit, because the app's check can be skipped. Definite answers are
 *       cached by the photo's SHA-256 for {@code relevance-cache-minutes}, so
 *       the second check does not cost another Gemini call.</li>
 * </ul>
 */
@Component
public class PhotoRelevanceGate {

    private static final Logger log = LoggerFactory.getLogger(PhotoRelevanceGate.class);
    static final int MAX_CACHE_ENTRIES = 1000;
    static final String DEFAULT_MESSAGE = "This photo does not seem to show a public problem. "
            + "Please take a clear photo of the problem itself.";

    private final AiServiceClient aiServiceClient;
    private final AiServiceProperties aiServiceProperties;
    private final Map<String, CachedResult> cache = new ConcurrentHashMap<>();
    Clock clock = Clock.systemUTC();

    @Value("${app.photo.relevance-gate-enabled:true}")
    boolean enabled = true;

    @Value("${app.photo.relevance-cache-minutes:15}")
    long cacheMinutes = 15;

    private record CachedResult(AiRelevanceResult result, Instant expiresAt) {
    }

    public PhotoRelevanceGate(AiServiceClient aiServiceClient, AiServiceProperties aiServiceProperties) {
        this.aiServiceClient = aiServiceClient;
        this.aiServiceProperties = aiServiceProperties;
    }

    /**
     * Throws {@link PhotoNotRelevantException} when the AI says the photo shows
     * no civic problem. Returns the AI's answer when it gave one; empty when the
     * check is off, the photo is missing/unreadable (ComplaintService reports
     * that) or ai-service could not be reached (photo accepted).
     */
    public Optional<AiRelevanceResult> check(MultipartFile photo, String description) {
        if (!enabled || !aiServiceProperties.isEnabled() || photo == null || photo.isEmpty()) {
            return Optional.empty();
        }
        byte[] bytes;
        try {
            bytes = photo.getBytes();
        } catch (IOException e) {
            return Optional.empty();
        }
        String key = sha256(bytes);
        AiRelevanceResult result = cached(key);
        if (result == null) {
            try {
                result = aiServiceClient.checkRelevance(Base64.getEncoder().encodeToString(bytes), description);
            } catch (AiServiceCallException e) {
                log.warn("Photo relevance check unavailable [{}] - accepting the photo; AI review follows",
                        e.getErrorCode());
                return Optional.empty();
            }
            if (!"FALLBACK".equals(result.decidedBy())) {
                remember(key, result);
            }
        }
        if (!result.relevant()) {
            log.info("Photo rejected at intake: not a civic problem (decidedBy={}, reason={})",
                    result.decidedBy(), result.reason());
            throw new PhotoNotRelevantException(
                    result.message() != null && !result.message().isBlank() ? result.message() : DEFAULT_MESSAGE,
                    result.reason());
        }
        return Optional.of(result);
    }

    private AiRelevanceResult cached(String key) {
        CachedResult hit = cache.get(key);
        if (hit == null) {
            return null;
        }
        if (hit.expiresAt().isBefore(clock.instant())) {
            cache.remove(key);
            return null;
        }
        return hit.result();
    }

    private void remember(String key, AiRelevanceResult result) {
        Instant now = clock.instant();
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            cache.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
            if (cache.size() >= MAX_CACHE_ENTRIES) {
                cache.clear();
            }
        }
        cache.put(key, new CachedResult(result, now.plus(Duration.ofMinutes(cacheMinutes))));
    }

    int cacheSize() {
        return cache.size();
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}

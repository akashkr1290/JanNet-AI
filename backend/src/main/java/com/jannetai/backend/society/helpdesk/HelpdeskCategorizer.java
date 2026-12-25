package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.client.ai.AiSocietyCategorizeRequest;
import com.jannetai.backend.client.ai.AiSocietyCategorizeResult;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Asks ai-service which category a new complaint belongs to. The complaint is
 * routed automatically only when ai-service is sure and the category exists
 * in this society; otherwise it waits for the maintenance team
 * (NEEDS_CATEGORY). An ai-service failure never blocks filing.
 */
@Component
public class HelpdeskCategorizer {

    private static final Logger log = LoggerFactory.getLogger(HelpdeskCategorizer.class);

    /**
     * @param categoryCode   the category to use now, or null when the team must pick it
     * @param aiCategory     ai-service's guess (kept even when not sure), or null
     * @param fallbackReason why no automatic category, or null
     */
    public record Outcome(String categoryCode, String aiCategory, BigDecimal confidence, String summary,
                          String fallbackReason) {

        public boolean sure() {
            return categoryCode != null;
        }
    }

    private final AiServiceClient aiServiceClient;
    private final AiServiceProperties aiServiceProperties;

    public HelpdeskCategorizer(AiServiceClient aiServiceClient, AiServiceProperties aiServiceProperties) {
        this.aiServiceClient = aiServiceClient;
        this.aiServiceProperties = aiServiceProperties;
    }

    public Outcome categorize(String description, String locationType, MultipartFile firstPhoto,
                              List<HelpdeskCategoryResponse> categories) {
        if (!aiServiceProperties.isEnabled()) {
            return new Outcome(null, null, null, null, "AI_DISABLED");
        }
        AiSocietyCategorizeResult result;
        try {
            result = aiServiceClient.categorizeSocietyComplaint(
                    new AiSocietyCategorizeRequest(description, locationType, HelpdeskMedia.base64(firstPhoto),
                            categories.stream().map(c -> new AiSocietyCategorizeRequest.Category(c.code(), c.name())).toList()));
        } catch (AiServiceCallException | IllegalStateException e) {
            log.warn("Society complaint category: ai-service call failed ({}); the maintenance team will pick it",
                    e instanceof AiServiceCallException ace ? ace.getErrorCode() : e.getClass().getSimpleName());
            return new Outcome(null, null, null, null,
                    e instanceof AiServiceCallException ace ? ace.getErrorCode() : "AI_SERVICE_ERROR");
        }
        String guess = result.category() == null ? null : result.category().strip().toUpperCase();
        boolean known = guess != null && categories.stream().anyMatch(c -> c.code().equals(guess));
        BigDecimal confidence = BigDecimal.valueOf(Math.max(0, Math.min(1, result.confidence())))
                .setScale(3, RoundingMode.HALF_UP);
        String summary = result.summary() == null ? null : HelpdeskStore.truncate(result.summary().strip(), 300);
        String reason = result.fallbackReason() == null ? null : HelpdeskStore.truncate(result.fallbackReason(), 120);
        if (!known) {
            return new Outcome(null, null, confidence, summary, reason == null ? "UNKNOWN_CATEGORY" : reason);
        }
        if (result.needsReview()) {
            return new Outcome(null, guess, confidence, summary, reason == null ? "LOW_CONFIDENCE" : reason);
        }
        return new Outcome(guess, guess, confidence, summary, reason);
    }
}

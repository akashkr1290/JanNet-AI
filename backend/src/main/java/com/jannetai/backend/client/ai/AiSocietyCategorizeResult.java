package com.jannetai.backend.client.ai;

/**
 * JanNet Society helpdesk: ai-service's category answer.
 *
 * @param category       one of the society database's helpdesk_categories codes
 * @param confidence     0..1
 * @param needsReview    true when the maintenance team must pick the category by hand
 * @param summary        a short English line for the maintenance team, or null
 * @param source         GEMINI or KEYWORDS
 * @param fallbackReason why Gemini was not used, or null
 */
public record AiSocietyCategorizeResult(
        String category,
        double confidence,
        boolean needsReview,
        String summary,
        String source,
        String fallbackReason
) {
}

package com.jannetai.backend.client.ai;

import java.util.List;

/**
 * JanNet Society community board: ai-service's check of a post or comment
 * ({@code POST /api/v1/ai/society/moderate}, ai-service/app/schemas/society.py).
 *
 * @param verdict        ALLOW (show now) or HOLD (Society Admin reviews it)
 * @param reasons        ABUSE, THREAT, SPAM, PERSONAL_DATA, SEXUAL, HATE
 * @param note           short reason for the Society Admin, or null
 * @param source         RULES or GEMINI
 * @param fallbackReason why Gemini was not used, or null
 */
public record AiModerationResult(
        String verdict,
        List<String> reasons,
        String note,
        String source,
        String fallbackReason
) {
    public boolean hold() {
        return "HOLD".equals(verdict);
    }
}

package com.jannetai.backend.client.ai;

import java.util.List;

/**
 * JanNet Society helpdesk: body of ai-service's
 * {@code POST /api/v1/ai/society/categorize} (ai-service/app/schemas/society.py).
 *
 * @param description  the resident's own words, any language (at most 2000 characters)
 * @param locationType FLAT or COMMON
 * @param imageBase64  the first photo, or null; ai-service sends it to Gemini only
 *                     when SOCIETY_SEND_PHOTOS_TO_GEMINI is on
 * @param categories   the categories this society uses, also the ones it added itself
 */
public record AiSocietyCategorizeRequest(
        String description,
        String locationType,
        String imageBase64,
        List<Category> categories
) {

    public record Category(String code, String name) {
    }
}

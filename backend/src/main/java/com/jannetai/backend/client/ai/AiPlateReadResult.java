package com.jannetai.backend.client.ai;

/**
 * JanNet Society gate: ai-service's answer for a number plate photo
 * ({@code POST /api/v1/ai/society/plate}, ai-service/app/schemas/society.py).
 *
 * @param status     FOUND, NO_PLATE, OCR_UNAVAILABLE or NOT_AN_IMAGE
 * @param plate      capitals and digits only (UP32AB1234), or null
 * @param display    the plate with spaces (UP 32 AB 1234), or null
 * @param confidence 0..1
 * @param source     OCR, GEMINI or NONE
 * @param rawText    what OCR read (at most 200 characters), or null
 */
public record AiPlateReadResult(
        String status,
        String plate,
        String display,
        double confidence,
        String source,
        String rawText
) {
    public boolean found() {
        return "FOUND".equals(status) && plate != null && !plate.isBlank();
    }
}

package com.jannetai.backend.client.ai;

/**
 * ai-service {@code POST /api/v1/ai/relevance} response (snake_case on the wire):
 * does the photo show a public civic problem at all? Asked before a complaint
 * is stored. {@code decidedBy} is YOLO, GEMINI or FALLBACK (Gemini could not
 * answer, photo accepted); {@code message} is the citizen-facing text when
 * {@code relevant} is false; {@code category} is only a hint.
 */
public record AiRelevanceResult(
        boolean relevant,
        String decidedBy,
        String category,
        String reason,
        String fallbackReason,
        String message,
        boolean geminiUsed
) {
}

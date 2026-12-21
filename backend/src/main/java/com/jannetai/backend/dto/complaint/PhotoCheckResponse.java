package com.jannetai.backend.dto.complaint;

/**
 * {@code POST /api/v1/complaints/photo-check} - the photo can be used for a
 * complaint. A photo that cannot be used is answered with 422 instead
 * (IMAGE_QUALITY_REJECTED or PHOTO_NOT_RELEVANT), the same as on submit.
 *
 * @param suggestedCategory the AI's guess (hint only, may be null)
 * @param checkedBy         YOLO, GEMINI, FALLBACK (Gemini could not answer, accepted) or SKIPPED (check off or ai-service unreachable)
 */
public record PhotoCheckResponse(boolean acceptable, String suggestedCategory, String checkedBy) {
}

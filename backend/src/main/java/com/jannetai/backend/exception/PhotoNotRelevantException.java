package com.jannetai.backend.exception;

/**
 * The photo does not show a public civic problem (ai-service /relevance said
 * no). NO complaint is created; mapped to 422 PHOTO_NOT_RELEVANT with the
 * citizen-facing message, so the app can ask for a photo of the problem.
 */
public class PhotoNotRelevantException extends RuntimeException {

    private final String reason;

    public PhotoNotRelevantException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    /** The AI's short reason (for example "A selfie of a person"), may be null. */
    public String getReason() {
        return reason;
    }
}

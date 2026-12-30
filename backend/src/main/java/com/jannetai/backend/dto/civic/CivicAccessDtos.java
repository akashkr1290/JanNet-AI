package com.jannetai.backend.dto.civic;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Requests and answers of the switch and passcode for the Civic side (CivicAccessService). */
public final class CivicAccessDtos {

    private CivicAccessDtos() {
    }

    /** May this person open the Civic side? everyone: it is open without a passcode. */
    public record CivicAccessResponse(boolean open, boolean everyone) {
    }

    public record CivicPasscodeRequest(@NotBlank @Size(max = 64) String passcode) {
    }

    /** What an administrator sees. The passcode itself can never be read again. */
    public record CivicAccessAdminResponse(boolean openForEveryone, boolean passcodeSet) {
    }

    /** An empty passcode keeps the one that is set. */
    public record CivicAccessUpdateRequest(@NotNull Boolean openForEveryone, @Size(max = 64) String newPasscode) {
    }
}

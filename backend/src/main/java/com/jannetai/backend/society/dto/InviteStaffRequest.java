package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyRole;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Society Admin invites a GUARD, WORKER or MAINTENANCE person by mobile number. */
public record InviteStaffRequest(
        @NotNull @Pattern(regexp = "^[6-9]\\d{9}$", message = "must be a valid 10-digit mobile number")
        String mobileNumber,
        @NotNull SocietyRole role) {
}

package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyRole;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Society Admin gives an existing JanNet account a staff role:
 * SOCIETY_ADMIN, TREASURER, COMMITTEE, MAINTENANCE, WORKER or GUARD. The person must have
 * registered in the JanNet app with this mobile number first.
 */
public record AddStaffRequest(
        @NotNull @Pattern(regexp = "^[6-9]\\d{9}$", message = "must be a valid 10-digit mobile number")
        String mobileNumber,
        @NotNull SocietyRole role) {
}

package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Super Admin creates a society (POST /api/v1/admin/societies).
 * slug is the short code that names the society's database (jn_soc_&lt;slug&gt;)
 * and can never change.
 */
public record CreateSocietyRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Pattern(regexp = "^[a-z][a-z0-9_]{2,23}$",
                message = "3-24 characters: lower-case letters, digits or _, starting with a letter") String slug,
        @Size(max = 255) String addressLine,
        @Size(max = 100) String city,
        @Size(max = 100) String state,
        @Pattern(regexp = "^[1-9][0-9]{5}$", message = "6-digit PIN code") String pincode,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {
}

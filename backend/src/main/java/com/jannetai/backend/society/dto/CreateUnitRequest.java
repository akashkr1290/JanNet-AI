package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Society Admin adds one unit. blockId is optional (villa-only societies have no blocks). */
public record CreateUnitRequest(
        @Size(max = 36) String blockId,
        @NotBlank @Size(max = 40) String label,
        @Pattern(regexp = "^(FLAT|VILLA|SHOP|OTHER)$", message = "FLAT, VILLA, SHOP or OTHER") String unitType,
        @Min(-5) @Max(200) Integer floor) {
}

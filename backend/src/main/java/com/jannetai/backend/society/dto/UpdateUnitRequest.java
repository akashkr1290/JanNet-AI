package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Society Admin changes one unit. All values are replaced; no blockId or floor means none. */
public record UpdateUnitRequest(
        @Size(max = 36) String blockId,
        @NotBlank @Size(max = 40) String label,
        @NotNull @Pattern(regexp = "^(FLAT|VILLA|SHOP|OTHER)$", message = "FLAT, VILLA, SHOP or OTHER") String unitType,
        @Min(-5) @Max(200) Integer floor) {
}

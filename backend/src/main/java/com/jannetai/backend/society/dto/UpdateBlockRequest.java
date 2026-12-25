package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Society Admin renames a block or changes its kind. */
public record UpdateBlockRequest(
        @NotBlank @Size(max = 60) String name,
        @NotNull @Pattern(regexp = "^(TOWER|PHASE|LANE|OTHER)$", message = "TOWER, PHASE, LANE or OTHER") String kind) {
}

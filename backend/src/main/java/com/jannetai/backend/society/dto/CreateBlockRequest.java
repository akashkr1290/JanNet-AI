package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Society Admin adds a block. kind: TOWER (default), PHASE, LANE or OTHER. */
public record CreateBlockRequest(
        @NotBlank @Size(max = 60) String name,
        @Pattern(regexp = "^(TOWER|PHASE|LANE|OTHER)$", message = "TOWER, PHASE, LANE or OTHER") String kind) {
}

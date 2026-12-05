package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.UnitLabelGenerator;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Society Admin creates many units at once.
 * FLOORS: prefix + floor + 2-digit number (fromFloor, toFloor, unitsPerFloor).
 * SERIES: prefix + number (startNumber, endNumber).
 * Labels that already exist are skipped.
 */
public record GenerateUnitsRequest(
        @NotNull UnitLabelGenerator.Mode mode,
        @Size(max = 36) String blockId,
        @Size(max = 20) String prefix,
        Integer fromFloor,
        Integer toFloor,
        Integer unitsPerFloor,
        Integer startNumber,
        Integer endNumber,
        @Pattern(regexp = "^(FLAT|VILLA|SHOP|OTHER)$", message = "FLAT, VILLA, SHOP or OTHER") String unitType) {
}

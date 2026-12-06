package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Society Admin pastes a unit list: label,block,type,floor per line (see UnitCsvParser). */
public record ImportUnitsRequest(@NotBlank @Size(max = 300_000) String csv) {
}

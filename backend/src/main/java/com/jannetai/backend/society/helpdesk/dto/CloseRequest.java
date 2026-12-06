package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** The resident closes a fixed complaint, optionally rating the work 1 to 5. */
public record CloseRequest(@Min(1) @Max(5) Integer rating, @Size(max = 500) String comment) {
}

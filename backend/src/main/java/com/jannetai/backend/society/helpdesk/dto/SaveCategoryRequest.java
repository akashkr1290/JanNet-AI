package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Society Admin adds or changes a helpdesk category: its name and the hours until a complaint counts as late. */
public record SaveCategoryRequest(
        @NotNull @Size(min = 2, max = 40)
        @Pattern(regexp = "^[\\p{L}\\p{M}\\p{N} &/,.-]*$", message = "may only have letters, digits, spaces and & / , . -")
        String name,
        @NotNull @Min(1) @Max(720) Integer slaHours) {
}

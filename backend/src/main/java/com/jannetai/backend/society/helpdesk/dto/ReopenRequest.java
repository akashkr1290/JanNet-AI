package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The resident says the problem is not fixed. */
public record ReopenRequest(@NotBlank @Size(max = 500) String reason) {
}

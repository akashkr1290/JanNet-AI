package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.NotBlank;

/** The maintenance team picks or corrects a complaint's category. */
public record SetCategoryRequest(@NotBlank String categoryCode) {
}

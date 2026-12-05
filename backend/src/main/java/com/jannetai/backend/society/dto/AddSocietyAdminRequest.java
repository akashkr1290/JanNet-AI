package com.jannetai.backend.society.dto;

import jakarta.validation.constraints.NotNull;

/** Super Admin names an existing JanNet account as a society's Society Admin. */
public record AddSocietyAdminRequest(@NotNull Long userId) {
}

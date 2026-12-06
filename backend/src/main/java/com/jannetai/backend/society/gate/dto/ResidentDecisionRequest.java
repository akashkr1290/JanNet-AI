package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/** APPROVE, DENY or LEAVE_AT_GATE (deliveries only). */
public record ResidentDecisionRequest(@NotBlank String decision) {
}

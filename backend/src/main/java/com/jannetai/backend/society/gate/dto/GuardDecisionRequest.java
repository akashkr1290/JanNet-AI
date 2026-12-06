package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * The guard decides after phoning the flat: LET_IN, TURN_AWAY or KEEP_PARCEL
 * (deliveries). {@code note} says who was called; required for LET_IN.
 */
public record GuardDecisionRequest(@NotBlank String decision, String note) {
}

package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/** The guard lets a registered resident vehicle in. */
public record VehicleEnterRequest(@NotBlank String plate) {
}

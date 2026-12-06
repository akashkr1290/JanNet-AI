package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/** The guard enters a guest's 6-digit code; the vehicle number is optional. */
public record UsePassRequest(@NotBlank String code, String vehiclePlate) {
}

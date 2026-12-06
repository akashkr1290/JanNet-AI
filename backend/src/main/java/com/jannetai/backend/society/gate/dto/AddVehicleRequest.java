package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/** A resident adds a vehicle of their flat: CAR, BIKE or OTHER, with an optional note ("White Swift"). */
public record AddVehicleRequest(@NotBlank String unitId, @NotBlank String plate, String vehicleType, String note) {
}

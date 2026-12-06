package com.jannetai.backend.society.gate.dto;

/**
 * The number read from the guard's photo. {@code readStatus}: FOUND, NO_PLATE
 * or UNAVAILABLE (AI off or not reachable); the guard can always type the
 * number. {@code check} is filled when a plate was found.
 */
public record PlateReadResponse(String readStatus, double confidence, VehicleCheckResponse check) {
}

package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

/** Block a mobile number and/or a vehicle number (at least one), with a reason guards will see. */
public record AddBlockRequest(String personName, String phone, String vehiclePlate, @NotBlank String reason) {
}

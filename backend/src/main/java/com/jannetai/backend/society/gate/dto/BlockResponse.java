package com.jannetai.backend.society.gate.dto;

import java.time.LocalDateTime;

/** A person or vehicle the Society Admin blocked at the gate. */
public record BlockResponse(
        String blockId,
        String personName,
        String phone,
        String vehiclePlate,
        String vehicleDisplay,
        String reason,
        LocalDateTime createdAt
) {
}

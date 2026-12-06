package com.jannetai.backend.society.gate.dto;

import java.time.LocalDateTime;

/** A resident's own vehicle (passes the gate without a request). */
public record VehicleResponse(
        String vehicleId,
        String unitId,
        String unitLabel,
        String plate,
        String display,
        String vehicleType,
        String note,
        LocalDateTime createdAt
) {
}

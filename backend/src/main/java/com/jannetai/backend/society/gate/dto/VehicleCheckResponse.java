package com.jannetai.backend.society.gate.dto;

/**
 * What the guard learns about a vehicle number: a resident's own vehicle (or
 * null), the reason when the Society Admin blocked it (or null), and its row
 * if it is inside now (to mark the exit).
 */
public record VehicleCheckResponse(
        String plate,
        String display,
        VehicleResponse residentVehicle,
        String blockedReason,
        GateEntryResponse insideEntry
) {
}

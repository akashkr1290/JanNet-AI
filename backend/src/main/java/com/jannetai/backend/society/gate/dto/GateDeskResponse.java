package com.jannetai.backend.society.gate.dto;

import java.util.List;

/**
 * The guard's screen: visitors waiting for an answer, people and vehicles
 * inside now, parcels kept at the gate and today's latest rows.
 */
public record GateDeskResponse(
        List<GateEntryResponse> waiting,
        List<GateEntryResponse> inside,
        List<GateEntryResponse> parcels,
        List<GateEntryResponse> today
) {
}

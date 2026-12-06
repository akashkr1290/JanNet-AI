package com.jannetai.backend.society.gate.dto;

import java.time.LocalDateTime;

/**
 * One row of the gate register. {@code visitorPhone} is shown to the guard
 * desk only. {@code photoUrl} is a short-lived link (15 minutes) or null.
 */
public record GateEntryResponse(
        String entryId,
        String number,
        String kind,
        String visitorName,
        String visitorPhone,
        int guestCount,
        String vehiclePlate,
        String vehicleType,
        String company,
        String unitId,
        String unitLabel,
        String status,
        String approvedVia,
        String decidedByName,
        String guardName,
        String guardNote,
        String photoUrl,
        LocalDateTime createdAt,
        LocalDateTime enteredAt,
        LocalDateTime exitedAt,
        LocalDateTime collectedAt,
        long waitingSeconds,
        boolean noResidentInApp,
        GateActions actions
) {
}

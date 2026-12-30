package com.jannetai.backend.society.gate.dto;

import java.time.LocalDateTime;

/** A panic button alert: OPEN, ACKNOWLEDGED (a guard is on the way) or RESOLVED. */
public record SosResponse(
        String alertId,
        String raisedByName,
        String raisedByRole,
        String unitLabel,
        String message,
        String status,
        String acknowledgedByName,
        LocalDateTime acknowledgedAt,
        String resolvedByName,
        LocalDateTime resolvedAt,
        String resolutionNote,
        LocalDateTime createdAt,
        boolean mine,
        boolean canAcknowledge,
        boolean canResolve,
        /* Mobile number of the person, for the guard desk while the alert is open. */
        String raisedByPhone
) {
}

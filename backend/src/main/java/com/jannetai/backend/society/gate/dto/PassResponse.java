package com.jannetai.backend.society.gate.dto;

import java.time.LocalDateTime;

/**
 * A visitor code. {@code regular}: it works every time until {@code validUntil}. {@code code} is shown only to the resident who made it (and
 * to the guard who checks it). {@code shareText} is a ready message for the
 * guest (times in Indian time). {@code linkPath}: a page with the code as a QR
 * code for the guest to show at the gate (VisitorCodePage).
 */
public record PassResponse(
        String passId,
        String code,
        String unitId,
        String unitLabel,
        String guestName,
        String kind,
        int guestCount,
        String vehiclePlate,
        LocalDateTime validFrom,
        LocalDateTime validUntil,
        String status,
        LocalDateTime usedAt,
        LocalDateTime createdAt,
        String createdByName,
        String shareText,
        boolean regular,
        String linkPath
) {
}

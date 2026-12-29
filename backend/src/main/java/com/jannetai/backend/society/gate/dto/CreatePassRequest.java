package com.jannetai.backend.society.gate.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

/**
 * A resident pre-approves a guest. {@code validFrom} is Indian time (default
 * now, at most 30 days ahead); the code works for {@code validHours} hours
 * (1 to 72, default 12) and only once. With {@code validDays} (2 to 90) it works
 * every time for that many days instead.
 */
public record CreatePassRequest(
        @NotBlank String unitId,
        @NotBlank String guestName,
        String kind,
        Integer guestCount,
        String vehiclePlate,
        LocalDateTime validFrom,
        Integer validHours,
        Integer validDays
) {
}

package com.jannetai.backend.society.helpdesk.dto;

import java.time.LocalDateTime;

/** One complaint in a list (resident's own list, maintenance queue, worker's jobs). Times are UTC. */
public record ComplaintSummary(
        String complaintId,
        String number,
        String status,
        String categoryCode,
        String categoryName,
        String unitLabel,
        String locationType,
        String title,
        String workerName,
        boolean escalated,
        LocalDateTime createdAt,
        LocalDateTime dueAt
) {
}

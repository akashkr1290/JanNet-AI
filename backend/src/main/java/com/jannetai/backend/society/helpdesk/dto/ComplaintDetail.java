package com.jannetai.backend.society.helpdesk.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One complaint with photos, history and the buttons the viewer may use.
 * {@code raisedByName} is filled for the maintenance team and Society Admin only.
 * Times are UTC.
 */
public record ComplaintDetail(
        String complaintId,
        String number,
        String status,
        String categoryCode,
        String categoryName,
        String categorySource,
        BigDecimal aiConfidence,
        String aiSummary,
        String unitLabel,
        String locationType,
        String description,
        String raisedByName,
        String workerMembershipId,
        String workerName,
        String resolutionNote,
        Integer rating,
        String ratingComment,
        int reopenCount,
        boolean escalated,
        LocalDateTime createdAt,
        LocalDateTime dueAt,
        LocalDateTime resolvedAt,
        LocalDateTime closedAt,
        String closedBy,
        List<MediaItem> photos,
        List<EventItem> history,
        ComplaintActions actions
) {
}

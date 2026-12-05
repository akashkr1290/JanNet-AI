package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;

/**
 * One of the caller's society memberships (GET /api/v1/societies/mine).
 * {@code unitId} is the flat's public id (null for staff roles); the helpdesk
 * uses it to file a complaint for that flat.
 */
public record MembershipResponse(
        String membershipId,
        String societyId,
        String societyName,
        SocietyStatus societyStatus,
        SocietyRole role,
        MembershipStatus status,
        String unitLabel,
        String unitId) {
}

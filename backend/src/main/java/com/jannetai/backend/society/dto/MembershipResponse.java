package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;

/** One of the caller's society memberships (GET /api/v1/societies/mine). */
public record MembershipResponse(
        String membershipId,
        String societyId,
        String societyName,
        SocietyStatus societyStatus,
        SocietyRole role,
        MembershipStatus status,
        String unitLabel) {
}

package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.ProofType;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;

/**
 * One of the caller's society memberships (GET /api/v1/societies/mine).
 * {@code unitId} is the flat's public id (null for staff roles); the helpdesk
 * uses it to file a complaint for that flat. proofAdded and proofRequested
 * matter while the request is PENDING.
 */
public record MembershipResponse(
        String membershipId,
        String societyId,
        String societyName,
        SocietyStatus societyStatus,
        SocietyRole role,
        MembershipStatus status,
        String unitLabel,
        String unitId,
        ProofType proofType,
        boolean proofAdded,
        boolean proofRequested,
        HouseSide familyOf) {

    public static MembershipResponse of(SocietyMembership m, Society society) {
        return new MembershipResponse(m.getPublicId(), society.getPublicId(), society.getName(), society.getStatus(),
                m.getRole(), m.getStatus(), m.getUnitLabel(), m.getUnitPublicId(), m.getProofType(),
                m.getProofKey() != null, m.getProofRequestedAt() != null, m.getFamilyOf());
    }
}

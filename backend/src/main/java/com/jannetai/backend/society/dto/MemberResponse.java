package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.ProofType;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;

import java.time.LocalDateTime;

/**
 * A member or join request as the Society Admin (or a flat's owner) sees it.
 * The mobile number is masked to its last 4 digits. checks is filled for the
 * Society Admin only. removalAskedBy: another Society Admin wants to remove this
 * one and a second yes is missing.
 */
public record MemberResponse(
        String membershipId,
        Long userId,
        String fullName,
        String mobileLast4,
        SocietyRole role,
        MembershipStatus status,
        String unitLabel,
        LocalDateTime requestedAt,
        HouseSide familyOf,
        Checks checks,
        String unitId,
        String removalAskedBy) {

    /**
     * What the Society Admin can check before approving.
     *
     * @param contactVerified the person confirmed a mobile number or e-mail with a code
     * @param flatOwner       name of an approved owner of the flat, or null
     * @param proofNeeded     the Society Admin can approve only with a proof
     */
    public record Checks(boolean contactVerified, String flatOwner, boolean proofNeeded, ProofType proofType,
                         boolean proofAdded, boolean proofRequested) {
    }

    public MemberResponse askedToRemoveBy(String name) {
        return new MemberResponse(membershipId, userId, fullName, mobileLast4, role, status, unitLabel, requestedAt,
                familyOf, checks, unitId, name);
    }

    public static MemberResponse of(SocietyMembership m) {
        return of(m, null);
    }

    public static MemberResponse of(SocietyMembership m, Checks checks) {
        String mobile = m.getUser().getMobileNumber();
        String last4 = mobile == null || mobile.length() < 4 ? null : mobile.substring(mobile.length() - 4);
        return new MemberResponse(m.getPublicId(), m.getUser().getUserId(), m.getUser().getFullName(), last4,
                m.getRole(), m.getStatus(), m.getUnitLabel(), m.getCreatedAt(), m.getFamilyOf(), checks,
                m.getUnitPublicId(), null);
    }
}

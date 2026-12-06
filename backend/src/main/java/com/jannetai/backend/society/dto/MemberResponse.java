package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;

import java.time.LocalDateTime;

/**
 * A member or join request as the Society Admin (or a flat's owner) sees it.
 * The mobile number is masked to its last 4 digits.
 */
public record MemberResponse(
        String membershipId,
        Long userId,
        String fullName,
        String mobileLast4,
        SocietyRole role,
        MembershipStatus status,
        String unitLabel,
        LocalDateTime requestedAt) {

    public static MemberResponse of(SocietyMembership m) {
        String mobile = m.getUser().getMobileNumber();
        String last4 = mobile == null || mobile.length() < 4 ? null : mobile.substring(mobile.length() - 4);
        return new MemberResponse(m.getPublicId(), m.getUser().getUserId(), m.getUser().getFullName(), last4,
                m.getRole(), m.getStatus(), m.getUnitLabel(), m.getCreatedAt());
    }
}

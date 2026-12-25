package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyRole;

import java.time.LocalDateTime;

/**
 * An open invitation for the Society Admin. code, link and shareText are only
 * in the answer that creates it; later nobody can read them again.
 */
public record InvitationResponse(String invitationId, SocietyRole role, String mobileLast4, LocalDateTime expiresAt,
                                 String code, String link, String shareText) {

    public static InvitationResponse of(SocietyInvitation i) {
        return created(i, null, null, null);
    }

    public static InvitationResponse created(SocietyInvitation i, String code, String link, String shareText) {
        return new InvitationResponse(i.getPublicId(), i.getRole(), last4(i.getMobileNumber()), i.getExpiresAt(),
                code, link, shareText);
    }

    static String last4(String mobile) {
        return mobile.substring(Math.max(0, mobile.length() - 4));
    }
}

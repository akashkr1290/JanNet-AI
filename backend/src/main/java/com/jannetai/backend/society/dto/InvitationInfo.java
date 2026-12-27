package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyRole;

import java.time.LocalDateTime;

/** What a person sees who opens an invitation link, before signing in. unitLabel and invitedBy: only for a flat. */
public record InvitationInfo(String societyName, SocietyRole role, String unitLabel, String invitedBy,
                             String mobileLast4, LocalDateTime expiresAt) {

    public static InvitationInfo of(SocietyInvitation i) {
        return new InvitationInfo(i.getSociety().getName(), i.getRole(), i.getUnitLabel(),
                i.getUnitLabel() == null || i.getInvitedBy() == null ? null : i.getInvitedBy().getFullName(),
                InvitationResponse.last4(i.getMobileNumber()), i.getExpiresAt());
    }
}

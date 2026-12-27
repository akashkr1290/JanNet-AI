package com.jannetai.backend.society.entity;

import com.jannetai.backend.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A one-time link for one mobile number to join a society as staff (V43) or a flat (V44). */
@Entity
@Table(name = "society_invitations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SocietyInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invitation_id")
    private Long invitationId;

    @Column(name = "public_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "society_id", nullable = false)
    private Society society;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private SocietyRole role;

    /** Only for co-owner, tenant and family. */
    @Column(name = "unit_public_id", length = 36, columnDefinition = "CHAR(36)")
    private String unitPublicId;

    @Column(name = "unit_label", length = 40)
    private String unitLabel;

    @Enumerated(EnumType.STRING)
    @Column(name = "family_of", length = 10)
    private HouseSide familyOf;

    @Column(name = "stay_until")
    private LocalDate stayUntil;

    @Column(name = "mobile_number", nullable = false, length = 15)
    private String mobileNumber;

    /** SHA-256 (hex) of the code in the link; the code itself is never stored. */
    @Column(name = "code_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String codeHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invited_by")
    private User invitedBy;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accepted_by")
    private User acceptedBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    public boolean isOpen(LocalDateTime now) {
        return acceptedAt == null && cancelledAt == null && expiresAt.isAfter(now);
    }
}

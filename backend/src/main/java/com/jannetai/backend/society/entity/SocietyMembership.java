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

/**
 * One person's role in one society (platform database, V39). A person can
 * hold several memberships, e.g. Society Admin and Owner of a flat.
 * unitPublicId points at units.public_id in the society's own database.
 */
@Entity
@Table(name = "society_memberships")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SocietyMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "membership_id")
    private Long membershipId;

    @Column(name = "public_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "society_id", nullable = false)
    private Society society;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private SocietyRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MembershipStatus status;

    @Column(name = "unit_public_id", length = 36, columnDefinition = "CHAR(36)")
    private String unitPublicId;

    @Column(name = "unit_label", length = 40)
    private String unitLabel;

    /** FAMILY: whose family. Null counts as the owners' family. */
    @Enumerated(EnumType.STRING)
    @Column(name = "family_of", length = 10)
    private HouseSide familyOf;

    /** OWNER, CO_OWNER: false = the flat is rented out (used only while it has a tenant). */
    @Builder.Default
    @Column(name = "lives_here", nullable = false)
    private boolean livesHere = true;

    /** Visitors of the flat before this moment are not shown to this person; null = no limit. */
    @Column(name = "home_since")
    private LocalDateTime homeSince;

    /** TENANT: last day of the rent agreement. */
    @Column(name = "stay_until")
    private LocalDate stayUntil;

    @Builder.Default
    @Column(name = "may_admit", nullable = false)
    private boolean mayAdmit = true;

    @Builder.Default
    @Column(name = "may_make_codes", nullable = false)
    private boolean mayMakeCodes = true;

    @Builder.Default
    @Column(name = "may_manage_help", nullable = false)
    private boolean mayManageHelp = true;

    @Builder.Default
    @Column(name = "may_pay", nullable = false)
    private boolean mayPay = true;

    /** Kind of proof added to the request; stays after the file is deleted (V42). */
    @Enumerated(EnumType.STRING)
    @Column(name = "proof_type", length = 20)
    private ProofType proofType;

    /** Storage key of the proof photo, only while the request is PENDING. */
    @Column(name = "proof_key")
    private String proofKey;

    @Column(name = "proof_added_at")
    private LocalDateTime proofAddedAt;

    /** When the Society Admin last asked for a proof. */
    @Column(name = "proof_requested_at")
    private LocalDateTime proofRequestedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    /** The household this resident belongs to. */
    public HouseSide side() {
        return role == SocietyRole.TENANT || role == SocietyRole.FAMILY && familyOf == HouseSide.TENANT
                ? HouseSide.TENANT : HouseSide.OWNER;
    }

    public boolean may(HomeRight right) {
        return role.isOwnerLike() || switch (right) {
            case ADMIT -> mayAdmit;
            case MAKE_CODES -> mayMakeCodes;
            case MANAGE_HELP -> mayManageHelp;
            case PAY -> mayPay;
        };
    }
}

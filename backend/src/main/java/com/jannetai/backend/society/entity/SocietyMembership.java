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
}

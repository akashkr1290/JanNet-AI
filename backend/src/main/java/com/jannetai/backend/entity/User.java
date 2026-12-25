package com.jannetai.backend.entity;

import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.entity.enums.UserStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Platform user accounts across all roles.
 * Maps onto database/migrations/V3__create_users.sql.
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "mobile_number", nullable = false, length = 15)
    private String mobileNumber;

    @Column(name = "email", length = 150)
    private String email;

    /** Never expose this field outside the auth module (Phase 4). */
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ward_id")
    private Ward ward;

    /**
     * V34 staff jurisdiction, chosen by Admin with the location picker
     * (AdminUserService): the district and the Gram Panchayat / urban body
     * an officer or department head works for; {@link #ward} is their ward.
     * For a citizen it is the home area chosen at registration (from the
     * phone's location or a PIN code). NULL for Admins and older accounts.
     */
    @Column(name = "district_code", columnDefinition = "INT UNSIGNED")
    private Integer districtCode;

    @Column(name = "local_body_code", columnDefinition = "INT UNSIGNED")
    private Integer localBodyCode;

    /** Read-only, for the body / district names in UserProfileResponse#withNames. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "local_body_code", insertable = false, updatable = false)
    private LocalBody localBody;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "district_code", insertable = false, updatable = false)
    private GeoDistrict district;

    @Column(name = "reputation_score", nullable = false)
    private Integer reputationScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "mobile_verified_at")
    private LocalDateTime mobileVerifiedAt;

    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    @Column(name = "failed_login_count", nullable = false)
    private Integer failedLoginCount;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /**
     * V41: the one device signed in now (refresh_tokens.family_id), or null.
     * Written only by {@code UserRepository#setActiveSession}: a full-row save
     * of a User loaded a moment earlier must never bring back an old session.
     */
    @Column(name = "active_session_id", length = 36, columnDefinition = "CHAR(36)", insertable = false, updatable = false)
    private String activeSessionId;

    /** Audit GAP-041 (V30): set when the account's personal data was erased; such an account stays suspended. */
    @Column(name = "erased_at")
    private LocalDateTime erasedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}

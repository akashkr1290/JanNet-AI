package com.jannetai.backend.society.entity;

/** Matches society_memberships.status CHECK constraint in V39. */
public enum MembershipStatus {
    PENDING,
    APPROVED,
    REJECTED,
    REMOVED
}

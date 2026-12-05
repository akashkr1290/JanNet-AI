package com.jannetai.backend.society.entity;

/** Matches societies.status CHECK constraint in V39. */
public enum SocietyStatus {
    /** Row created; database not yet (fully) created and migrated. */
    PROVISIONING,
    /** Database ready; members can enter. */
    ACTIVE,
    /** Temporarily closed; nobody can enter. */
    SUSPENDED
}

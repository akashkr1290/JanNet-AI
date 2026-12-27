package com.jannetai.backend.society.entity;

import java.util.Set;

/** Matches the society_memberships.role CHECK constraint (V44). */
public enum SocietyRole {
    SOCIETY_ADMIN,
    MAINTENANCE,
    WORKER,
    GUARD,
    OWNER,
    CO_OWNER,
    TENANT,
    FAMILY;

    private static final Set<SocietyRole> RESIDENTS = Set.of(OWNER, CO_OWNER, TENANT, FAMILY);

    /** The owner or a co-owner: the same rights in the flat. */
    public boolean isOwnerLike() {
        return this == OWNER || this == CO_OWNER;
    }

    /** Residents belong to a unit; staff roles never do (chk_society_memberships_unit). */
    public boolean isResident() {
        return RESIDENTS.contains(this);
    }
}

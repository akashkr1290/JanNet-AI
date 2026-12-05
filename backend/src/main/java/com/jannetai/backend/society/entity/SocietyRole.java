package com.jannetai.backend.society.entity;

import java.util.Set;

/** Matches society_memberships.role CHECK constraint in V39. */
public enum SocietyRole {
    SOCIETY_ADMIN,
    MAINTENANCE,
    WORKER,
    GUARD,
    OWNER,
    TENANT,
    FAMILY;

    private static final Set<SocietyRole> RESIDENTS = Set.of(OWNER, TENANT, FAMILY);

    /** Residents belong to a unit; staff roles never do (V39 chk_society_memberships_unit). */
    public boolean isResident() {
        return RESIDENTS.contains(this);
    }
}

package com.jannetai.backend.society.entity;

import java.util.Set;

/** Matches the society_memberships.role CHECK constraint (V46). */
public enum SocietyRole {
    SOCIETY_ADMIN,
    /** Bills, payments, expenses, budget and booking money. */
    TREASURER,
    /** Reads the money and the papers of the society and may say yes to a big expense; changes nothing. */
    COMMITTEE,
    MAINTENANCE,
    WORKER,
    GUARD,
    OWNER,
    CO_OWNER,
    TENANT,
    FAMILY;

    /** Who leads the society. */
    public static final Set<SocietyRole> TEAM = Set.of(SOCIETY_ADMIN, TREASURER, COMMITTEE);
    /** Who works with its money. */
    public static final Set<SocietyRole> MONEY = Set.of(SOCIETY_ADMIN, TREASURER);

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

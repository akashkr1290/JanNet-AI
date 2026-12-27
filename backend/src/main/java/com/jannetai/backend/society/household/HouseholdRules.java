package com.jannetai.backend.society.household;

import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Who decides about whom in one flat.
 *
 * <pre>
 *                         owner      co-owner   tenant
 * invite a co-owner       yes        no         no       (the Society Admin confirms)
 * invite, approve, remove
 *   a tenant              yes        yes        no
 *   the owners' family    yes        yes        no
 *   the tenant's family   no         no         yes
 * </pre>
 * Removing a tenant also removes the tenant's family. Only the Society Admin
 * removes an owner or a co-owner.
 */
public final class HouseholdRules {

    private HouseholdRules() {
    }

    /** May someone with this role in the flat decide about (approve, remove, set rights of) this resident? */
    public static boolean manages(SocietyRole mine, SocietyRole theirs, HouseSide theirFamilyOf) {
        return switch (theirs) {
            case TENANT -> mine.isOwnerLike();
            case FAMILY -> theirFamilyOf == HouseSide.TENANT ? mine == SocietyRole.TENANT : mine.isOwnerLike();
            default -> false;
        };
    }

    public static boolean manages(Collection<SocietyMembership> mine, SocietyMembership other) {
        return other.getUnitPublicId() != null && mine.stream().anyMatch(m ->
                Objects.equals(m.getUnitPublicId(), other.getUnitPublicId())
                        && manages(m.getRole(), other.getRole(), other.getFamilyOf()));
    }

    /** Roles a person with this role may invite to the flat. */
    public static List<SocietyRole> mayInvite(SocietyRole mine) {
        return switch (mine) {
            case OWNER -> List.of(SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY);
            case CO_OWNER -> List.of(SocietyRole.TENANT, SocietyRole.FAMILY);
            case TENANT -> List.of(SocietyRole.FAMILY);
            default -> List.of();
        };
    }

    /** The owners' household sees everyone in the flat; the tenant's sees its own people and the owners. */
    public static boolean maySee(SocietyMembership me, SocietyMembership other) {
        return me.side() == HouseSide.OWNER || other.side() == HouseSide.TENANT || other.getRole().isOwnerLike();
    }
}

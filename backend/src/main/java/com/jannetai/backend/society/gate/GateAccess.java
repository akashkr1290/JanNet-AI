package com.jannetai.backend.society.gate;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.household.HouseholdRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who may do what for a flat, inside the current society.
 *
 * <p>A flat can have two households: the owners and the tenant, each with
 * their family. While the flat is rented out, only the tenant's household is
 * "at home": the gate asks them and they run everything. The owners can only
 * look at the activity (HouseholdActivityService).
 */
@Component
public class GateAccess {

    private final SocietyMembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public GateAccess(SocietyMembershipRepository membershipRepository, UserRepository userRepository) {
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
    }

    /** Guard or Society Admin; HTTP 403 otherwise. */
    public CurrentSociety requireDesk() {
        CurrentSociety society = SocietyContext.require();
        if (!GateRules.isDesk(society.roles())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only guards or the Society Admin can do this");
        }
        return society;
    }

    /** Society Admin; HTTP 403 otherwise. */
    public CurrentSociety requireAdmin() {
        CurrentSociety society = SocietyContext.require();
        if (!society.hasRole(SocietyRole.SOCIETY_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin can do this");
        }
        return society;
    }

    /** My approved resident memberships (owner, co-owner, tenant, family) in this society. */
    public List<SocietyMembership> myFlats(CurrentSociety society) {
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(), MembershipStatus.APPROVED)
                .stream()
                .filter(m -> m.getRole().isResident() && m.getUnitPublicId() != null)
                .toList();
    }

    public Set<String> myUnitIds(CurrentSociety society) {
        Set<String> units = new LinkedHashSet<>();
        myFlats(society).forEach(m -> units.add(m.getUnitPublicId()));
        return units;
    }

    /** Units where I hold this right. */
    public Set<String> myUnitIds(CurrentSociety society, HomeRight right) {
        Set<String> units = new LinkedHashSet<>();
        myFlats(society).stream().filter(m -> m.may(right)).forEach(m -> units.add(m.getUnitPublicId()));
        return units;
    }

    /** Units where I am at home, and from when I may see their visitors. */
    public Map<String, LocalDateTime> myHomes(CurrentSociety society) {
        Map<String, LocalDateTime> homes = new HashMap<>();
        for (SocietyMembership m : myFlats(society)) {
            if (atHome(society, m)) {
                LocalDateTime since = m.getHomeSince() == null ? LocalDateTime.MIN : m.getHomeSince();
                homes.merge(m.getUnitPublicId(), since, (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        return homes;
    }

    /** Does my household run the flat? See {@link HouseholdRules#managing}. */
    public boolean atHome(CurrentSociety society, SocietyMembership m) {
        List<SocietyMembership> all = new ArrayList<>(allResidentsOf(society, m.getUnitPublicId()));
        all.add(m);
        return HouseholdRules.managing(all) == m.side();
    }

    /** My flat, only when I hold this right there; HTTP 403 otherwise. */
    public SocietyMembership requireMyFlat(CurrentSociety society, String unitPublicId, HomeRight right) {
        SocietyMembership any = requireMyFlat(society, unitPublicId);
        return any.may(right) ? any : myFlats(society).stream()
                .filter(m -> unitPublicId.equals(m.getUnitPublicId()) && m.may(right)).findFirst()
                .orElseThrow(GateAccess::notAllowed);
    }

    /** Same, and my household must run the flat. */
    public SocietyMembership requireMyHome(CurrentSociety society, String unitPublicId, HomeRight right) {
        SocietyMembership flat = requireMyFlat(society, unitPublicId, right);
        if (!myHomes(society).containsKey(unitPublicId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, flat.side() == HouseSide.OWNER
                    ? "The flat is rented out. The tenant decides this" : "The owner lives here and decides this");
        }
        return flat;
    }

    /** Units my household runs and where I hold this right. */
    public Set<String> myHomeIds(CurrentSociety society, HomeRight right) {
        Set<String> units = new LinkedHashSet<>(myUnitIds(society, right));
        units.retainAll(myHomes(society).keySet());
        return units;
    }

    static ResponseStatusException notAllowed() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN,
                "You are not allowed to do this for the flat. Ask the owner or the tenant to allow it.");
    }

    /** My approved membership for this flat; HTTP 403 when it is not my flat. */
    public SocietyMembership requireMyFlat(CurrentSociety society, String unitPublicId) {
        if (unitPublicId == null || unitPublicId.isBlank()) {
            throw new IllegalArgumentException("Choose your flat");
        }
        return myFlats(society).stream()
                .filter(m -> unitPublicId.equals(m.getUnitPublicId()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not your approved flat"));
    }

    /** The people at home in one flat who may answer the guard. */
    public List<SocietyMembership> askedAtGate(CurrentSociety society, String unitPublicId) {
        return residentsOf(society, unitPublicId).stream().filter(m -> m.may(HomeRight.ADMIT)).toList();
    }

    /** The household that runs one flat. */
    public List<SocietyMembership> residentsOf(CurrentSociety society, String unitPublicId) {
        List<SocietyMembership> all = allResidentsOf(society, unitPublicId);
        HouseSide managing = HouseholdRules.managing(all);
        return all.stream().filter(m -> m.side() == managing).toList();
    }

    /** Every approved resident of one flat, both households. */
    public List<SocietyMembership> allResidentsOf(CurrentSociety society, String unitPublicId) {
        if (unitPublicId == null) {
            return List.of();
        }
        return membershipRepository.findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED,
                        Set.of(unitPublicId))
                .stream()
                .filter(m -> m.getRole().isResident())
                .toList();
    }

    /** Mobile number of a person, or null. Only for the guard desk in an emergency. */
    public String personPhone(Long userId) {
        return userRepository.findById(userId).map(User::getMobileNumber).filter(n -> !n.isBlank()).orElse(null);
    }

    public String personName(Long userId) {
        return userRepository.findById(userId).map(User::getFullName)
                .filter(n -> n != null && !n.isBlank())
                .map(n -> GateRules.truncate(n, 120)).orElse("Member");
    }
}

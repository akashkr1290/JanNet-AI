package com.jannetai.backend.society.gate;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Who may do what at the gate, inside the current society. */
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

    /** My approved resident memberships (owner, tenant, family) in this society. */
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

    /** Approved residents (owner, tenant, family) of one flat. */
    public List<SocietyMembership> residentsOf(CurrentSociety society, String unitPublicId) {
        if (unitPublicId == null) {
            return List.of();
        }
        return membershipRepository.findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED,
                        Set.of(unitPublicId))
                .stream()
                .filter(m -> m.getRole().isResident())
                .toList();
    }

    public String personName(Long userId) {
        return userRepository.findById(userId).map(User::getFullName)
                .filter(n -> n != null && !n.isBlank())
                .map(n -> GateRules.truncate(n, 120)).orElse("Member");
    }
}

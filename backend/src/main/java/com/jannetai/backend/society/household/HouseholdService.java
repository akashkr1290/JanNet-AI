package com.jannetai.backend.society.household;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.household.dto.HouseholdDtos.HomeInvitation;
import com.jannetai.backend.society.household.dto.HouseholdDtos.HomeResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.PersonResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.Rights;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * "My flat": who lives there, what each person may do, whether the flat is
 * rented out and until when a tenant stays. Who may change what is in
 * {@link HouseholdRules}.
 */
@Service
public class HouseholdService {

    private final SocietyMembershipRepository membershipRepository;
    private final SocietyInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final SocietyNotifier notifier;
    private final AuditService auditService;

    public HouseholdService(SocietyMembershipRepository membershipRepository,
                            SocietyInvitationRepository invitationRepository, UserRepository userRepository,
                            SocietyNotifier notifier, AuditService auditService) {
        this.membershipRepository = membershipRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.notifier = notifier;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<HomeResponse> mine() {
        CurrentSociety society = SocietyContext.require();
        List<HomeResponse> homes = new ArrayList<>();
        for (SocietyMembership me : myFlats(society)) {
            homes.add(home(society, me));
        }
        return homes;
    }

    /** An owner or co-owner says whether the gate asks them (they live there) or only the tenant. */
    @Transactional
    public List<HomeResponse> setRentedOut(String unitId, boolean rentedOut) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = myFlats(society).stream()
                .filter(m -> m.getUnitPublicId().equals(unitId) && m.getRole().isOwnerLike()).findFirst()
                .orElseThrow(HouseholdService::notYours);
        List<SocietyMembership> all = residents(society, unitId);
        if (rentedOut && all.stream().noneMatch(m -> m.getRole() == SocietyRole.TENANT)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invite the tenant first. Without a tenant nobody "
                    + "would answer the guard");
        }
        if (me.isLivesHere() == rentedOut) {
            membershipRepository.setOwnersHome(society.societyId(), unitId, !rentedOut, LocalDateTime.now());
            audit(society, me, rentedOut ? "SOCIETY_FLAT_RENTED_OUT" : "SOCIETY_FLAT_OWNER_LIVES_THERE");
            if (!rentedOut) {
                String message = society.name() + ": the owner of " + me.getUnitLabel()
                        + " lives there too. The gate asks both of you about visitors from now on.";
                all.stream().filter(m -> m.getRole() == SocietyRole.TENANT)
                        .forEach(m -> notifier.notifyUser(m.getUser().getUserId(), message));
            }
        }
        return mine();
    }

    /** What a tenant or a family member may do. For a tenant only paying bills can be switched. */
    @Transactional
    public List<HomeResponse> setRights(String membershipId, Rights rights) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership person = managed(society, membershipId);
        if (person.getRole() == SocietyRole.FAMILY) {
            person.setMayAdmit(rights.admit());
            person.setMayMakeCodes(rights.makeCodes());
            person.setMayManageHelp(rights.manageHelp());
        }
        person.setMayPay(rights.pay());
        membershipRepository.saveAndFlush(person);
        audit(society, person, "SOCIETY_HOME_RIGHTS_CHANGED");
        return mine();
    }

    /** Last day of the rent agreement; null = open end. */
    @Transactional
    public List<HomeResponse> setStay(String membershipId, LocalDate until) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership person = managed(society, membershipId);
        if (person.getRole() != SocietyRole.TENANT) {
            throw new IllegalArgumentException("Only a tenant has an end date");
        }
        person.setStayUntil(checkedStay(until));
        membershipRepository.saveAndFlush(person);
        audit(society, person, "SOCIETY_STAY_CHANGED");
        notifier.notifyUser(person.getUser().getUserId(), society.name() + ": your stay in " + person.getUnitLabel()
                + (until == null ? " has no end date now." : " is until " + until + "."));
        return mine();
    }

    /** Today or later (Indian date), at most 11 years ahead. */
    public static LocalDate checkedStay(LocalDate until) {
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        if (until != null && (until.isBefore(today) || until.isAfter(today.plusYears(11)))) {
            throw new IllegalArgumentException("The last day must be today or later");
        }
        return until;
    }

    private HomeResponse home(CurrentSociety society, SocietyMembership me) {
        List<SocietyMembership> all = residents(society, me.getUnitPublicId());
        boolean hasTenant = all.stream().anyMatch(m -> m.getRole() == SocietyRole.TENANT);
        List<SocietyMembership> owners = all.stream().filter(m -> m.getRole().isOwnerLike()).toList();
        boolean rentedOut = hasTenant && owners.stream().noneMatch(SocietyMembership::isLivesHere);
        List<SocietyRole> mayInvite = HouseholdRules.mayInvite(me.getRole());
        List<PersonResponse> people = all.stream()
                .filter(m -> HouseholdRules.maySee(me, m))
                .sorted(Comparator.comparing(SocietyMembership::side).thenComparing(SocietyMembership::getRole)
                        .thenComparing(m -> m.getUser().getFullName()))
                .map(m -> person(society, me, m)).toList();
        List<HomeInvitation> invitations = mayInvite.isEmpty() ? List.of()
                : invitationRepository.findOpenForUnits(society.societyId(), Set.of(me.getUnitPublicId()),
                        LocalDateTime.now()).stream().filter(i -> mayCancel(me, i))
                .map(i -> new HomeInvitation(i.getPublicId(), i.getRole(), last4(i.getMobileNumber()), i.getExpiresAt()))
                .toList();
        boolean asked = (!hasTenant || me.isLivesHere() || me.side() == HouseSide.TENANT)
                && me.may(HomeRight.ADMIT);
        return new HomeResponse(me.getUnitPublicId(), me.getUnitLabel(), me.getRole(), me.getFamilyOf(), hasTenant,
                rentedOut, asked, rights(me), me.getStayUntil(), me.getRole().isOwnerLike() && hasTenant, mayInvite,
                people, invitations);
    }

    private static PersonResponse person(CurrentSociety society, SocietyMembership me, SocietyMembership m) {
        boolean isMe = m.getUser().getUserId().equals(society.userId());
        boolean mayChange = !isMe && HouseholdRules.manages(List.of(me), m);
        return new PersonResponse(m.getPublicId(), m.getUser().getFullName(), last4(m.getUser().getMobileNumber()),
                m.getRole(), m.getFamilyOf(), isMe, mayChange || isMe ? m.getStayUntil() : null,
                mayChange || isMe ? rights(m) : null, mayChange);
    }

    private static Rights rights(SocietyMembership m) {
        return new Rights(m.may(HomeRight.ADMIT), m.may(HomeRight.MAKE_CODES), m.may(HomeRight.MANAGE_HELP),
                m.may(HomeRight.PAY));
    }

    /** The person who may invite this role, of the same household. */
    public static boolean mayCancel(SocietyMembership me, SocietyInvitation invitation) {
        if (!me.getUnitPublicId().equals(invitation.getUnitPublicId())) {
            return false;
        }
        return invitation.getRole() == SocietyRole.CO_OWNER ? me.getRole() == SocietyRole.OWNER
                : HouseholdRules.manages(me.getRole(), invitation.getRole(), invitation.getFamilyOf());
    }

    private SocietyMembership managed(CurrentSociety society, String membershipId) {
        SocietyMembership person = membershipRepository.findByPublicIdWithSocietyAndUser(membershipId)
                .filter(m -> m.getSociety().getSocietyId().equals(society.societyId())
                        && m.getStatus() == MembershipStatus.APPROVED)
                .orElseThrow(HouseholdService::notYours);
        if (person.getUser().getUserId().equals(society.userId())
                || !HouseholdRules.manages(myFlats(society), person)) {
            throw notYours();
        }
        return person;
    }

    private List<SocietyMembership> myFlats(CurrentSociety society) {
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(), MembershipStatus.APPROVED)
                .stream().filter(m -> m.getRole().isResident()).toList();
    }

    private List<SocietyMembership> residents(CurrentSociety society, String unitId) {
        return membershipRepository.findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED, Set.of(unitId))
                .stream().filter(m -> m.getRole().isResident()).toList();
    }

    private static String last4(String mobile) {
        return mobile == null || mobile.length() < 4 ? null : mobile.substring(mobile.length() - 4);
    }

    private static ResponseStatusException notYours() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot change this for the flat");
    }

    private void audit(CurrentSociety society, SocietyMembership m, String action) {
        User actor = userRepository.findById(society.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
        auditService.record(actor, action, "SOCIETY", society.societyId(), AuditJson.of("society_id", society.publicId(),
                "membership_id", m.getPublicId(), "role", m.getRole().name()));
    }
}

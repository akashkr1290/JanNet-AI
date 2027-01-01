package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.dto.AddStaffRequest;
import com.jannetai.backend.society.dto.MemberResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.household.HouseholdMoves;
import com.jannetai.backend.society.household.HouseholdRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Join requests and members of the current society.
 *
 * <p>The Society Admin sees and decides every request and may remove members.
 * The people of a flat decide and remove as {@link HouseholdRules} says; owner
 * and co-owner requests always need the Society Admin.
 *
 * <p>The Society Admin approves an owner or a tenant only with a proof
 * ({@link SocietyProofService}). A flat's owner vouches for the tenant and
 * needs none; family members need none.
 */
@Service
public class SocietyMemberService {

    private final SocietyMembershipRepository membershipRepository;
    private final SocietyRepository societyRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final SocietyProofService proofService;
    private final HouseholdMoves moves;
    private final SocietyAlerts alerts;
    private final SocietyAudit societyAudit;
    private final AdminRemovals removals;

    public SocietyMemberService(SocietyMembershipRepository membershipRepository,
                                SocietyRepository societyRepository,
                                UserRepository userRepository,
                                AuditService auditService,
                                SocietyProofService proofService,
                                HouseholdMoves moves,
                                SocietyAlerts alerts,
                                SocietyAudit societyAudit, AdminRemovals removals) {
        this.membershipRepository = membershipRepository;
        this.societyRepository = societyRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.proofService = proofService;
        this.moves = moves;
        this.alerts = alerts;
        this.societyAudit = societyAudit;
        this.removals = removals;
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(MembershipStatus status) {
        CurrentSociety society = SocietyContext.require();
        MembershipStatus wanted = status == null ? MembershipStatus.PENDING : status;
        if (society.hasRole(SocietyRole.SOCIETY_ADMIN)) {
            List<SocietyMembership> found = membershipRepository.findInSociety(society.societyId(), wanted);
            if (wanted == MembershipStatus.APPROVED) {
                Map<String, AdminRemovals.Asked> asked = removals.open();
                return found.stream().map(m -> asked.containsKey(m.getPublicId())
                        ? MemberResponse.of(m).askedToRemoveBy(asked.get(m.getPublicId()).byName())
                        : MemberResponse.of(m)).toList();
            }
            if (wanted != MembershipStatus.PENDING || found.isEmpty()) {
                return found.stream().map(MemberResponse::of).toList();
            }
            Map<String, String> owners = flatOwners(society);
            return found.stream().map(m -> MemberResponse.of(m, checks(m, owners))).toList();
        }
        if (society.hasAnyRole(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT)) {
            List<SocietyMembership> mine = myFlats(society);
            if (mine.isEmpty()) {
                return List.of();
            }
            return membershipRepository.findInSocietyForUnits(society.societyId(), wanted,
                            mine.stream().map(SocietyMembership::getUnitPublicId).distinct().toList()).stream()
                    .filter(m -> HouseholdRules.manages(mine, m))
                    .map(MemberResponse::of).toList();
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin or the owner and tenant of a flat can see requests");
    }

    @Transactional
    public MemberResponse approve(String membershipPublicId) {
        return decide(membershipPublicId, MembershipStatus.APPROVED, "SOCIETY_MEMBER_APPROVED");
    }

    @Transactional
    public MemberResponse reject(String membershipPublicId) {
        return decide(membershipPublicId, MembershipStatus.REJECTED, "SOCIETY_MEMBER_REJECTED");
    }

    /**
     * The Society Admin removes a member or a request; an owner or a tenant
     * removes the people they manage. Nobody removes their own admin role, and
     * another Society Admin only goes when a second admin says yes too.
     */
    @Transactional
    public MemberResponse remove(String membershipPublicId) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership membership = inThisSociety(society, membershipPublicId);
        if (!mayDecide(society, membership)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot remove this person");
        }
        if (membership.getRole() == SocietyRole.SOCIETY_ADMIN
                && membership.getUser().getUserId().equals(society.userId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot remove your own admin role");
        }
        if (membership.getStatus() == MembershipStatus.REMOVED) {
            return MemberResponse.of(membership);
        }
        if (membership.getRole() == SocietyRole.SOCIETY_ADMIN && !secondYes(society, membership)) {
            return MemberResponse.of(membership).askedToRemoveBy(actor(society).getFullName());
        }
        proofService.discard(membership);
        audit(society, membership, "SOCIETY_MEMBER_REMOVED");
        boolean wasIn = membership.getStatus() == MembershipStatus.APPROVED;
        List<SocietyMembership> gone = moves.moveOut(membership, actor(society));
        if (wasIn) {
            tell(gone, society.userId(), society.name() + ": access ended", "Your access as ");
        }
        return MemberResponse.of(membership);
    }

    /** True when another admin asked before; else this is the question and every admin is told. */
    private boolean secondYes(CurrentSociety society, SocietyMembership admin) {
        Long target = admin.getUser().getUserId();
        List<Long> others = membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> m.getRole() == SocietyRole.SOCIETY_ADMIN).map(m -> m.getUser().getUserId())
                .filter(id -> !id.equals(target) && !id.equals(society.userId())).distinct().toList();
        AdminRemovals.Asked asked = removals.open().get(admin.getPublicId());
        if (asked != null && asked.byUserId() != society.userId()) {
            removals.forget(admin.getPublicId());
            return true;
        }
        if (others.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A second Society Admin has to agree, and there is none. Ask the MyNivjan team");
        }
        if (asked == null) {
            String me = actor(society).getFullName();
            removals.ask(admin.getPublicId(), society.userId(), me);
            societyAudit.record("ADMIN_REMOVAL_ASKED", "MEMBER", admin.getPublicId(), admin.getUser().getFullName());
            alerts.alertUsers(others, society.name() + ": remove a Society Admin?", me + " wants to remove "
                    + admin.getUser().getFullName() + " as Society Admin. It needs your yes: People, Members.");
            alerts.alertUser(target, society.name() + ": your admin role",
                    me + " asked to end your role as Society Admin. A second admin has to agree.");
        }
        return false;
    }

    /** The Society Admin stays: said by any admin but the person. */
    @Transactional
    public MemberResponse keepAdmin(String membershipPublicId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        SocietyMembership admin = inThisSociety(society, membershipPublicId);
        if (admin.getUser().getUserId().equals(society.userId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Another Society Admin has to decide this");
        }
        removals.forget(membershipPublicId);
        societyAudit.record("ADMIN_REMOVAL_REFUSED", "MEMBER", membershipPublicId, admin.getUser().getFullName());
        return MemberResponse.of(admin);
    }

    /**
     * A co-owner, tenant or family member leaves the flat. With the last tenant
     * their family leaves too. An owner asks the Society Admin.
     */
    @Transactional
    public void leave(String membershipPublicId) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = inThisSociety(society, membershipPublicId);
        if (!me.getUser().getUserId().equals(society.userId()) || me.getStatus() != MembershipStatus.APPROVED
                || !me.getRole().isResident()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
        }
        if (me.getRole() == SocietyRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ask the Society Admin to remove an owner");
        }
        audit(society, me, "SOCIETY_MEMBER_LEFT");
        List<SocietyMembership> gone = moves.moveOut(me, actor(society));
        tell(gone, society.userId(), society.name() + ": access ended", "Your access as ");
        List<Long> managers = membershipRepository.findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED,
                        List.of(me.getUnitPublicId())).stream()
                .filter(m -> me.getRole() == SocietyRole.CO_OWNER ? m.getRole() == SocietyRole.OWNER
                        : HouseholdRules.manages(List.of(m), me))
                .map(m -> m.getUser().getUserId()).filter(id -> !id.equals(society.userId())).distinct().toList();
        alerts.alertUsers(managers, society.name() + ": " + me.getUnitLabel(),
                me.getUser().getFullName() + " (" + label(me.getRole()) + ") left " + me.getUnitLabel() + ".");
    }

    /** "Your access as tenant of A-101 has ended." to everyone except the one who did it. */
    private void tell(List<SocietyMembership> people, Long except, String title, String start) {
        for (SocietyMembership m : people) {
            if (!m.getUser().getUserId().equals(except)) {
                alerts.alertUser(m.getUser().getUserId(), title, start + label(m.getRole())
                        + (m.getUnitLabel() == null ? "" : " of " + m.getUnitLabel()) + " has ended.");
            }
        }
    }

    /** "co-owner", "family member". */
    static String label(SocietyRole role) {
        return switch (role) {
            case SOCIETY_ADMIN -> "Society Admin";
            case COMMITTEE -> "committee member";
            case MAINTENANCE -> "maintenance team";
            case CO_OWNER -> "co-owner";
            case FAMILY -> "family member";
            default -> role.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    /**
     * Society Admin gives an existing account a staff role (approved at once).
     * Adding the same role again returns the existing membership.
     */
    @Transactional
    public MemberResponse addStaff(AddStaffRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (request.role() == null || request.role().isResident()) {
            throw new IllegalArgumentException("Choose Society Admin, Treasurer, Committee, Maintenance, Worker or Guard");
        }
        User person = userRepository.findByMobileNumber(request.mobileNumber())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No MyNivjan account uses this mobile number. Ask the person to register in the app first."));
        List<SocietyMembership> existing = membershipRepository.findForUserInSociety(person.getUserId(),
                society.societyId(), MembershipStatus.APPROVED);
        for (SocietyMembership m : existing) {
            if (m.getRole() == request.role()) {
                return MemberResponse.of(m);
            }
        }
        SocietyMembership any = existing.isEmpty() ? null : existing.get(0);
        SocietyMembership membership = SocietyMembership.builder()
                .publicId(UUID.randomUUID().toString())
                .society(any != null ? any.getSociety() : societyReference(society))
                .user(person)
                .role(request.role())
                .status(MembershipStatus.APPROVED)
                .decidedBy(actor(society))
                .decidedAt(LocalDateTime.now())
                .build();
        membership = membershipRepository.save(membership);
        audit(society, membership, "SOCIETY_STAFF_ADDED");
        if (request.role() == SocietyRole.SOCIETY_ADMIN) {
            alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                    society.name() + ": new Society Admin",
                    actor(society).getFullName() + " made " + person.getFullName() + " a Society Admin.");
        } else if (SocietyRole.TEAM.contains(request.role())) {
            alerts.alertUser(person.getUserId(), society.name() + ": new role", actor(society).getFullName()
                    + " made you " + label(request.role()) + ". Open the society again to see your tools.");
        }
        return MemberResponse.of(membership);
    }

    private com.jannetai.backend.society.entity.Society societyReference(CurrentSociety society) {
        return societyRepository.getReferenceById(society.societyId());
    }

    private MemberResponse decide(String membershipPublicId, MembershipStatus decision, String auditAction) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership membership = inThisSociety(society, membershipPublicId);
        if (!mayDecide(society, membership)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot decide this request");
        }
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is already decided");
        }
        if (decision == MembershipStatus.APPROVED && proofNeeded(membership) && membership.getProofKey() == null
                && !decidesForFlat(society, membership)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No proof added yet. Ask for a proof first");
        }
        membership.setStatus(decision);
        proofService.discard(membership);
        membership.setDecidedBy(actor(society));
        membership.setDecidedAt(LocalDateTime.now());
        audit(society, membership, auditAction);
        boolean approved = decision == MembershipStatus.APPROVED;
        SocietyMembership saved = approved ? moves.moveIn(membership) : membershipRepository.save(membership);
        String who = label(membership.getRole()) + (membership.getUnitLabel() == null ? "" : " of " + membership.getUnitLabel());
        alerts.alertUser(membership.getUser().getUserId(), society.name() + (approved ? ": you are in" : ": request not approved"),
                approved ? "You were approved as " + who + " in " + society.name() + ". Open MyNivjan to start."
                        : "Your request to join " + society.name() + " as " + who + " was not approved.");
        return MemberResponse.of(saved);
    }

    private boolean mayDecide(CurrentSociety society, SocietyMembership membership) {
        if (society.hasRole(SocietyRole.SOCIETY_ADMIN)) {
            return true;
        }
        return decidesForFlat(society, membership);
    }

    private static boolean proofNeeded(SocietyMembership membership) {
        return membership.getRole() == SocietyRole.OWNER || membership.getRole() == SocietyRole.TENANT;
    }

    private static MemberResponse.Checks checks(SocietyMembership m, Map<String, String> owners) {
        User person = m.getUser();
        return new MemberResponse.Checks(person.getMobileVerifiedAt() != null || person.getEmailVerifiedAt() != null,
                owners.get(m.getUnitPublicId()), proofNeeded(m), m.getProofType(), m.getProofKey() != null,
                m.getProofRequestedAt() != null);
    }

    /** Flat id to the name of an approved owner. */
    private Map<String, String> flatOwners(CurrentSociety society) {
        Map<String, String> owners = new HashMap<>();
        for (SocietyMembership m : membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED)) {
            if (m.getRole().isOwnerLike()) {
                owners.put(m.getUnitPublicId(), m.getUser().getFullName());
            }
        }
        return owners;
    }

    private boolean decidesForFlat(CurrentSociety society, SocietyMembership membership) {
        return HouseholdRules.manages(myFlats(society), membership);
    }

    private List<SocietyMembership> myFlats(CurrentSociety society) {
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(),
                        MembershipStatus.APPROVED).stream()
                .filter(m -> m.getUnitPublicId() != null)
                .toList();
    }

    /** The membership, only if it belongs to the current society (404 otherwise, never another society's). */
    private SocietyMembership inThisSociety(CurrentSociety society, String membershipPublicId) {
        return membershipRepository.findByPublicIdWithSocietyAndUser(membershipPublicId)
                .filter(m -> m.getSociety().getSocietyId().equals(society.societyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
    }

    private User actor(CurrentSociety society) {
        return userRepository.findById(society.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
    }

    private void audit(CurrentSociety society, SocietyMembership membership, String action) {
        auditService.record(actor(society), action, "SOCIETY", society.societyId(),
                AuditJson.of("society_id", society.publicId(), "membership_id", membership.getPublicId(),
                        "role", membership.getRole().name()));
        // The same in the society's own list of changes: MEMBER_APPROVED, MEMBER_REMOVED, STAFF_ADDED...
        societyAudit.record(action.substring("SOCIETY_".length()), "MEMBER", membership.getPublicId(),
                membership.getUser().getFullName() + ", " + label(membership.getRole())
                        + (membership.getUnitLabel() == null ? "" : " of " + membership.getUnitLabel()));
    }
}

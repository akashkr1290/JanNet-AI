package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.dto.InvitationInfo;
import com.jannetai.backend.society.dto.InvitationResponse;
import com.jannetai.backend.society.dto.InviteStaffRequest;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.household.HouseholdMoves;
import com.jannetai.backend.society.household.HouseholdRules;
import com.jannetai.backend.society.household.HouseholdService;
import com.jannetai.backend.society.household.dto.HouseholdDtos.InviteHomeRequest;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Invitations. The Society Admin gets a link for a guard, worker or
 * maintenance person; the people of a flat get one for a co-owner, a tenant or
 * a family member ({@link HouseholdRules}). The person may not have an account yet.
 *
 * <p>A link works once, for 48 hours, and only for an account with the invited
 * mobile number. The person signs in (or registers) and accepts. A co-owner
 * then waits for the Society Admin; everyone else is in at once.
 */
@Service
public class SocietyInvitationService {

    static final int VALID_HOURS = 48;
    private static final Set<SocietyRole> ROLES = Set.of(SocietyRole.GUARD, SocietyRole.WORKER, SocietyRole.MAINTENANCE);

    private final SocietyInvitationRepository invitationRepository;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyRepository societyRepository;
    private final UserRepository userRepository;
    private final SocietyNotifier notifier;
    private final SocietyRateLimiter rateLimiter;
    private final AuditService auditService;
    private final HouseholdMoves moves;
    private final String webBaseUrl;

    /** The web address in the links; without a setting, the first address allowed to call this API. */
    public SocietyInvitationService(SocietyInvitationRepository invitationRepository,
                                    SocietyMembershipRepository membershipRepository,
                                    SocietyRepository societyRepository,
                                    UserRepository userRepository,
                                    SocietyNotifier notifier,
                                    SocietyRateLimiter rateLimiter,
                                    AuditService auditService,
                                    HouseholdMoves moves,
                                    @Value("${app.society.web-base-url:}") String webBaseUrl,
                                    @Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins) {
        this.invitationRepository = invitationRepository;
        this.membershipRepository = membershipRepository;
        this.societyRepository = societyRepository;
        this.userRepository = userRepository;
        this.notifier = notifier;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
        this.moves = moves;
        String base = webBaseUrl == null || webBaseUrl.isBlank() ? allowedOrigins.split(",")[0] : webBaseUrl;
        this.webBaseUrl = base.strip().replaceAll("/+$", "");
    }

    @Transactional
    public InvitationResponse invite(InviteStaffRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (!ROLES.contains(request.role())) {
            throw new IllegalArgumentException("Invite a guard, a worker or a maintenance person");
        }
        boolean already = userRepository.findByMobileNumber(request.mobileNumber())
                .map(person -> membershipRepository.findForUserInSociety(person.getUserId(), society.societyId(),
                        MembershipStatus.APPROVED).stream().anyMatch(m -> m.getRole() == request.role()))
                .orElse(false);
        if (already) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This person already has this role in your society");
        }
        rateLimiter.check(SocietyRateLimiter.Action.STAFF_INVITE);
        LocalDateTime now = LocalDateTime.now();
        invitationRepository.cancelEarlier(society.societyId(), request.mobileNumber(), request.role(), "", now);
        String code = InvitationCode.random();
        User admin = actor(society);
        SocietyInvitation invitation = invitationRepository.save(SocietyInvitation.builder()
                .publicId(UUID.randomUUID().toString())
                .society(societyRepository.getReferenceById(society.societyId()))
                .role(request.role())
                .mobileNumber(request.mobileNumber())
                .codeHash(InvitationCode.hash(code))
                .invitedBy(admin)
                .expiresAt(now.plusHours(VALID_HOURS))
                .build());
        audit(admin, society.societyId(), society.publicId(), invitation, "SOCIETY_STAFF_INVITED");
        return created(invitation, code, society.name() + " invites you as " + roleName(request.role()));
    }

    /** An owner, co-owner or tenant invites someone to their own flat. */
    @Transactional
    public InvitationResponse inviteHome(InviteHomeRequest request) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = myFlats(society).stream()
                .filter(m -> m.getUnitPublicId().equals(request.unitId())
                        && HouseholdRules.mayInvite(m.getRole()).contains(request.role())).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "You cannot invite this role to the flat"));
        LocalDate stay = request.role() == SocietyRole.TENANT ? HouseholdService.checkedStay(request.stayUntil()) : null;
        boolean already = userRepository.findByMobileNumber(request.mobileNumber())
                .map(person -> membershipRepository.findForUserInSociety(person.getUserId(), society.societyId(),
                        MembershipStatus.APPROVED).stream().anyMatch(m -> request.unitId().equals(m.getUnitPublicId())))
                .orElse(false);
        if (already) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This person already belongs to " + me.getUnitLabel());
        }
        rateLimiter.check(SocietyRateLimiter.Action.HOME_INVITE);
        LocalDateTime now = LocalDateTime.now();
        invitationRepository.cancelEarlier(society.societyId(), request.mobileNumber(), request.role(),
                request.unitId(), now);
        String code = InvitationCode.random();
        User person = actor(society);
        SocietyInvitation invitation = invitationRepository.save(SocietyInvitation.builder()
                .publicId(UUID.randomUUID().toString())
                .society(societyRepository.getReferenceById(society.societyId()))
                .role(request.role())
                .unitPublicId(me.getUnitPublicId())
                .unitLabel(me.getUnitLabel())
                .familyOf(request.role() == SocietyRole.FAMILY ? me.side() : null)
                .stayUntil(stay)
                .mobileNumber(request.mobileNumber())
                .codeHash(InvitationCode.hash(code))
                .invitedBy(person)
                .expiresAt(now.plusHours(VALID_HOURS))
                .build());
        audit(person, society.societyId(), society.publicId(), invitation, "SOCIETY_HOME_INVITED");
        return created(invitation, code, person.getFullName() + " invites you to " + me.getUnitLabel() + ", "
                + society.name() + ", as " + roleName(request.role()));
    }

    @Transactional
    public void cancelHome(String invitationPublicId) {
        CurrentSociety society = SocietyContext.require();
        List<SocietyMembership> mine = myFlats(society);
        LocalDateTime now = LocalDateTime.now();
        SocietyInvitation invitation = mine.isEmpty() ? null : invitationRepository.findOpenForUnits(society.societyId(),
                        mine.stream().map(SocietyMembership::getUnitPublicId).distinct().toList(), now).stream()
                .filter(i -> i.getPublicId().equals(invitationPublicId)
                        && mine.stream().anyMatch(m -> HouseholdService.mayCancel(m, i)))
                .findFirst().orElse(null);
        if (invitation == null || invitationRepository.cancelById(invitation.getInvitationId(), now) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found");
        }
    }

    private List<SocietyMembership> myFlats(CurrentSociety society) {
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(),
                MembershipStatus.APPROVED).stream().filter(m -> m.getUnitPublicId() != null).toList();
    }

    private InvitationResponse created(SocietyInvitation invitation, String code, String sentence) {
        String link = webBaseUrl + "/#/join/" + code;
        String mobile = invitation.getMobileNumber();
        return InvitationResponse.created(invitation, code, link, sentence + " on NagrikConnect. Open " + link
                + " and use your mobile number ending " + mobile.substring(mobile.length() - 4)
                + ". The link works once, for " + VALID_HOURS + " hours.");
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> open() {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        return invitationRepository.findOpen(society.societyId(), LocalDateTime.now()).stream()
                .map(InvitationResponse::of).toList();
    }

    @Transactional
    public void cancel(String invitationPublicId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (invitationRepository.cancel(society.societyId(), invitationPublicId, LocalDateTime.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found");
        }
    }

    /** What the link is for; the same answer for a wrong, used, cancelled or expired code. */
    @Transactional(readOnly = true)
    public InvitationInfo info(String code) {
        return InvitationInfo.of(usable(code));
    }

    /** The signed-in person accepts and is in at once; a co-owner waits for the Society Admin (PENDING). */
    @Transactional
    public MembershipResponse accept(User user, String code) {
        SocietyInvitation invitation = usable(code);
        if (!invitation.getMobileNumber().equals(user.getMobileNumber())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This invitation is for another mobile number");
        }
        LocalDateTime now = LocalDateTime.now();
        if (invitationRepository.accept(invitation.getInvitationId(), user, now) == 0) {
            throw gone();
        }
        Society society = invitation.getSociety();
        if (invitation.getUnitPublicId() != null) {
            return acceptHome(user, invitation, now);
        }
        SocietyMembership membership = membershipRepository.findForUserInSociety(user.getUserId(),
                        society.getSocietyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> m.getRole() == invitation.getRole()).findFirst()
                .orElseGet(() -> membershipRepository.save(SocietyMembership.builder()
                        .publicId(UUID.randomUUID().toString())
                        .society(society)
                        .user(user)
                        .role(invitation.getRole())
                        .status(MembershipStatus.APPROVED)
                        .decidedBy(invitation.getInvitedBy())
                        .decidedAt(now)
                        .build()));
        audit(user, society.getSocietyId(), society.getPublicId(), invitation, "SOCIETY_INVITATION_ACCEPTED");
        notifier.notifyRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), user.getUserId(),
                society.getName() + ": " + user.getFullName() + " joined as " + roleName(invitation.getRole()) + ".");
        return MembershipResponse.of(membership, society);
    }

    private MembershipResponse acceptHome(User user, SocietyInvitation invitation, LocalDateTime now) {
        Society society = invitation.getSociety();
        String unit = invitation.getUnitPublicId();
        boolean coOwner = invitation.getRole() == SocietyRole.CO_OWNER;
        Optional<SocietyMembership> already = membershipRepository.findForUserInSociety(user.getUserId(),
                        society.getSocietyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> unit.equals(m.getUnitPublicId()) && m.getRole() == invitation.getRole()).findFirst();
        if (already.isPresent()) {
            return MembershipResponse.of(already.get(), society);
        }
        // A request the person sent for this flat and role is answered by the invitation.
        membershipRepository.findForUserInSociety(user.getUserId(), society.getSocietyId(), MembershipStatus.PENDING)
                .stream().filter(m -> unit.equals(m.getUnitPublicId()) && m.getRole() == invitation.getRole())
                .forEach(m -> {
                    m.setStatus(MembershipStatus.REMOVED);
                    membershipRepository.save(m);
                });
        SocietyMembership membership = SocietyMembership.builder()
                .publicId(UUID.randomUUID().toString())
                .society(society)
                .user(user)
                .role(invitation.getRole())
                .status(coOwner ? MembershipStatus.PENDING : MembershipStatus.APPROVED)
                .unitPublicId(unit)
                .unitLabel(invitation.getUnitLabel())
                .familyOf(invitation.getFamilyOf())
                .stayUntil(invitation.getStayUntil())
                .decidedBy(coOwner ? null : invitation.getInvitedBy())
                .decidedAt(coOwner ? null : now)
                .build();
        membership = coOwner ? membershipRepository.save(membership) : moves.moveIn(membership);
        audit(user, society.getSocietyId(), society.getPublicId(), invitation, "SOCIETY_INVITATION_ACCEPTED");
        String who = society.getName() + ": " + user.getFullName();
        if (coOwner) {
            notifier.notifyRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), user.getUserId(),
                    who + " waits to be confirmed as co-owner of " + invitation.getUnitLabel() + ".");
        } else {
            if (invitation.getRole() == SocietyRole.TENANT) {
                notifier.notifyRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), user.getUserId(),
                        who + " is the new tenant of " + invitation.getUnitLabel() + ", invited by the owner.");
            }
            if (invitation.getInvitedBy() != null) {
                notifier.notifyUser(invitation.getInvitedBy().getUserId(), who + " joined " + invitation.getUnitLabel()
                        + " as " + roleName(invitation.getRole()) + ".");
            }
        }
        return MembershipResponse.of(membership, society);
    }

    private SocietyInvitation usable(String code) {
        return invitationRepository.findByCodeHash(InvitationCode.hash(code))
                .filter(i -> i.isOpen(LocalDateTime.now()) && i.getSociety().getStatus() == SocietyStatus.ACTIVE)
                .orElseThrow(SocietyInvitationService::gone);
    }

    private static ResponseStatusException gone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,
                "This invitation does not work any more. Ask for a new link");
    }

    private static String roleName(SocietyRole role) {
        return switch (role) {
            case GUARD -> "guard";
            case WORKER -> "worker";
            case CO_OWNER -> "co-owner";
            case TENANT -> "tenant";
            case FAMILY -> "family member";
            default -> "maintenance staff";
        };
    }

    private User actor(CurrentSociety society) {
        return userRepository.findById(society.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
    }

    private void audit(User actor, Long societyId, String societyPublicId, SocietyInvitation invitation, String action) {
        auditService.record(actor, action, "SOCIETY", societyId, AuditJson.of("society_id", societyPublicId,
                "invitation_id", invitation.getPublicId(), "role", invitation.getRole().name()));
    }
}

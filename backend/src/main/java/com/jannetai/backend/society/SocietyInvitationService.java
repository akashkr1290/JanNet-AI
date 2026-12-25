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
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Staff invitations: the Society Admin gets a link to send to a guard, worker
 * or maintenance person, who may not have an account yet.
 *
 * <p>A link works once, for 48 hours, and only for an account with the invited
 * mobile number. The person signs in (or registers) and accepts.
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
    private final String webBaseUrl;

    /** The web address in the links; without a setting, the first address allowed to call this API. */
    public SocietyInvitationService(SocietyInvitationRepository invitationRepository,
                                    SocietyMembershipRepository membershipRepository,
                                    SocietyRepository societyRepository,
                                    UserRepository userRepository,
                                    SocietyNotifier notifier,
                                    SocietyRateLimiter rateLimiter,
                                    AuditService auditService,
                                    @Value("${app.society.web-base-url:}") String webBaseUrl,
                                    @Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins) {
        this.invitationRepository = invitationRepository;
        this.membershipRepository = membershipRepository;
        this.societyRepository = societyRepository;
        this.userRepository = userRepository;
        this.notifier = notifier;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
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
        invitationRepository.cancelEarlier(society.societyId(), request.mobileNumber(), request.role(), now);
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
        String link = webBaseUrl + "/#/join/" + code;
        String last4 = request.mobileNumber().substring(request.mobileNumber().length() - 4);
        return InvitationResponse.created(invitation, code, link, society.name() + " invites you as "
                + roleName(request.role()) + " on NagrikConnect. Open " + link + " and use your mobile number ending "
                + last4 + ". The link works once, for " + VALID_HOURS + " hours.");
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

    /** The signed-in person accepts and becomes staff at once. */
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

    private SocietyInvitation usable(String code) {
        return invitationRepository.findByCodeHash(InvitationCode.hash(code))
                .filter(i -> i.isOpen(LocalDateTime.now()) && i.getSociety().getStatus() == SocietyStatus.ACTIVE)
                .orElseThrow(SocietyInvitationService::gone);
    }

    private static ResponseStatusException gone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,
                "This invitation does not work any more. Ask the Society Admin for a new link");
    }

    private static String roleName(SocietyRole role) {
        return switch (role) {
            case GUARD -> "guard";
            case WORKER -> "worker";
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

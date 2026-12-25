package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.ProofResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.ProofType;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * The proof a resident adds to a join request: a photo of the rent agreement
 * or the electricity bill, never an identity document.
 *
 * <p>Only the person who asked to join can add it and only the Society Admin
 * can see it. The file is deleted when the request is decided or withdrawn.
 */
@Service
public class SocietyProofService {

    /** Asking again within this time does not send another notification. */
    private static final int ASK_AGAIN_AFTER_MINUTES = 60;

    private final SocietyMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final ProofMedia media;
    private final SocietyNotifier notifier;
    private final AuditService auditService;

    public SocietyProofService(SocietyMembershipRepository membershipRepository, UserRepository userRepository,
                               ProofMedia media, SocietyNotifier notifier, AuditService auditService) {
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.media = media;
        this.notifier = notifier;
        this.auditService = auditService;
    }

    /** The person adds a proof to their own PENDING request, or replaces it. */
    @Transactional
    public MembershipResponse add(User user, String membershipPublicId, ProofType type, MultipartFile photo) {
        SocietyMembership membership = membershipRepository.findByPublicIdWithSocietyAndUser(membershipPublicId)
                .filter(m -> m.getUser().getUserId().equals(user.getUserId()))
                .orElseThrow(SocietyProofService::notFound);
        requirePending(membership);
        String oldKey = membership.getProofKey();
        membership.setProofKey(media.store(photo, membership.getSociety().getPublicId(), membershipPublicId));
        membership.setProofType(type);
        membership.setProofAddedAt(LocalDateTime.now());
        if (oldKey != null) {
            media.delete(oldKey);
        }
        if (membership.getProofRequestedAt() != null) {
            notifier.notifyRoles(membership.getSociety().getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN),
                    user.getUserId(), membership.getSociety().getName() + ": " + membership.getUser().getFullName()
                            + " added a proof for " + membership.getUnitLabel() + ".");
        }
        return MembershipResponse.of(membershipRepository.save(membership), membership.getSociety());
    }

    /** The Society Admin asks the person to add a proof. */
    @Transactional
    public void ask(String membershipPublicId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        SocietyMembership membership = inThisSociety(society, membershipPublicId);
        requirePending(membership);
        if (membership.getProofKey() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A proof is already added");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = membership.getProofRequestedAt();
        if (last != null && last.isAfter(now.minusMinutes(ASK_AGAIN_AFTER_MINUTES))) {
            return;
        }
        membership.setProofRequestedAt(now);
        membershipRepository.save(membership);
        audit(society, membership, "SOCIETY_PROOF_REQUESTED");
        notifier.notifyUser(membership.getUser().getUserId(), society.name() + ": please add a photo of your rent "
                + "agreement or electricity bill for " + membership.getUnitLabel()
                + ". Open Society, then Join your society. Do not send Aadhaar.");
    }

    /** The Society Admin looks at the proof; each look is written to the audit log. */
    @Transactional
    public ProofResponse view(String membershipPublicId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        SocietyMembership membership = inThisSociety(society, membershipPublicId);
        if (membership.getProofKey() == null || membership.getStatus() != MembershipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No proof added yet");
        }
        audit(society, membership, "SOCIETY_PROOF_VIEWED");
        return new ProofResponse(membership.getProofType(), media.url(membership.getProofKey()),
                membership.getProofAddedAt());
    }

    /**
     * Deletes the file of a request that was just decided or withdrawn. The
     * caller saves the membership. When storage refuses, the key stays and
     * {@link ProofSweepJob} deletes the file later.
     */
    void discard(SocietyMembership membership) {
        if (membership.getProofKey() != null && media.delete(membership.getProofKey())) {
            membership.setProofKey(null);
        }
    }

    private SocietyMembership inThisSociety(CurrentSociety society, String membershipPublicId) {
        return membershipRepository.findByPublicIdWithSocietyAndUser(membershipPublicId)
                .filter(m -> m.getSociety().getSocietyId().equals(society.societyId()))
                .orElseThrow(SocietyProofService::notFound);
    }

    private static void requirePending(SocietyMembership membership) {
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is already decided");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
    }

    private void audit(CurrentSociety society, SocietyMembership membership, String action) {
        User actor = userRepository.findById(society.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
        auditService.record(actor, action, "SOCIETY", society.societyId(),
                AuditJson.of("society_id", society.publicId(), "membership_id", membership.getPublicId()));
    }
}

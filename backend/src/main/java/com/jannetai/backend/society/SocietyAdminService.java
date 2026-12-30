package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.exception.ResourceNotFoundException;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.dto.AddSocietyAdminRequest;
import com.jannetai.backend.society.dto.CreateSocietyRequest;
import com.jannetai.backend.society.dto.SocietyAdminResponse;
import com.jannetai.backend.society.dto.SocietyResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Super Admin work on societies: create one (row + its own database + its own
 * MySQL user + schema), retry a failed creation, and name its first Society
 * Admin.
 *
 * <p>Creation is deliberately not one transaction: MySQL DDL cannot be rolled
 * back. The row is saved as PROVISIONING first; if creating the database
 * fails, the row stays PROVISIONING and {@link #provisionAgain} repairs it
 * (every provisioning step is idempotent). Only a fully migrated society
 * becomes ACTIVE, and only ACTIVE societies can be entered.
 */
@Service
public class SocietyAdminService {

    private final SocietyRepository societyRepository;
    private final SocietyMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final SocietyProvisioner provisioner;
    private final SocietyProperties properties;
    private final AuditService auditService;

    public SocietyAdminService(SocietyRepository societyRepository,
                               SocietyMembershipRepository membershipRepository,
                               UserRepository userRepository,
                               SocietyProvisioner provisioner,
                               SocietyProperties properties,
                               AuditService auditService) {
        this.societyRepository = societyRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.provisioner = provisioner;
        this.properties = properties;
        this.auditService = auditService;
    }

    public SocietyResponse create(User actor, CreateSocietyRequest request) {
        if (!properties.isConfigured()) {
            throw new SocietyNotConfiguredException();
        }
        String slug = SocietyNames.requireValidSlug(request.slug());
        if (societyRepository.existsBySlug(slug)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A society with this code already exists");
        }
        Society society = societyRepository.save(Society.builder()
                .publicId(UUID.randomUUID().toString())
                .name(request.name().trim())
                .slug(slug)
                .dbName(SocietyNames.dbNameFor(slug))
                .status(SocietyStatus.PROVISIONING)
                .addressLine(request.addressLine())
                .city(request.city())
                .state(request.state())
                .pincode(request.pincode())
                .latitude(request.latitude())
                .longitude(request.longitude())
                .createdBy(actor)
                .build());
        auditService.record(actor, "SOCIETY_CREATED", "SOCIETY", society.getSocietyId(),
                AuditJson.of("society_id", society.getPublicId(), "slug", slug));
        return SocietyResponse.of(provisionAndActivate(actor, society, true));
    }

    /** Repairs a society whose database creation failed earlier, then activates it. */
    public SocietyResponse provisionAgain(User actor, String societyPublicId) {
        Society society = find(societyPublicId);
        if (society.getStatus() == SocietyStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Society is suspended");
        }
        return SocietyResponse.of(provisionAndActivate(actor, society, false));
    }

    @Transactional(readOnly = true)
    public List<SocietyResponse> list() {
        return societyRepository.findAllByOrderByNameAsc().stream().map(SocietyResponse::of).toList();
    }

    @Transactional
    public SocietyAdminResponse addAdmin(User actor, String societyPublicId, AddSocietyAdminRequest request) {
        Society society = find(societyPublicId);
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + request.userId()));
        SocietyMembership membership = membershipRepository
                .findForUserInSociety(user.getUserId(), society.getSocietyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> m.getRole() == SocietyRole.SOCIETY_ADMIN)
                .findFirst()
                .orElseGet(() -> membershipRepository.save(SocietyMembership.builder()
                        .publicId(UUID.randomUUID().toString())
                        .society(society)
                        .user(user)
                        .role(SocietyRole.SOCIETY_ADMIN)
                        .status(MembershipStatus.APPROVED)
                        .decidedBy(actor)
                        .decidedAt(LocalDateTime.now())
                        .build()));
        auditService.record(actor, "SOCIETY_ADMIN_ADDED", "SOCIETY", society.getSocietyId(),
                AuditJson.of("society_id", society.getPublicId(), "user_id", user.getUserId()));
        return new SocietyAdminResponse(membership.getPublicId(), society.getPublicId(), user.getUserId(),
                user.getFullName(), membership.getStatus());
    }

    @Transactional(readOnly = true)
    public List<SocietyAdminResponse> admins(String societyPublicId) {
        Society society = find(societyPublicId);
        return membershipRepository.findInSociety(society.getSocietyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> m.getRole() == SocietyRole.SOCIETY_ADMIN)
                .map(m -> new SocietyAdminResponse(m.getPublicId(), society.getPublicId(), m.getUser().getUserId(),
                        m.getUser().getFullName(), m.getStatus())).toList();
    }

    /** For a society with no second admin who could agree. */
    @Transactional
    public List<SocietyAdminResponse> removeAdmin(User actor, String societyPublicId, String membershipId) {
        Society society = find(societyPublicId);
        SocietyMembership m = membershipRepository.findByPublicIdWithSocietyAndUser(membershipId)
                .filter(x -> x.getSociety().getSocietyId().equals(society.getSocietyId())
                        && x.getRole() == SocietyRole.SOCIETY_ADMIN && x.getStatus() == MembershipStatus.APPROVED)
                .orElseThrow(() -> new ResourceNotFoundException("Society Admin not found"));
        m.setStatus(MembershipStatus.REMOVED);
        m.setDecidedBy(actor);
        m.setDecidedAt(LocalDateTime.now());
        membershipRepository.save(m);
        auditService.record(actor, "SOCIETY_ADMIN_REMOVED", "SOCIETY", society.getSocietyId(),
                AuditJson.of("society_id", society.getPublicId(), "user_id", m.getUser().getUserId()));
        return admins(societyPublicId).stream().filter(a -> !a.membershipId().equals(membershipId)).toList();
    }

    /**
     * @param brandNew true on first creation: an already existing database is
     *                 refused instead of adopted (SocietyProvisioner#provisionNew)
     */
    private Society provisionAndActivate(User actor, Society society, boolean brandNew) {
        try {
            if (brandNew) {
                provisioner.provisionNew(society.getDbName());
            } else {
                provisioner.provision(society.getDbName());
            }
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Society " + society.getPublicId() + " is saved but its database could not be created yet; "
                            + "retry with POST /api/v1/admin/societies/" + society.getPublicId() + "/provision", ex);
        }
        if (society.getStatus() != SocietyStatus.ACTIVE) {
            society.setStatus(SocietyStatus.ACTIVE);
            society = societyRepository.save(society);
            auditService.record(actor, "SOCIETY_ACTIVATED", "SOCIETY", society.getSocietyId(),
                    AuditJson.of("society_id", society.getPublicId()));
        }
        // Re-read so database-filled columns (created_at) are in the response.
        return societyRepository.findById(society.getSocietyId()).orElse(society);
    }

    private Society find(String societyPublicId) {
        return societyRepository.findByPublicId(societyPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Society not found: " + societyPublicId));
    }
}

package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.dto.JoinSocietyRequest;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.SocietySearchResult;
import com.jannetai.backend.society.dto.UnitOption;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.household.HouseholdRules;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Finding a society and asking to join one of its units, for any logged-in
 * person (no society token needed yet).
 *
 * <p>Only ACTIVE societies are listed or joinable. A request is PENDING until
 * the Society Admin approves it (the unit's owner may approve a tenant or a
 * family member). Unit labels are read from the society's own database with
 * the society's own MySQL user.
 */
@Service
public class SocietyDirectoryService {

    static final int MAX_RESULTS = 20;
    static final int MAX_UNITS = 50;
    private static final Set<MembershipStatus> LIVE = Set.of(MembershipStatus.PENDING, MembershipStatus.APPROVED);

    private final SocietyRepository societyRepository;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyJdbc societyJdbc;
    private final SocietyProperties properties;
    private final AuditService auditService;
    private final SocietyProofService proofService;
    private final SocietyAlerts alerts;

    public SocietyDirectoryService(SocietyRepository societyRepository,
                                   SocietyMembershipRepository membershipRepository,
                                   SocietyJdbc societyJdbc,
                                   SocietyProperties properties,
                                   AuditService auditService,
                                   SocietyProofService proofService,
                                   SocietyAlerts alerts) {
        this.societyRepository = societyRepository;
        this.membershipRepository = membershipRepository;
        this.societyJdbc = societyJdbc;
        this.properties = properties;
        this.auditService = auditService;
        this.proofService = proofService;
        this.alerts = alerts;
    }

    /** ACTIVE societies matching a name, city or 6-digit PIN code (at least 2 characters). */
    @Transactional(readOnly = true)
    public List<SocietySearchResult> search(String query) {
        requireConfigured();
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) {
            throw new IllegalArgumentException("Type at least 2 characters of the society name, city or PIN code");
        }
        String text = "%" + q.toLowerCase(Locale.ROOT).replace("\\", "").replace("%", "").replace("_", "") + "%";
        String pincode = q.matches("^[1-9][0-9]{5}$") ? q : "-";
        return societyRepository.search(SocietyStatus.ACTIVE, text, pincode, PageRequest.of(0, MAX_RESULTS))
                .stream().map(SocietySearchResult::of).toList();
    }

    /** Active units of an ACTIVE society, optionally filtered by label, for the join form. */
    @Transactional(readOnly = true)
    public List<UnitOption> units(String societyPublicId, String query) {
        Society society = activeSociety(societyPublicId);
        String q = query == null ? "" : query.trim();
        Map<String, Object> params = new HashMap<>();
        params.put("q", "%" + q.replace("\\", "").replace("%", "").replace("_", "") + "%");
        params.put("limit", MAX_UNITS);
        return societyJdbc.forDatabase(society.getDbName()).query(
                "SELECT u.public_id, u.label, b.name AS block_name, u.unit_type, u.floor FROM units u "
                        + "LEFT JOIN blocks b ON b.block_id = u.block_id "
                        + "WHERE u.is_active = TRUE AND u.label LIKE :q "
                        + "ORDER BY b.sort_order, b.name, u.floor, u.label LIMIT :limit",
                params,
                (rs, i) -> new UnitOption(rs.getString("public_id"), rs.getString("label"),
                        rs.getString("block_name"), rs.getString("unit_type"),
                        (Integer) rs.getObject("floor", Integer.class)));
    }

    /** Sends a join request (PENDING) for an OWNER, TENANT or FAMILY role in one unit. */
    @Transactional
    public MembershipResponse join(User user, String societyPublicId, JoinSocietyRequest request) {
        if (request.role() == null || !request.role().isResident()) {
            throw new IllegalArgumentException("Choose Owner, Tenant or Family member");
        }
        if (request.role() == SocietyRole.CO_OWNER) {
            throw new IllegalArgumentException("A co-owner is invited by the owner of the flat");
        }
        Society society = activeSociety(societyPublicId);
        String unitLabel = unitLabel(society, request.unitId())
                .orElseThrow(() -> new IllegalArgumentException("This flat or villa is not in the society"));
        if (membershipRepository.existsBySociety_SocietyIdAndUser_UserIdAndRoleAndUnitPublicIdAndStatusIn(
                society.getSocietyId(), user.getUserId(), request.role(), request.unitId(), LIVE)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already have a request or membership for this flat in this role");
        }
        SocietyMembership membership = membershipRepository.save(SocietyMembership.builder()
                .publicId(UUID.randomUUID().toString())
                .society(society)
                .user(user)
                .role(request.role())
                .status(MembershipStatus.PENDING)
                .unitPublicId(request.unitId())
                .unitLabel(unitLabel)
                .familyOf(request.role() != SocietyRole.FAMILY ? null
                        : request.familyOf() == null ? HouseSide.OWNER : request.familyOf())
                .build());
        auditService.record(user, "SOCIETY_JOIN_REQUESTED", "SOCIETY", society.getSocietyId(),
                AuditJson.of("society_id", society.getPublicId(), "membership_id", membership.getPublicId(),
                        "role", request.role().name()));
        tellDeciders(society, membership);
        return MembershipResponse.of(membership, society);
    }

    /** The Society Admin, and the people of the flat who may decide about this person. */
    private void tellDeciders(Society society, SocietyMembership request) {
        String title = society.getName() + ": somebody wants to join";
        String message = request.getUser().getFullName() + " wants to join as " + SocietyMemberService.label(request.getRole())
                + " of " + request.getUnitLabel() + ". Open MyNivjan to decide.";
        Long asker = request.getUser().getUserId();
        alerts.alertRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), asker, title, message);
        List<Long> people = membershipRepository.findInSocietyForUnits(society.getSocietyId(), MembershipStatus.APPROVED,
                        List.of(request.getUnitPublicId())).stream()
                .filter(m -> HouseholdRules.manages(List.of(m), request))
                .map(m -> m.getUser().getUserId()).filter(id -> !id.equals(asker)).distinct().toList();
        alerts.alertUsers(people, title, message);
    }

    /** The person withdraws their own PENDING request. */
    @Transactional
    public MembershipResponse cancel(User user, String membershipPublicId) {
        SocietyMembership membership = membershipRepository.findByPublicIdWithSocietyAndUser(membershipPublicId)
                .filter(m -> m.getUser().getUserId().equals(user.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a pending request can be withdrawn");
        }
        membership.setStatus(MembershipStatus.REMOVED);
        proofService.discard(membership);
        return MembershipResponse.of(membershipRepository.save(membership), membership.getSociety());
    }

    private Optional<String> unitLabel(Society society, String unitPublicId) {
        List<String> labels = societyJdbc.forDatabase(society.getDbName()).queryForList(
                "SELECT label FROM units WHERE public_id = :id AND is_active = TRUE",
                Map.of("id", unitPublicId), String.class);
        return labels.stream().findFirst();
    }

    private Society activeSociety(String societyPublicId) {
        requireConfigured();
        return societyRepository.findByPublicId(societyPublicId)
                .filter(s -> s.getStatus() == SocietyStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Society not found"));
    }

    private void requireConfigured() {
        if (!properties.isConfigured()) {
            throw new SocietyNotConfiguredException();
        }
    }
}

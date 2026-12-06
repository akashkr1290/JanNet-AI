package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.security.JwtService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.SocietyEntryResponse;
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

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Decides who may work inside which society.
 *
 * <p>A person may enter a society only while the society is ACTIVE and they
 * hold at least one APPROVED membership in it. The same check runs again on
 * every request made with a society token, so suspending a society or
 * removing a member takes effect immediately, not when the token expires.
 */
@Service
public class SocietyAccessService {

    static final String NOT_A_MEMBER = "You are not an approved member of this society";

    private final SocietyRepository societyRepository;
    private final SocietyMembershipRepository membershipRepository;
    private final JwtService jwtService;
    private final SocietyProperties properties;

    public SocietyAccessService(SocietyRepository societyRepository,
                                SocietyMembershipRepository membershipRepository,
                                JwtService jwtService,
                                SocietyProperties properties) {
        this.societyRepository = societyRepository;
        this.membershipRepository = membershipRepository;
        this.jwtService = jwtService;
        this.properties = properties;
    }

    /** The society and the person's approved roles, or empty if they may not be in it right now. */
    @Transactional(readOnly = true)
    public Optional<CurrentSociety> resolve(Long userId, String societyPublicId) {
        if (userId == null || societyPublicId == null || !properties.isConfigured()) {
            return Optional.empty();
        }
        Optional<Society> found = societyRepository.findByPublicId(societyPublicId);
        if (found.isEmpty() || found.get().getStatus() != SocietyStatus.ACTIVE) {
            return Optional.empty();
        }
        Society society = found.get();
        List<SocietyMembership> approved = membershipRepository.findForUserInSociety(
                userId, society.getSocietyId(), MembershipStatus.APPROVED);
        if (approved.isEmpty()) {
            return Optional.empty();
        }
        Set<SocietyRole> roles = EnumSet.noneOf(SocietyRole.class);
        approved.forEach(m -> roles.add(m.getRole()));
        return Optional.of(new CurrentSociety(society.getSocietyId(), society.getPublicId(), society.getName(),
                society.getDbName(), userId, roles));
    }

    /**
     * Issues a society access token. Unknown societies and societies the
     * person does not belong to get the same answer (HTTP 403), so the
     * endpoint cannot be used to discover which societies exist.
     */
    @Transactional(readOnly = true)
    public SocietyEntryResponse enter(User user, String societyPublicId) {
        if (!properties.isConfigured()) {
            throw new SocietyNotConfiguredException();
        }
        CurrentSociety society = resolve(user.getUserId(), societyPublicId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, NOT_A_MEMBER));
        String token = jwtService.generateSocietyAccessToken(user, society.publicId());
        return new SocietyEntryResponse(token, "Bearer", jwtService.accessTokenExpiryMinutes(),
                society.publicId(), society.name(), society.roles());
    }

    /** Every membership the person holds or has requested, in any society. */
    @Transactional(readOnly = true)
    public List<MembershipResponse> myMemberships(User user) {
        return membershipRepository.findAllForUser(user.getUserId()).stream()
                .filter(m -> m.getStatus() != MembershipStatus.REMOVED)
                .map(m -> new MembershipResponse(m.getPublicId(), m.getSociety().getPublicId(),
                        m.getSociety().getName(), m.getSociety().getStatus(), m.getRole(), m.getStatus(),
                        m.getUnitLabel(), m.getUnitPublicId()))
                .toList();
    }
}

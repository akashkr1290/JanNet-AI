package com.jannetai.backend.society.household;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What else changes when a person moves into or out of a flat. Called inside
 * the caller's transaction of the platform database; the society's own
 * database is changed last, so an error there undoes everything.
 */
@Component
public class HouseholdMoves {

    private final SocietyMembershipRepository membershipRepository;
    private final SocietyInvitationRepository invitationRepository;
    private final SocietyJdbc societyJdbc;

    public HouseholdMoves(SocietyMembershipRepository membershipRepository,
                          SocietyInvitationRepository invitationRepository, SocietyJdbc societyJdbc) {
        this.membershipRepository = membershipRepository;
        this.invitationRepository = invitationRepository;
        this.societyJdbc = societyJdbc;
    }

    /**
     * Saves a membership that is approved now. The person sees visitors from
     * now on only. With a new tenant the flat counts as rented out, until an
     * owner says that they live there too.
     */
    public SocietyMembership moveIn(SocietyMembership member) {
        if (!member.getRole().isResident()) {
            return membershipRepository.save(member);
        }
        LocalDateTime now = LocalDateTime.now();
        member.setStatus(MembershipStatus.APPROVED);
        member.setHomeSince(now);
        if (member.getRole() == SocietyRole.FAMILY && member.getFamilyOf() == null) {
            member.setFamilyOf(HouseSide.OWNER);
        }
        if (member.getRole() == SocietyRole.FAMILY) {
            member.setMayPay(false);
        }
        if (member.side() == HouseSide.OWNER) {
            member.setLivesHere(ownersLiveThere(member));
        }
        SocietyMembership saved = membershipRepository.saveAndFlush(member);
        if (member.getRole() == SocietyRole.TENANT) {
            membershipRepository.setOwnersHome(member.getSociety().getSocietyId(), member.getUnitPublicId(), false, now);
        }
        return saved;
    }

    /**
     * The person no longer belongs to the society in this role. With the last
     * tenant of a flat their family goes too, and the gate asks the owners again.
     *
     * @return everyone who was removed
     */
    public List<SocietyMembership> moveOut(SocietyMembership member, User decidedBy) {
        LocalDateTime now = LocalDateTime.now();
        List<SocietyMembership> leaving = new ArrayList<>(List.of(member));
        boolean wasResident = member.getRole().isResident() && member.getStatus() == MembershipStatus.APPROVED;
        Society society = member.getSociety();
        boolean lastTenant = false;
        if (wasResident && member.getRole() == SocietyRole.TENANT) {
            List<SocietyMembership> tenantSide = membershipRepository.findInSocietyForUnits(society.getSocietyId(),
                            MembershipStatus.APPROVED, Set.of(member.getUnitPublicId())).stream()
                    .filter(m -> m.side() == HouseSide.TENANT && !m.getPublicId().equals(member.getPublicId())).toList();
            lastTenant = tenantSide.stream().noneMatch(m -> m.getRole() == SocietyRole.TENANT);
            if (lastTenant) {
                leaving.addAll(tenantSide);
            }
        }
        for (SocietyMembership m : leaving) {
            m.setStatus(MembershipStatus.REMOVED);
            m.setDecidedBy(decidedBy);
            m.setDecidedAt(now);
        }
        membershipRepository.saveAllAndFlush(leaving);
        if (!wasResident) {
            return leaving;
        }
        String unit = member.getUnitPublicId();
        for (SocietyMembership m : leaving) {
            invitationRepository.cancelSentBy(society.getSocietyId(), unit, m.getUser().getUserId(), now);
        }
        List<Long> people = leaving.stream().map(m -> m.getUser().getUserId()).distinct().toList();
        if (lastTenant) {
            membershipRepository.setOwnersHome(society.getSocietyId(), unit, true, now);
        }
        clearFlat(society.getDbName(), unit, people, member.getRole() != SocietyRole.FAMILY, now);
        return leaving;
    }

    /** With a new tenant already there, a new owner or relative of the owner is not asked at the gate. */
    private boolean ownersLiveThere(SocietyMembership member) {
        List<SocietyMembership> all = membershipRepository.findInSocietyForUnits(member.getSociety().getSocietyId(),
                MembershipStatus.APPROVED, Set.of(member.getUnitPublicId()));
        List<SocietyMembership> owners = all.stream().filter(m -> m.getRole().isOwnerLike()).toList();
        return owners.isEmpty() ? all.stream().noneMatch(m -> m.getRole() == SocietyRole.TENANT)
                : owners.stream().anyMatch(SocietyMembership::isLivesHere);
    }

    /**
     * Entry codes of the people who left stop working. When a whole household
     * left (not one relative), its vehicles and daily help leave the gate list too.
     */
    private void clearFlat(String dbName, String unit, List<Long> people, boolean household, LocalDateTime now) {
        MapSqlParameterSource p = new MapSqlParameterSource("unit", unit).addValue("people", people).addValue("now", now);
        societyJdbc.inTransaction(dbName, db -> {
            db.update("UPDATE visitor_passes SET status = 'CANCELLED', cancelled_at = :now "
                    + "WHERE unit_public_id = :unit AND created_by_user_id IN (:people) AND status = 'ACTIVE'", p);
            db.update("UPDATE gate_passes SET status = 'CANCELLED' "
                    + "WHERE unit_public_id = :unit AND created_by_user_id IN (:people) AND status = 'OPEN'", p);
            db.update("UPDATE expected_deliveries SET status = 'CANCELLED' "
                    + "WHERE unit_public_id = :unit AND created_by_user_id IN (:people) AND status = 'OPEN'", p);
            p.addValue("today", GateRules.indianDate(now));
            db.update("UPDATE amenity_bookings SET status = 'CANCELLED' WHERE unit_public_id = :unit "
                    + "AND created_by_user_id IN (:people) AND status = 'BOOKED' AND booked_on > :today", p);
            if (household) {
                db.update("DELETE FROM resident_vehicles WHERE unit_public_id = :unit AND added_by_user_id IN (:people)", p);
                List<Long> helpers = db.queryForList("SELECT helper_id FROM daily_helper_units "
                        + "WHERE unit_public_id = :unit AND added_by_user_id IN (:people)", p, Long.class);
                if (!helpers.isEmpty()) {
                    p.addValue("helpers", helpers);
                    db.update("DELETE FROM daily_helper_units WHERE unit_public_id = :unit AND helper_id IN (:helpers)", p);
                    db.update("UPDATE daily_helpers h SET h.status = 'REMOVED', h.gate_code = NULL "
                            + "WHERE h.helper_id IN (:helpers) AND NOT EXISTS "
                            + "(SELECT 1 FROM daily_helper_units u WHERE u.helper_id = h.helper_id)", p);
                }
            }
            return null;
        });
    }
}

package com.jannetai.backend.society.repository;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SocietyMembershipRepository extends JpaRepository<SocietyMembership, Long> {

    /** All of one person's memberships, with their society: by society name, then newest first. */
    @Query("select m from SocietyMembership m join fetch m.society s "
            + "where m.user.userId = :userId order by s.name asc, m.createdAt desc")
    List<SocietyMembership> findAllForUser(@Param("userId") Long userId);

    /** One person's memberships in one society that have the given status. */
    @Query("select m from SocietyMembership m "
            + "where m.user.userId = :userId and m.society.societyId = :societyId and m.status = :status")
    List<SocietyMembership> findForUserInSociety(@Param("userId") Long userId,
                                                 @Param("societyId") Long societyId,
                                                 @Param("status") MembershipStatus status);

    /** One membership with its society and person (for approvals and cancelling). */
    @Query("select m from SocietyMembership m join fetch m.society join fetch m.user where m.publicId = :publicId")
    Optional<SocietyMembership> findByPublicIdWithSocietyAndUser(@Param("publicId") String publicId);

    /** Memberships of one society with the given status, with their people, newest first. */
    @Query("select m from SocietyMembership m join fetch m.user "
            + "where m.society.societyId = :societyId and m.status = :status order by m.createdAt desc")
    List<SocietyMembership> findInSociety(@Param("societyId") Long societyId,
                                          @Param("status") MembershipStatus status);

    /** Same, limited to the given units (an owner sees requests for their own flats only). */
    @Query("select m from SocietyMembership m join fetch m.user "
            + "where m.society.societyId = :societyId and m.status = :status and m.unitPublicId in :units "
            + "order by m.createdAt desc")
    List<SocietyMembership> findInSocietyForUnits(@Param("societyId") Long societyId,
                                                  @Param("status") MembershipStatus status,
                                                  @Param("units") Collection<String> units);

    /** Is there already a live request or membership for this person, role and unit? */
    boolean existsBySociety_SocietyIdAndUser_UserIdAndRoleAndUnitPublicIdAndStatusIn(
            Long societyId, Long userId, com.jannetai.backend.society.entity.SocietyRole role,
            String unitPublicId, Collection<MembershipStatus> statuses);

    /** How many people a unit has. */
    interface UnitPeople {
        String getUnitId();

        long getPeople();
    }

    /** People per unit of one society with the given status; a person with two roles in a flat counts once. */
    @Query("select m.unitPublicId as unitId, count(distinct m.user.userId) as people from SocietyMembership m "
            + "where m.society.societyId = :societyId and m.status = :status and m.unitPublicId is not null "
            + "group by m.unitPublicId")
    List<UnitPeople> countPeoplePerUnit(@Param("societyId") Long societyId, @Param("status") MembershipStatus status);

    long countBySociety_SocietyIdAndUnitPublicIdAndStatus(Long societyId, String unitPublicId, MembershipStatus status);

    /** The flat got a new number: its members and requests show it too. */
    @Modifying
    @Transactional
    @Query("update SocietyMembership m set m.unitLabel = :label "
            + "where m.society.societyId = :societyId and m.unitPublicId = :unitPublicId")
    int changeUnitLabel(@Param("societyId") Long societyId, @Param("unitPublicId") String unitPublicId,
                        @Param("label") String label);

    /**
     * The owners' household of a flat: does the gate ask them (true) or is the flat rented out (false)?
     * They see visitors from now on only, never those of the other household.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("update SocietyMembership m set m.livesHere = :home, m.homeSince = :since "
            + "where m.society.societyId = :societyId and m.unitPublicId = :unitPublicId "
            + "and m.role <> com.jannetai.backend.society.entity.SocietyRole.TENANT "
            + "and (m.familyOf is null or m.familyOf = com.jannetai.backend.society.entity.HouseSide.OWNER)")
    int setOwnersHome(@Param("societyId") Long societyId, @Param("unitPublicId") String unitPublicId,
                      @Param("home") boolean home, @Param("since") LocalDateTime since);

    /** Tenants whose rent agreement ended before the given day. */
    @Query("select m from SocietyMembership m join fetch m.society join fetch m.user "
            + "where m.status = :status and m.stayUntil < :today")
    List<SocietyMembership> findStaysEndedBefore(@Param("status") MembershipStatus status,
                                                 @Param("today") LocalDate today);

    /** Proof files of decided requests, and of waiting ones whose proof is older than the given time. */
    @Query("select m from SocietyMembership m where m.proofKey is not null "
            + "and (m.status <> :pending or m.proofAddedAt < :before)")
    List<SocietyMembership> findProofsToDelete(@Param("pending") MembershipStatus pending,
                                               @Param("before") LocalDateTime before);

    /** The file with this key is gone; nothing happens when the person added a new one meanwhile. */
    @Modifying
    @Transactional
    @Query("update SocietyMembership m set m.proofKey = null where m.membershipId = :id and m.proofKey = :key")
    int clearProofKey(@Param("id") Long membershipId, @Param("key") String key);
}

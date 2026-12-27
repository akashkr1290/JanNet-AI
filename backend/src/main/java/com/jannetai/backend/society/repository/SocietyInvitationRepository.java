package com.jannetai.backend.society.repository;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SocietyInvitationRepository extends JpaRepository<SocietyInvitation, Long> {

    @Query("select i from SocietyInvitation i join fetch i.society where i.codeHash = :hash")
    Optional<SocietyInvitation> findByCodeHash(@Param("hash") String codeHash);

    /** Staff invitations that can still be accepted, newest first. */
    @Query("select i from SocietyInvitation i where i.society.societyId = :societyId and i.unitPublicId is null "
            + "and i.acceptedAt is null and i.cancelledAt is null and i.expiresAt > :now order by i.invitationId desc")
    List<SocietyInvitation> findOpen(@Param("societyId") Long societyId, @Param("now") LocalDateTime now);

    /** Open invitations for these flats, newest first. */
    @Query("select i from SocietyInvitation i left join fetch i.invitedBy where i.society.societyId = :societyId "
            + "and i.unitPublicId in :units and i.acceptedAt is null and i.cancelledAt is null and i.expiresAt > :now "
            + "order by i.invitationId desc")
    List<SocietyInvitation> findOpenForUnits(@Param("societyId") Long societyId,
                                             @Param("units") Collection<String> units,
                                             @Param("now") LocalDateTime now);

    @Modifying
    @Transactional
    @Query("update SocietyInvitation i set i.cancelledAt = :now where i.invitationId = :id and i.acceptedAt is null "
            + "and i.cancelledAt is null")
    int cancelById(@Param("id") Long invitationId, @Param("now") LocalDateTime now);

    /** A person who left a flat: links they sent for it stop working. */
    @Modifying
    @Transactional
    @Query("update SocietyInvitation i set i.cancelledAt = :now where i.society.societyId = :societyId "
            + "and i.unitPublicId = :unit and i.invitedBy.userId = :userId and i.acceptedAt is null "
            + "and i.cancelledAt is null")
    int cancelSentBy(@Param("societyId") Long societyId, @Param("unit") String unitPublicId,
                     @Param("userId") Long userId, @Param("now") LocalDateTime now);

    /** Uses the invitation up; 0 when it was used, cancelled or expired meanwhile, so it works only once. */
    @Modifying
    @Transactional
    @Query("update SocietyInvitation i set i.acceptedAt = :now, i.acceptedBy = :user "
            + "where i.invitationId = :id and i.acceptedAt is null and i.cancelledAt is null and i.expiresAt > :now")
    int accept(@Param("id") Long invitationId, @Param("user") User user, @Param("now") LocalDateTime now);

    @Modifying
    @Transactional
    @Query("update SocietyInvitation i set i.cancelledAt = :now where i.society.societyId = :societyId "
            + "and i.publicId = :publicId and i.unitPublicId is null and i.acceptedAt is null and i.cancelledAt is null")
    int cancel(@Param("societyId") Long societyId, @Param("publicId") String publicId, @Param("now") LocalDateTime now);

    /** A new link for the same person, role and flat ("" for staff) replaces the earlier one. */
    @Modifying
    @Transactional
    @Query("update SocietyInvitation i set i.cancelledAt = :now where i.society.societyId = :societyId "
            + "and i.mobileNumber = :mobile and i.role = :role "
            + "and coalesce(i.unitPublicId, '') = :unit and i.acceptedAt is null and i.cancelledAt is null")
    int cancelEarlier(@Param("societyId") Long societyId, @Param("mobile") String mobileNumber,
                      @Param("role") SocietyRole role, @Param("unit") String unitPublicId, @Param("now") LocalDateTime now);

    @Modifying
    @Transactional
    @Query("delete from SocietyInvitation i where i.expiresAt < :before")
    int deleteEndedBefore(@Param("before") LocalDateTime before);
}

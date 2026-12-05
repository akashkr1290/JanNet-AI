package com.jannetai.backend.society.repository;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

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
}

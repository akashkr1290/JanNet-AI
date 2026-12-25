package com.jannetai.backend.repository;

import com.jannetai.backend.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshToken t SET t.revokedAt = :now WHERE t.familyId = :familyId AND t.revokedAt IS NULL")
    int revokeFamily(@Param("familyId") String familyId, @Param("now") LocalDateTime now);

    /** V41: the newest usable token of an account - the device that is signed in now, if any. */
    Optional<RefreshToken> findFirstByUser_UserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByRefreshTokenIdDesc(
            Long userId, LocalDateTime now);

    /** V41: every other device of the account. */
    @Modifying
    @Query("UPDATE RefreshToken t SET t.revokedAt = :now "
            + "WHERE t.user.userId = :userId AND t.familyId <> :familyId AND t.revokedAt IS NULL")
    int revokeOtherFamilies(@Param("userId") Long userId, @Param("familyId") String familyId,
                            @Param("now") LocalDateTime now);

    @Modifying
    @Query("UPDATE RefreshToken t SET t.revokedAt = :now WHERE t.user.userId = :userId AND t.revokedAt IS NULL")
    int revokeAllForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}

package com.fintransfer.repository;

import java.time.Instant;
import java.util.Optional;

import com.fintransfer.entity.PasswordResetToken;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /**
     * Marks the token as used, but only if it is still unused and not expired. A
     * single UPDATE decides, so two
     * concurrent requests with the same link cannot both succeed: the loser updates
     * 0 rows.
     *
     * @return 1 when this call consumed the token, 0 when it is unknown, used or
     *         expired
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PasswordResetToken t set t.usedAt = :now "
            + "where t.tokenHash = :hash and t.usedAt is null and t.expiresAt > :now")
    int consume(@Param("hash") String hash, @Param("now") Instant now);

    /**
     * Closes every still-open link of the user (a new request or a successful reset
     * replaces older links).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PasswordResetToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    int invalidateOpenTokens(@Param("userId") Long userId, @Param("now") Instant now);

    /**
     * Counts one wrong phone answer and, in the same statement, burns the link once
     * {@code max} wrong answers
     * are reached. Atomic, so parallel guesses cannot slip past the limit.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PasswordResetToken t set t.failedAttempts = t.failedAttempts + 1, "
            + "t.usedAt = case when t.failedAttempts + 1 >= :max then :now else t.usedAt end "
            + "where t.id = :id and t.usedAt is null")
    int recordFailedAttempt(@Param("id") Long id, @Param("now") Instant now, @Param("max") int max);

}
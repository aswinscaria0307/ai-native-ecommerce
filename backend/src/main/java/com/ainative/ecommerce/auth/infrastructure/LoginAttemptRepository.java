package com.ainative.ecommerce.auth.infrastructure;

import com.ainative.ecommerce.auth.domain.LoginAttempt;
import java.net.InetAddress;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence for {@link LoginAttempt}: the counting rules of data-model.md §3. Internal to the
 * auth module.
 */
public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

    /** Failures for this email + IP pair after {@code windowStart} that no success has reset. */
    @Query("""
            SELECT count(a) FROM LoginAttempt a
            WHERE a.email = :email
              AND a.ipAddress = :ip
              AND a.pairResetAt IS NULL
              AND a.attemptedAt > :windowStart
            """)
    long countPairFailures(@Param("email") String email, @Param("ip") InetAddress ip,
            @Param("windowStart") Instant windowStart);

    /** Every failure from this IP after {@code windowStart}. Resets are ignored: this count never drops. */
    @Query("""
            SELECT count(a) FROM LoginAttempt a
            WHERE a.ipAddress = :ip
              AND a.attemptedAt > :windowStart
            """)
    long countIpFailures(@Param("ip") InetAddress ip, @Param("windowStart") Instant windowStart);

    /**
     * Marks this pair's rows that aren't yet reset with {@code pair_reset_at = now}: the only
     * update ever made to the table. Rows dated after {@code now} are left alone, so the
     * {@code pair_reset_at >= attempted_at} check always holds. Must run in the caller's
     * transaction.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE LoginAttempt a SET a.pairResetAt = :now
            WHERE a.email = :email
              AND a.ipAddress = :ip
              AND a.pairResetAt IS NULL
              AND a.attemptedAt <= :now
            """)
    int markPairReset(@Param("email") String email, @Param("ip") InetAddress ip, @Param("now") Instant now);

    /** Deletes rows attempted before {@code cutoff} (retention, NFR-003). Idempotent. */
    @Modifying
    @Query("DELETE FROM LoginAttempt a WHERE a.attemptedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}

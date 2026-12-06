package com.ainative.ecommerce.auth.infrastructure;

import com.ainative.ecommerce.auth.domain.AccountStatus;
import com.ainative.ecommerce.auth.domain.AuthSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for {@link AuthSession}. Internal to the auth module. */
public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {

    /**
     * The session for a token hash, if it is valid at {@code now} (data-model.md → <i>A session is
     * valid when</i>): not revoked, not expired, and its user is {@code ACTIVE}, so tokens of
     * accounts disabled after login are rejected (FR-003). The user is fetched with the session.
     * Uses the unique index on {@code token_hash}.
     */
    @Query("""
            SELECT s FROM AuthSession s JOIN FETCH s.user u
            WHERE s.tokenHash = :tokenHash
              AND s.revokedAt IS NULL
              AND s.expiresAt > :now
              AND u.status = :activeStatus
            """)
    Optional<AuthSession> findValidByTokenHash(@Param("tokenHash") String tokenHash, @Param("now") Instant now,
            @Param("activeStatus") AccountStatus activeStatus);

    /** {@link #findValidByTokenHash(String, Instant, AccountStatus)} for {@code ACTIVE} users. */
    default Optional<AuthSession> findValidByTokenHash(String tokenHash, Instant now) {
        return findValidByTokenHash(tokenHash, now, AccountStatus.ACTIVE);
    }
}

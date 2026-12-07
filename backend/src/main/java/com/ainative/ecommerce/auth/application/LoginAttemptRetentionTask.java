package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.auth.infrastructure.LoginAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes {@code login_attempts} rows older than {@code auth.rate-limit.retention} (24 hours by
 * default), every {@code auth.rate-limit.cleanup-interval} (1 hour), so a row lives at most
 * about 25 hours (NFR-003; research.md R7; data-model.md §3).
 *
 * <p>One idempotent {@code DELETE … WHERE attempted_at < :cutoff}, backed by the index on
 * {@code attempted_at}, so running it on several instances at once is harmless.
 *
 * <p>Uses Spring's built-in {@code @Scheduled}, not a job framework. Revisit when the deferred
 * "background job processing" decision is made (plan.md → Open Issues #3; architecture §14).
 */
@Component
public class LoginAttemptRetentionTask {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptRetentionTask.class);

    private final LoginAttemptRepository loginAttemptRepository;
    private final Duration retention;
    private final Clock clock;

    public LoginAttemptRetentionTask(LoginAttemptRepository loginAttemptRepository, AuthProperties authProperties,
            Clock clock) {
        this.loginAttemptRepository = loginAttemptRepository;
        this.retention = authProperties.rateLimit().retention();
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${auth.rate-limit.cleanup-interval}")
    @Transactional
    public void deleteExpiredAttempts() {
        Instant cutoff = clock.instant().minus(retention);
        int deleted = loginAttemptRepository.deleteOlderThan(cutoff);
        log.debug("Deleted {} login attempt records older than the retention period", deleted);
    }
}

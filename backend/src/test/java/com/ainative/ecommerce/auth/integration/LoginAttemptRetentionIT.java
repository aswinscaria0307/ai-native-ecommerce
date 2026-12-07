package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.ainative.ecommerce.auth.application.LoginAttemptRetentionTask;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * Failed-attempt records are deleted after 24 hours (NFR-003; research.md R7; quickstart.md
 * A13d; tasks.md T043). The task is invoked directly instead of waiting for the scheduler.
 */
class LoginAttemptRetentionIT extends PostgresIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Autowired
    private LoginAttemptRetentionTask retentionTask;

    @Autowired
    private List<ScheduledTaskHolder> scheduledTaskHolders;

    @Test
    void a13dRowsOlderThan24HoursAreDeletedAndNewerRowsRemain() {
        clock.setInstant(NOW);
        insertAttempt("old@shop.com", NOW.minus(Duration.ofHours(24)).minus(Duration.ofMinutes(1)));
        insertAttempt("recent@shop.com", NOW.minus(Duration.ofHours(23)));

        retentionTask.deleteExpiredAttempts();

        assertThat(remainingEmails()).containsExactly("recent@shop.com");
    }

    @Test
    void resetRowsAreDeletedByAgeToo() {
        clock.setInstant(NOW);
        Instant attemptedAt = NOW.minus(Duration.ofHours(25));
        jdbcTemplate.update(
                "INSERT INTO login_attempts (email, ip_address, attempted_at, pair_reset_at) "
                        + "VALUES (?, ?::inet, ?, ?)",
                "reset@shop.com", "198.51.100.10", utc(attemptedAt), utc(NOW.minus(Duration.ofHours(1))));

        retentionTask.deleteExpiredAttempts();

        assertThat(remainingEmails()).isEmpty();
    }

    @Test
    void runningTheTaskAgainIsHarmless() {
        clock.setInstant(NOW);
        insertAttempt("old@shop.com", NOW.minus(Duration.ofHours(30)));
        insertAttempt("recent@shop.com", NOW.minus(Duration.ofMinutes(5)));

        retentionTask.deleteExpiredAttempts();
        retentionTask.deleteExpiredAttempts();

        assertThat(remainingEmails()).containsExactly("recent@shop.com");
    }

    @Test
    void theTaskIsScheduledWithTheConfiguredCleanupInterval() throws Exception {
        Method task = LoginAttemptRetentionTask.class.getMethod("deleteExpiredAttempts");

        assertThat(task.getAnnotation(Scheduled.class))
                .isNotNull()
                .satisfies(scheduled ->
                        assertThat(scheduled.fixedDelayString()).isEqualTo("${auth.rate-limit.cleanup-interval}"));
    }

    /**
     * Scheduling is enabled ({@code AuthSchedulingConfig}): the running application has
     * registered the task with the scheduler, with a fixed delay of
     * {@code auth.rate-limit.cleanup-interval} (1 hour by default).
     */
    @Test
    void schedulingIsEnabledAndTheTaskIsRegisteredHourly() {
        List<FixedDelayTask> retentionTasks = scheduledTaskHolders.stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .map(ScheduledTask::getTask)
                .filter(FixedDelayTask.class::isInstance)
                .map(FixedDelayTask.class::cast)
                // The runnable's description is the qualified method name, also when it is
                // wrapped or the bean is a transactional proxy.
                .filter(task -> task.getRunnable().toString().contains(LoginAttemptRetentionTask.class.getSimpleName())
                        && task.getRunnable().toString().endsWith(".deleteExpiredAttempts"))
                .toList();

        assertThat(retentionTasks).singleElement()
                .satisfies(task -> assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofHours(1)));
    }

    // --- helpers ---

    private void insertAttempt(String email, Instant attemptedAt) {
        jdbcTemplate.update("INSERT INTO login_attempts (email, ip_address, attempted_at) VALUES (?, ?::inet, ?)",
                email, "198.51.100.10", utc(attemptedAt));
    }

    private List<String> remainingEmails() {
        return jdbcTemplate.queryForList("SELECT email FROM login_attempts ORDER BY id", String.class);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

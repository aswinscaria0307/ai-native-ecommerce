package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.application.LoginRateLimiter;
import com.ainative.ecommerce.auth.application.TooManyAttemptsException;
import com.ainative.ecommerce.auth.domain.LoginAttempt;
import com.ainative.ecommerce.auth.infrastructure.LoginAttemptRepository;
import com.ainative.ecommerce.support.MutableClock;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two sliding-window limits (FR-006; research.md R7; data-model.md → Counting rules;
 * tasks.md T041).
 *
 * <p>The repository is backed by an in-memory list that applies the counting rules of
 * data-model.md, so these tests exercise the limiter's arithmetic: thresholds, window start
 * and which rows a reset touches. The SQL itself is covered by {@code RateLimitIT}.
 */
class LoginRateLimiterTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final String EMAIL = "jane@shop.com";
    private static final String IP = "198.51.100.10";
    private static final String OTHER_IP = "198.51.100.20";

    private final List<Row> rows = new ArrayList<>();
    private final LoginAttemptRepository repository = mock(LoginAttemptRepository.class);
    private final MutableClock clock = new MutableClock();

    private LoginRateLimiter limiter;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        inMemoryRepository();
        limiter = new LoginRateLimiter(repository, properties(5, 5), clock);
    }

    // --- thresholds ---

    @Test
    void fourPairFailuresAreAllowed() {
        recordFailures(EMAIL, IP, 4);

        assertThatCode(() -> limiter.checkAllowed(EMAIL, IP)).doesNotThrowAnyException();
    }

    @Test
    void theEmailIpLimitBlocksAtFiveFailures() {
        // A higher per-IP threshold, so only the email + IP limit can fire.
        limiter = new LoginRateLimiter(repository, properties(5, 100), clock);
        recordFailures(EMAIL, IP, 5);

        assertBlocked(EMAIL, IP);
        // Other pairs are not affected: another email from the same IP, the same email elsewhere.
        assertThatCode(() -> limiter.checkAllowed("other@shop.com", IP)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.checkAllowed(EMAIL, OTHER_IP)).doesNotThrowAnyException();
    }

    @Test
    void thePerIpLimitBlocksAtFiveFailuresAcrossEmails() {
        // A higher email + IP threshold, so only the per-IP limit can fire.
        limiter = new LoginRateLimiter(repository, properties(100, 5), clock);
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user" + i + "@shop.com", IP);
        }

        assertBlocked("new@shop.com", IP);
        assertThatCode(() -> limiter.checkAllowed("new@shop.com", OTHER_IP)).doesNotThrowAnyException();
    }

    @Test
    void theRejectionIsTheGeneric429() {
        recordFailures(EMAIL, IP, 5);

        assertThatThrownBy(() -> limiter.checkAllowed(EMAIL, IP))
                .isInstanceOfSatisfying(TooManyAttemptsException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(e.getTitle()).isEqualTo("Too Many Requests");
                    assertThat(e.getDetail()).isEqualTo("Too many attempts. Please try again later.");
                });
    }

    // --- window boundary ---

    @Test
    void failuresStillCountOneMicrosecondBeforeTheWindowEnds() {
        recordFailures(EMAIL, IP, 5);

        clock.setInstant(NOW.plus(WINDOW).minusNanos(1_000));

        assertBlocked(EMAIL, IP);
    }

    @Test
    void failuresLeaveTheWindowAtExactlyFifteenMinutes() {
        recordFailures(EMAIL, IP, 5);

        clock.setInstant(NOW.plus(WINDOW));

        assertThatCode(() -> limiter.checkAllowed(EMAIL, IP)).doesNotThrowAnyException();
    }

    @Test
    void theWindowSlides() {
        recordFailures(EMAIL, IP, 3);
        clock.advance(Duration.ofMinutes(10));
        recordFailures(EMAIL, IP, 2);

        assertBlocked(EMAIL, IP);

        // The first three leave the window 15 minutes after they happened.
        clock.setInstant(NOW.plus(WINDOW));
        assertThatCode(() -> limiter.checkAllowed(EMAIL, IP)).doesNotThrowAnyException();
    }

    // --- pair reset ---

    @Test
    void aPairResetDoesNotChangeThePerIpCount() {
        recordFailures(EMAIL, IP, 4);

        limiter.resetPair(EMAIL, IP);

        assertThat(rows).allSatisfy(row -> assertThat(row.pairResetAt).isEqualTo(NOW));
        assertThatCode(() -> limiter.checkAllowed(EMAIL, IP)).doesNotThrowAnyException();
        // The per-IP count is still 4, so one more failure from the IP, with any email, blocks it.
        limiter.recordFailure("other@shop.com", IP);
        assertBlocked(EMAIL, IP);
        assertBlocked("third@shop.com", IP);
    }

    @Test
    void aPairResetLeavesOtherPairsAlone() {
        limiter = new LoginRateLimiter(repository, properties(5, 100), clock);
        recordFailures(EMAIL, OTHER_IP, 5);
        recordFailures("other@shop.com", IP, 1);

        limiter.resetPair(EMAIL, IP);

        assertThat(rows).allSatisfy(row -> assertThat(row.pairResetAt).isNull());
        assertBlocked(EMAIL, OTHER_IP);
    }

    @Test
    void failuresAfterAResetCountAgainForThePair() {
        limiter = new LoginRateLimiter(repository, properties(5, 100), clock);
        recordFailures(EMAIL, IP, 4);
        limiter.resetPair(EMAIL, IP);
        clock.advance(Duration.ofSeconds(1));

        recordFailures(EMAIL, IP, 4);
        assertThatCode(() -> limiter.checkAllowed(EMAIL, IP)).doesNotThrowAnyException();
        limiter.recordFailure(EMAIL, IP);
        assertBlocked(EMAIL, IP);
    }

    // --- what is recorded ---

    @Test
    void aFailureIsRecordedWithTheEmailIpAndTime() throws Exception {
        limiter.recordFailure(EMAIL, IP);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.email).isEqualTo(EMAIL);
            assertThat(row.ip).isEqualTo(InetAddress.getByName(IP));
            assertThat(row.attemptedAt).isEqualTo(NOW);
            assertThat(row.pairResetAt).isNull();
        });
    }

    @Test
    void aRateLimitedRequestIsNotRecorded() {
        recordFailures(EMAIL, IP, 5);

        for (int i = 0; i < 3; i++) {
            assertBlocked(EMAIL, IP);
        }

        assertThat(rows).hasSize(5);
    }

    @Test
    void checkingAnAllowedRequestRecordsNothing() {
        limiter.checkAllowed(EMAIL, IP);

        assertThat(rows).isEmpty();
        verify(repository, never()).save(any());
    }

    @Test
    void ipv6AddressesAreSupported() {
        recordFailures(EMAIL, "2001:db8::1", 5);

        assertBlocked(EMAIL, "2001:db8:0:0:0:0:0:1");
    }

    // --- transaction boundaries ---

    @Test
    void aFailureIsRecordedInItsOwnTransaction() throws Exception {
        Method recordFailure = LoginRateLimiter.class.getMethod("recordFailure", String.class, String.class);

        assertThat(recordFailure.getAnnotation(Transactional.class))
                .isNotNull()
                .satisfies(tx -> assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRES_NEW));
    }

    @Test
    void aPairResetJoinsTheCallersTransaction() throws Exception {
        Method resetPair = LoginRateLimiter.class.getMethod("resetPair", String.class, String.class);

        assertThat(resetPair.getAnnotation(Transactional.class))
                .isNotNull()
                .satisfies(tx -> assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY));
    }

    // --- helpers ---

    private void recordFailures(String email, String ip, int count) {
        for (int i = 0; i < count; i++) {
            limiter.recordFailure(email, ip);
        }
    }

    private void assertBlocked(String email, String ip) {
        assertThatThrownBy(() -> limiter.checkAllowed(email, ip)).isInstanceOf(TooManyAttemptsException.class);
    }

    /** Applies data-model.md → Counting rules to {@link #rows}. */
    private void inMemoryRepository() {
        when(repository.save(any(LoginAttempt.class))).thenAnswer(invocation -> {
            LoginAttempt attempt = invocation.getArgument(0);
            assertThat(attempt.getPairResetAt()).as("a new failure is never already reset").isNull();
            rows.add(new Row(attempt.getEmail(), attempt.getIpAddress(), attempt.getAttemptedAt()));
            return attempt;
        });
        when(repository.countPairFailures(any(), any(), any())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            InetAddress ip = invocation.getArgument(1);
            Instant windowStart = invocation.getArgument(2);
            return rows.stream()
                    .filter(row -> row.email.equals(email) && row.ip.equals(ip))
                    .filter(row -> row.pairResetAt == null && row.attemptedAt.isAfter(windowStart))
                    .count();
        });
        when(repository.countIpFailures(any(), any())).thenAnswer(invocation -> {
            InetAddress ip = invocation.getArgument(0);
            Instant windowStart = invocation.getArgument(1);
            return rows.stream()
                    .filter(row -> row.ip.equals(ip) && row.attemptedAt.isAfter(windowStart))
                    .count();
        });
        when(repository.markPairReset(any(), any(), any())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            InetAddress ip = invocation.getArgument(1);
            Instant now = invocation.getArgument(2);
            List<Row> pair = rows.stream()
                    .filter(row -> row.email.equals(email) && row.ip.equals(ip))
                    .filter(row -> row.pairResetAt == null && !row.attemptedAt.isAfter(now))
                    .toList();
            pair.forEach(row -> row.pairResetAt = now);
            return pair.size();
        });
    }

    /** One {@code login_attempts} row as the in-memory repository stores it. */
    private static final class Row {

        private final String email;
        private final InetAddress ip;
        private final Instant attemptedAt;
        private Instant pairResetAt;

        Row(String email, InetAddress ip, Instant attemptedAt) {
            this.email = email;
            this.ip = ip;
            this.attemptedAt = attemptedAt;
        }
    }

    private static AuthProperties properties(int maxPerEmailIp, int maxPerIp) {
        return new AuthProperties(
                new AuthProperties.Session(Duration.ofHours(8)),
                new AuthProperties.Password(12),
                new AuthProperties.RateLimit(maxPerEmailIp, maxPerIp, WINDOW, Duration.ofHours(24), Duration.ofHours(1)),
                List.of());
    }
}

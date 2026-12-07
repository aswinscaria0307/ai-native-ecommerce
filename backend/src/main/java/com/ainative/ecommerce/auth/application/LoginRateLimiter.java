package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.auth.domain.LoginAttempt;
import com.ainative.ecommerce.auth.infrastructure.LoginAttemptRepository;
import com.ainative.ecommerce.common.web.IpLiterals;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two sliding-window login limits of FR-006 (research.md R7; data-model.md §3):
 *
 * <ul>
 *   <li>{@code auth.rate-limit.max-failures-per-email-ip} failures per window for one
 *       normalized email + client IP pair, reset by a successful login from that pair;</li>
 *   <li>{@code auth.rate-limit.max-failures-per-ip} failures per window for one client IP,
 *       never reset.</li>
 * </ul>
 *
 * <p>The window ({@code auth.rate-limit.window}) covers attempts strictly after
 * {@code now - window}. Registered and unregistered emails are treated identically (NFR-003).
 * Only counted failures are recorded: rate-limited requests and {@code 400} validation errors
 * never reach {@link #recordFailure}.
 *
 * <p>Accepted limitation (R7): two parallel requests can both pass the check, so a burst can
 * slightly exceed a limit. Sequential behaviour is exact.
 */
@Component
public class LoginRateLimiter {

    private final LoginAttemptRepository loginAttemptRepository;
    private final AuthProperties.RateLimit limits;
    private final Clock clock;

    public LoginRateLimiter(LoginAttemptRepository loginAttemptRepository, AuthProperties authProperties, Clock clock) {
        this.loginAttemptRepository = loginAttemptRepository;
        this.limits = authProperties.rateLimit();
        this.clock = clock;
    }

    /**
     * Throws {@link TooManyAttemptsException} if either limit is reached for this normalized
     * email and client IP. Records nothing.
     */
    public void checkAllowed(String email, String clientIp) {
        InetAddress ip = toAddress(clientIp);
        Instant windowStart = now().minus(limits.window());
        if (loginAttemptRepository.countPairFailures(email, ip, windowStart) >= limits.maxFailuresPerEmailIp()
                || loginAttemptRepository.countIpFailures(ip, windowStart) >= limits.maxFailuresPerIp()) {
            throw new TooManyAttemptsException();
        }
    }

    /**
     * Records one counted failure. Runs in its own transaction, so the record stays committed
     * when the request ends with {@code 401}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(String email, String clientIp) {
        loginAttemptRepository.save(new LoginAttempt(email, toAddress(clientIp), now()));
    }

    /**
     * Resets the count for this email + IP pair after a successful login. Joins the caller's
     * transaction, the one that creates the session, and refuses to run without one. The
     * per-IP count is not affected, because no row is deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void resetPair(String email, String clientIp) {
        loginAttemptRepository.markPairReset(email, toAddress(clientIp), now());
    }

    /** Microsecond precision, as stored by PostgreSQL {@code TIMESTAMPTZ}. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static InetAddress toAddress(String clientIp) {
        return IpLiterals.parse(clientIp)
                .orElseThrow(() -> new IllegalArgumentException("The client IP is not an IP address literal"));
    }
}

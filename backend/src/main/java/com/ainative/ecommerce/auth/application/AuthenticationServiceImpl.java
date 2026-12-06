package com.ainative.ecommerce.auth.application;

import com.ainative.ecommerce.auth.domain.AccountStatus;
import com.ainative.ecommerce.auth.domain.AuthSession;
import com.ainative.ecommerce.auth.domain.User;
import com.ainative.ecommerce.auth.infrastructure.AuthSessionRepository;
import com.ainative.ecommerce.auth.infrastructure.UserRepository;
import com.ainative.ecommerce.auth.api.AuthenticatedUser;
import com.ainative.ecommerce.auth.api.AuthenticationService;
import com.ainative.ecommerce.common.web.RequestIdFilter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Login (plan.md → Request Flows → Login, steps 2 and 4–7). The rate-limit check (step 3) and
 * the pair reset are added in US3.
 *
 * <p>Every attempt runs exactly one BCrypt comparison, whatever the outcome (research.md R6):
 * against the stored hash, or against a dummy hash computed at startup when the email is unknown
 * or the password is over 72 UTF-8 bytes (R4). All failures throw the same
 * {@link InvalidCredentialsException}, so neither the response nor its timing reveals whether an
 * account exists or is disabled (NFR-003).
 *
 * <p>Transaction scope (plan.md → Request Flows → Login, steps 5 and 7; Phase 3 review,
 * 2026-12-06): the user lookup and the BCrypt check run outside any transaction, so no database
 * connection is held during the ~250 ms BCrypt work. Only the writes on success run in one short
 * transaction: the session insert now, joined by the rate-limit pair reset in US3.
 *
 * <p>Each outcome is logged at INFO with the outcome, the user id (success only), the client IP
 * and the request id (research.md R14). The password, the raw token, the token hash and the
 * email supplied on a failure are never logged.
 */
@Service
public class AuthenticationServiceImpl implements AuthenticationService {

    /** BCrypt only uses the first 72 bytes of a password (research.md R4). */
    static final int MAX_PASSWORD_BYTES = 72;

    /**
     * Compared against the dummy hash in place of an over-length password, which BCrypt can't
     * process. The result of that comparison is always ignored.
     */
    private static final String OVER_LENGTH_PLACEHOLDER = "over-length-password-placeholder";

    private static final Logger log = LoggerFactory.getLogger(AuthenticationServiceImpl.class);

    private final UserRepository userRepository;
    private final AuthSessionRepository authSessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailNormalizer emailNormalizer;
    private final SessionTokenService sessionTokenService;
    private final AuthProperties authProperties;
    private final Clock clock;
    private final TransactionOperations transactions;
    private final String dummyHash;

    public AuthenticationServiceImpl(UserRepository userRepository, AuthSessionRepository authSessionRepository,
            PasswordEncoder passwordEncoder, EmailNormalizer emailNormalizer, SessionTokenService sessionTokenService,
            AuthProperties authProperties, Clock clock, TransactionOperations transactions) {
        this.userRepository = userRepository;
        this.authSessionRepository = authSessionRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailNormalizer = emailNormalizer;
        this.sessionTokenService = sessionTokenService;
        this.authProperties = authProperties;
        this.clock = clock;
        this.transactions = transactions;
        // Same encoder, so the same cost factor as real hashes. The random input means no
        // password can ever match it.
        this.dummyHash = passwordEncoder.encode(randomSecret());
    }

    @Override
    public LoginResult login(String email, String password, String clientIp) {
        String normalizedEmail = emailNormalizer.normalize(email);
        Optional<User> user = userRepository.findByEmail(normalizedEmail);
        boolean overLength = password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;

        // Exactly one comparison on every path.
        boolean passwordMatches;
        if (user.isPresent() && !overLength) {
            passwordMatches = passwordEncoder.matches(password, user.get().getPasswordHash());
        } else {
            passwordEncoder.matches(overLength ? OVER_LENGTH_PLACEHOLDER : password, dummyHash);
            passwordMatches = false;
        }

        if (!passwordMatches || user.get().getStatus() != AccountStatus.ACTIVE) {
            log.info("Login outcome=FAILURE clientIp={} requestId={}", clientIp, requestId());
            throw new InvalidCredentialsException();
        }
        LoginResult result = createSession(user.get());
        log.info("Login outcome=SUCCESS userId={} clientIp={} requestId={}", user.get().getId(), clientIp, requestId());
        return result;
    }

    private LoginResult createSession(User user) {
        // Microsecond precision, as stored by PostgreSQL TIMESTAMPTZ, so the returned expiry
        // equals the stored one.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant expiresAt = now.plus(authProperties.session().ttl());
        String token = sessionTokenService.generateToken();
        AuthSession session = new AuthSession(UUID.randomUUID(), user, sessionTokenService.hash(token), now, expiresAt);
        // The only transaction in a login: writes only, no BCrypt (step 7).
        transactions.executeWithoutResult(status -> authSessionRepository.save(session));
        return new LoginResult(token, expiresAt, user.getRole());
    }

    /**
     * Resolves a raw bearer token to the authenticated user (research.md R1; FR-004): token →
     * SHA-256 hash → valid session → user → role. Revoked or expired sessions and disabled
     * accounts give an empty result.
     */
    @Override
    public Optional<AuthenticatedUser> authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return authSessionRepository.findValidByTokenHash(sessionTokenService.hash(rawToken), clock.instant())
                .map(session -> new AuthenticatedUser(
                        session.getUser().getId(), session.getUser().getRole(), session.getId()));
    }

    /** Revokes only the given session (FR-005); the user's other sessions stay valid. */
    @Override
    @Transactional
    public void logout(UUID sessionId) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        authSessionRepository.findById(sessionId).ifPresent(session -> session.revoke(now));
    }

    private static String requestId() {
        return MDC.get(RequestIdFilter.MDC_KEY);
    }

    private static String randomSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}

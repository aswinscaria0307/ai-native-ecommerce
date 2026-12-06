package com.ainative.ecommerce.support;

import com.ainative.ecommerce.auth.api.Role;
import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.application.EmailNormalizer;
import com.ainative.ecommerce.auth.application.SessionTokenService;
import com.ainative.ecommerce.auth.domain.AccountStatus;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Test data for authentication (tasks.md T020). Registration is out of scope, so tests create
 * accounts here (data-model.md → Creating accounts).
 *
 * <ul>
 *   <li>Accounts get real BCrypt hashes from the application's {@link PasswordEncoder}
 *       (cost 12, {@code auth.password.bcrypt-strength}).</li>
 *   <li>Sessions are created through {@link SessionTokenService}: only the token hash is
 *       stored, and the raw token is returned to the test.</li>
 * </ul>
 */
public class AuthFixtures {

    /** The password of every fixture account unless a test chooses another. */
    public static final String PASSWORD = "Correct-Horse-Battery-Staple-42";

    /** An account created by these fixtures, with its plaintext password for login tests. */
    public record FixtureUser(long id, String email, String password, Role role, AccountStatus status) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final EmailNormalizer emailNormalizer;
    private final SessionTokenService sessionTokenService;
    private final AuthProperties authProperties;
    private final MutableClock clock;

    /** BCrypt at cost 12 takes about 250 ms, so each distinct password is hashed once per run. */
    private final Map<String, String> hashCache = new ConcurrentHashMap<>();

    public AuthFixtures(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, EmailNormalizer emailNormalizer,
            SessionTokenService sessionTokenService, AuthProperties authProperties, MutableClock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.emailNormalizer = emailNormalizer;
        this.sessionTokenService = sessionTokenService;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    public FixtureUser customer(String email) {
        return createUser(email, PASSWORD, Role.CUSTOMER, AccountStatus.ACTIVE);
    }

    public FixtureUser admin(String email) {
        return createUser(email, PASSWORD, Role.ADMIN, AccountStatus.ACTIVE);
    }

    /** A disabled customer account, with the normal fixture password. */
    public FixtureUser disabled(String email) {
        return createUser(email, PASSWORD, Role.CUSTOMER, AccountStatus.DISABLED);
    }

    public FixtureUser createUser(String email, String password, Role role, AccountStatus status) {
        String normalizedEmail = emailNormalizer.normalize(email);
        String hash = hashCache.computeIfAbsent(password, passwordEncoder::encode);
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (email, password_hash, role, status) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, normalizedEmail, hash, role.name(), status.name());
        return new FixtureUser(id, normalizedEmail, password, role, status);
    }

    /** Creates a session that starts now (test clock) and lasts {@code auth.session.ttl}; returns the raw token. */
    public String createSession(FixtureUser user) {
        Instant createdAt = clock.instant();
        return createSession(user, createdAt, createdAt.plus(authProperties.session().ttl()));
    }

    /** Creates a session with explicit times; returns the raw token. */
    public String createSession(FixtureUser user, Instant createdAt, Instant expiresAt) {
        String token = sessionTokenService.generateToken();
        jdbcTemplate.update(
                "INSERT INTO auth_sessions (id, user_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), user.id(), sessionTokenService.hash(token), utc(createdAt), utc(expiresAt));
        return token;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ainative.ecommerce.support.AuthFixtures;
import com.ainative.ecommerce.support.AuthFixtures.FixtureUser;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

/**
 * Flyway migrations on a real PostgreSQL, and the constraints of data-model.md (tasks.md T022).
 * Each rejection is checked by its PostgreSQL SQLSTATE, so a test can't pass for the wrong
 * reason (for example a NOT NULL failure where a CHECK failure is expected).
 */
class MigrationConstraintsIT extends PostgresIntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String NOT_NULL_VIOLATION = "23502";
    private static final String INVALID_TEXT_REPRESENTATION = "22P02";

    private static final String HASH = "$2a$12$abcdefghijklmnopqrstuvABCDEFGHIJKLMNOPQRSTUVWXYZ01234";

    @Autowired
    private Flyway flyway;

    @Test
    void flywayAppliesV1ToV3Cleanly() {
        List<String> applied = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);
        List<Boolean> failed = jdbcTemplate.queryForList(
                "SELECT success FROM flyway_schema_history WHERE NOT success", Boolean.class);

        assertThat(applied).startsWith("1", "2", "3");
        assertThat(failed).isEmpty();
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    }

    // --- users ---

    @Test
    void acceptsAValidUserAndDefaultsStatusToActive() {
        insertUserWithDefaultStatus("valid@example.com", "CUSTOMER");

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM users WHERE email = 'valid@example.com'", String.class);
        assertThat(status).isEqualTo("ACTIVE");
    }

    @Test
    void rejectsADuplicateEmail() {
        insertUser("dup@example.com", "CUSTOMER", "ACTIVE");

        assertRejected(() -> insertUser("dup@example.com", "ADMIN", "ACTIVE"), UNIQUE_VIOLATION);
    }

    @Test
    void rejectsAnUppercaseEmail() {
        assertRejected(() -> insertUser("Mixed@Example.com", "CUSTOMER", "ACTIVE"), CHECK_VIOLATION);
    }

    @Test
    void rejectsAnEmailWithSurroundingSpaces() {
        assertRejected(() -> insertUser(" spaced@example.com ", "CUSTOMER", "ACTIVE"), CHECK_VIOLATION);
    }

    @Test
    void rejectsAnInvalidRole() {
        assertRejected(() -> insertUser("role@example.com", "SUPERUSER", "ACTIVE"), CHECK_VIOLATION);
    }

    @Test
    void rejectsAnInvalidStatus() {
        assertRejected(() -> insertUser("status@example.com", "CUSTOMER", "LOCKED"), CHECK_VIOLATION);
    }

    // --- auth_sessions ---

    @Test
    void acceptsAValidSession() {
        FixtureUser user = fixtures.customer("session@example.com");
        Instant now = clock.instant();

        insertSession(user.id(), "a".repeat(64), now, now.plus(8, ChronoUnit.HOURS));

        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM auth_sessions", Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void rejectsExpiryEqualToCreation() {
        FixtureUser user = fixtures.customer("equal@example.com");
        Instant now = clock.instant();

        assertRejected(() -> insertSession(user.id(), "b".repeat(64), now, now), CHECK_VIOLATION);
    }

    @Test
    void rejectsExpiryBeforeCreation() {
        FixtureUser user = fixtures.customer("before@example.com");
        Instant now = clock.instant();

        assertRejected(() -> insertSession(user.id(), "c".repeat(64), now, now.minusSeconds(1)), CHECK_VIOLATION);
    }

    @Test
    void rejectsADuplicateTokenHash() {
        FixtureUser user = fixtures.customer("token@example.com");
        Instant now = clock.instant();
        insertSession(user.id(), "d".repeat(64), now, now.plus(8, ChronoUnit.HOURS));

        assertRejected(() -> insertSession(user.id(), "d".repeat(64), now, now.plus(8, ChronoUnit.HOURS)),
                UNIQUE_VIOLATION);
    }

    @Test
    void rejectsAnOrphanUserId() {
        Instant now = clock.instant();

        assertRejected(() -> insertSession(999_999L, "e".repeat(64), now, now.plus(8, ChronoUnit.HOURS)),
                FOREIGN_KEY_VIOLATION);
    }

    @Test
    void fixtureSessionsStoreOnlyTheTokenHash() {
        FixtureUser user = fixtures.customer("hash-only@example.com");

        String token = fixtures.createSession(user);

        String stored = jdbcTemplate.queryForObject("SELECT token_hash FROM auth_sessions", String.class);
        assertThat(stored).hasSize(64).matches("[0-9a-f]{64}").isNotEqualTo(token);
        assertThat(user.password()).isEqualTo(AuthFixtures.PASSWORD);
    }

    // --- login_attempts (tasks.md T044) ---

    @Test
    void acceptsAFailureWithDefaultTimestampAndNoReset() {
        jdbcTemplate.update("INSERT INTO login_attempts (email, ip_address) VALUES (?, ?::inet)",
                "unregistered@example.com", "2001:db8::1");

        var row = jdbcTemplate.queryForMap("SELECT host(ip_address) AS ip, attempted_at, pair_reset_at FROM login_attempts");
        assertThat(row.get("ip")).isEqualTo("2001:db8::1");
        assertThat(row.get("attempted_at")).isNotNull();
        assertThat(row.get("pair_reset_at")).isNull();
    }

    @Test
    void acceptsAPairResetAtOrAfterTheAttempt() {
        Instant attemptedAt = clock.instant();

        insertAttempt("same@example.com", attemptedAt, attemptedAt);
        insertAttempt("later@example.com", attemptedAt, attemptedAt.plusSeconds(1));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM login_attempts", Integer.class)).isEqualTo(2);
    }

    @Test
    void rejectsAPairResetBeforeTheAttempt() {
        Instant attemptedAt = clock.instant();

        assertRejected(() -> insertAttempt("before@example.com", attemptedAt, attemptedAt.minusSeconds(1)),
                CHECK_VIOLATION);
    }

    @Test
    void rejectsAMissingEmailOrIp() {
        assertRejected(() -> jdbcTemplate.update("INSERT INTO login_attempts (ip_address) VALUES ('198.51.100.1'::inet)"),
                NOT_NULL_VIOLATION);
        assertRejected(() -> jdbcTemplate.update("INSERT INTO login_attempts (email) VALUES ('x@example.com')"),
                NOT_NULL_VIOLATION);
    }

    @Test
    void rejectsAnInvalidIpAddress() {
        assertRejected(() -> jdbcTemplate.update(
                "INSERT INTO login_attempts (email, ip_address) VALUES ('x@example.com', 'not-an-ip'::inet)"),
                INVALID_TEXT_REPRESENTATION);
    }

    @Test
    void loginAttemptsHasTheThreeIndexesOfTheDataModel() {
        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'login_attempts' AND indexname <> 'pk_login_attempts'",
                String.class);

        assertThat(indexes).hasSize(3).anySatisfy(def -> assertThat(def).endsWith("(email, ip_address, attempted_at)"))
                .anySatisfy(def -> assertThat(def).endsWith("(ip_address, attempted_at)"))
                .anySatisfy(def -> assertThat(def).endsWith("(attempted_at)"));
    }

    // --- helpers ---

    private void insertAttempt(String email, Instant attemptedAt, Instant pairResetAt) {
        jdbcTemplate.update(
                "INSERT INTO login_attempts (email, ip_address, attempted_at, pair_reset_at) VALUES (?, ?::inet, ?, ?)",
                email, "198.51.100.1", utc(attemptedAt), utc(pairResetAt));
    }

    private void insertUser(String email, String role, String status) {
        jdbcTemplate.update("INSERT INTO users (email, password_hash, role, status) VALUES (?, ?, ?, ?)",
                email, HASH, role, status);
    }

    private void insertUserWithDefaultStatus(String email, String role) {
        jdbcTemplate.update("INSERT INTO users (email, password_hash, role) VALUES (?, ?, ?)", email, HASH, role);
    }

    private void insertSession(long userId, String tokenHash, Instant createdAt, Instant expiresAt) {
        jdbcTemplate.update(
                "INSERT INTO auth_sessions (id, user_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), userId, tokenHash, utc(createdAt), utc(expiresAt));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static void assertRejected(ThrowingCallable insert, String expectedSqlState) {
        assertThatThrownBy(insert)
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlStateOf(e)).isEqualTo(expectedSqlState));
    }

    private static String sqlStateOf(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}

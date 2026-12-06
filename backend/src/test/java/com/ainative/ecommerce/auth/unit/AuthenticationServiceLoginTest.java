package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ainative.ecommerce.auth.api.Role;
import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.application.AuthenticationService.LoginResult;
import com.ainative.ecommerce.auth.application.AuthenticationServiceImpl;
import com.ainative.ecommerce.auth.application.EmailNormalizer;
import com.ainative.ecommerce.auth.application.InvalidCredentialsException;
import com.ainative.ecommerce.auth.application.SessionTokenService;
import com.ainative.ecommerce.auth.domain.AccountStatus;
import com.ainative.ecommerce.auth.domain.AuthSession;
import com.ainative.ecommerce.auth.domain.User;
import com.ainative.ecommerce.auth.infrastructure.AuthSessionRepository;
import com.ainative.ecommerce.auth.infrastructure.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Login in {@code AuthenticationServiceImpl} (plan.md → Request Flows → Login, steps 2 and 4–7;
 * research.md R4, R6; tasks.md T024).
 *
 * <p>Every failure path must run exactly one {@code PasswordEncoder.matches} call, so all
 * failures cost the same BCrypt work and take similar time (NFR-003).
 *
 * <p>The password is verified outside any transaction; only the session insert runs in one
 * short transaction (plan.md → Request Flows → Login, steps 5 and 7; Phase 3 review, 2026-12-06).
 */
class AuthenticationServiceLoginTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final String DUMMY_HASH = "$2a$12$dummy-hash-for-unknown-emails";
    private static final String USER_HASH = "$2a$12$stored-hash-of-the-real-password";
    private static final String PASSWORD = "correct horse battery staple";
    private static final String IP = "198.51.100.7";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final AuthSessionRepository sessionRepository = mock(AuthSessionRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final SessionTokenService tokenService = new SessionTokenService();
    private final AuthProperties properties = new AuthProperties(
            new AuthProperties.Session(Duration.ofHours(8)),
            new AuthProperties.Password(12),
            new AuthProperties.RateLimit(5, 5, Duration.ofMinutes(15), Duration.ofHours(24), Duration.ofHours(1)),
            List.of());

    private final RecordingTransactions transactions = new RecordingTransactions();

    private AuthenticationServiceImpl service;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(anyString())).thenReturn(DUMMY_HASH);
        when(sessionRepository.save(any(AuthSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service = new AuthenticationServiceImpl(userRepository, sessionRepository, passwordEncoder,
                new EmailNormalizer(), tokenService, properties, Clock.fixed(NOW, ZoneOffset.UTC), transactions);
    }

    // --- success ---

    @ParameterizedTest
    @EnumSource(Role.class)
    void succeedsForEachRole(Role role) {
        User user = user(42L, "jane@shop.com", role, AccountStatus.ACTIVE);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        LoginResult result = service.login("jane@shop.com", PASSWORD, IP);

        assertThat(result.role()).isEqualTo(role);
        assertThat(result.token()).hasSize(43);
        assertThat(result.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(8)));
        verify(passwordEncoder, times(1)).matches(PASSWORD, USER_HASH);
        assertThat(user.getId()).isEqualTo(42L);
    }

    @Test
    void successPersistsASessionExpiringEightHoursLater() {
        User user = user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        LoginResult result = service.login("jane@shop.com", PASSWORD, IP);

        ArgumentCaptor<AuthSession> saved = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessionRepository, times(1)).save(saved.capture());
        AuthSession session = saved.getValue();
        assertThat(session.getUser()).isSameAs(user);
        assertThat(session.getCreatedAt()).isEqualTo(NOW);
        assertThat(session.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(8)));
        assertThat(session.getExpiresAt()).isEqualTo(result.expiresAt());
        assertThat(session.getRevokedAt()).isNull();
        assertThat(session.getId()).isNotNull();
        // Only the hash is stored, never the raw token.
        assertThat(session.getTokenHash()).isEqualTo(tokenService.hash(result.token())).isNotEqualTo(result.token());
    }

    @Test
    void looksUpTheNormalizedEmail() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        service.login("  Jane@Shop.COM ", PASSWORD, IP);

        verify(userRepository).findByEmail("jane@shop.com");
    }

    @Test
    void aPasswordOfExactly72BytesIsCheckedAgainstTheStoredHash() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        String password72 = "p".repeat(72);
        when(passwordEncoder.matches(password72, USER_HASH)).thenReturn(true);

        LoginResult result = service.login("jane@shop.com", password72, IP);

        assertThat(result.token()).isNotBlank();
        verify(passwordEncoder, times(1)).matches(password72, USER_HASH);
    }

    @Test
    void theDummyHashIsComputedOnceAtStartup() {
        verify(passwordEncoder, times(1)).encode(anyString());

        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login("a@shop.com", PASSWORD, IP));
        assertThatThrownBy(() -> service.login("b@shop.com", PASSWORD, IP));

        verify(passwordEncoder, times(1)).encode(anyString());
    }

    // --- transaction scope ---

    @Test
    void thePasswordIsVerifiedOutsideAnyTransactionAndTheSessionInsertInsideOne() {
        User user = user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(userRepository.findByEmail("jane@shop.com")).thenAnswer(invocation -> {
            transactions.record("findByEmail");
            return Optional.of(user);
        });
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenAnswer(invocation -> {
            transactions.record("matches");
            return true;
        });
        when(sessionRepository.save(any(AuthSession.class))).thenAnswer(invocation -> {
            transactions.record("save");
            return invocation.getArgument(0);
        });

        service.login("jane@shop.com", PASSWORD, IP);

        assertThat(transactions.events).containsExactly(
                "findByEmail (no transaction)",
                "matches (no transaction)",
                "begin",
                "save (in transaction)",
                "end");
        assertThat(transactions.started).isEqualTo(1);
    }

    // --- failure paths: generic exception, exactly one matches call, no session ---

    @Test
    void unknownEmailIsCheckedAgainstTheDummyHash() {
        when(userRepository.findByEmail("ghost@shop.com")).thenReturn(Optional.empty());

        assertGenericFailure(() -> service.login("ghost@shop.com", PASSWORD, IP));

        verify(passwordEncoder, times(1)).matches(PASSWORD, DUMMY_HASH);
        verifyExactlyOneMatch();
    }

    @Test
    void wrongPasswordFails() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches("wrong", USER_HASH)).thenReturn(false);

        assertGenericFailure(() -> service.login("jane@shop.com", "wrong", IP));

        verify(passwordEncoder, times(1)).matches("wrong", USER_HASH);
        verifyExactlyOneMatch();
    }

    @Test
    void disabledAccountWithTheCorrectPasswordFails() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.DISABLED);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        assertGenericFailure(() -> service.login("jane@shop.com", PASSWORD, IP));

        verifyExactlyOneMatch();
    }

    @Test
    void disabledAccountWithAWrongPasswordFails() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.DISABLED);
        when(passwordEncoder.matches("wrong", USER_HASH)).thenReturn(false);

        assertGenericFailure(() -> service.login("jane@shop.com", "wrong", IP));

        verifyExactlyOneMatch();
    }

    @Test
    void allWhitespacePasswordIsPassedUnchangedAndFails() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches("   ", USER_HASH)).thenReturn(false);

        assertGenericFailure(() -> service.login("jane@shop.com", "   ", IP));

        // Never trimmed: the exact supplied value reaches the encoder.
        verify(passwordEncoder, times(1)).matches("   ", USER_HASH);
        verifyExactlyOneMatch();
    }

    @Test
    void passwordOver72Utf8BytesFailsAfterOneDummyComparison() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        // 37 characters but 74 UTF-8 bytes: the limit is in bytes, not characters.
        String overLength = "é".repeat(37);
        assertThat(overLength.getBytes(StandardCharsets.UTF_8)).hasSize(74);
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        assertGenericFailure(() -> service.login("jane@shop.com", overLength, IP));

        verify(passwordEncoder, times(1)).matches(anyString(), eq(DUMMY_HASH));
        verify(passwordEncoder, never()).matches(anyString(), eq(USER_HASH));
        verifyExactlyOneMatch();
    }

    // --- helpers ---

    private User user(long id, String email, Role role, AccountStatus status) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(email);
        when(user.getPasswordHash()).thenReturn(USER_HASH);
        when(user.getRole()).thenReturn(role);
        when(user.getStatus()).thenReturn(status);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        return user;
    }

    private void assertGenericFailure(org.assertj.core.api.ThrowableAssert.ThrowingCallable login) {
        assertThatThrownBy(login)
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password.");
        verify(sessionRepository, never()).save(any());
        assertThat(transactions.started).as("a failed login opens no transaction").isZero();
    }

    private void verifyExactlyOneMatch() {
        verify(passwordEncoder, times(1)).matches(anyString(), anyString());
    }

    /** Runs callbacks directly, recording when a transaction is open. */
    private static final class RecordingTransactions implements TransactionOperations {

        private final List<String> events = new ArrayList<>();
        private boolean active;
        private int started;

        void record(String event) {
            events.add(event + (active ? " (in transaction)" : " (no transaction)"));
        }

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            started++;
            active = true;
            events.add("begin");
            try {
                return action.doInTransaction(new SimpleTransactionStatus());
            } finally {
                active = false;
                events.add("end");
            }
        }
    }
}

package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ainative.ecommerce.auth.api.Role;
import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.api.AuthenticationService.LoginResult;
import com.ainative.ecommerce.auth.application.AuthenticationServiceImpl;
import com.ainative.ecommerce.auth.application.EmailNormalizer;
import com.ainative.ecommerce.auth.application.InvalidCredentialsException;
import com.ainative.ecommerce.auth.application.LoginRateLimiter;
import com.ainative.ecommerce.auth.application.SessionTokenService;
import com.ainative.ecommerce.auth.application.TooManyAttemptsException;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Login in {@code AuthenticationServiceImpl} (plan.md → Request Flows → Login, steps 2–7;
 * research.md R4, R6, R7; tasks.md T024, T049).
 *
 * <p>Every failure path must run exactly one {@code PasswordEncoder.matches} call, so all
 * failures cost the same BCrypt work and take similar time (NFR-003).
 *
 * <p>The password is verified outside any transaction; only the session insert runs in one
 * short transaction (plan.md → Request Flows → Login, steps 5 and 7; Phase 3 review, 2026-12-06).
 *
 * <p>Rate limiting (US3): the limits are checked before the user lookup; every counted failure
 * is recorded; a success resets the email + IP pair in the session transaction.
 */
@ExtendWith(OutputCaptureExtension.class)
class AuthenticationServiceLoginTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final String DUMMY_HASH = "$2a$12$dummy-hash-for-unknown-emails";
    private static final String USER_HASH = "$2a$12$stored-hash-of-the-real-password";
    private static final String PASSWORD = "correct horse battery staple";
    private static final String IP = "198.51.100.7";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final AuthSessionRepository sessionRepository = mock(AuthSessionRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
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
                new EmailNormalizer(), tokenService, properties, Clock.fixed(NOW, ZoneOffset.UTC), transactions,
                rateLimiter);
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
        doAnswer(invocation -> {
            transactions.record("checkAllowed");
            return null;
        }).when(rateLimiter).checkAllowed("jane@shop.com", IP);
        doAnswer(invocation -> {
            transactions.record("resetPair");
            return null;
        }).when(rateLimiter).resetPair("jane@shop.com", IP);

        service.login("jane@shop.com", PASSWORD, IP);

        assertThat(transactions.events).containsExactly(
                "checkAllowed (no transaction)",
                "findByEmail (no transaction)",
                "matches (no transaction)",
                "begin",
                "save (in transaction)",
                "resetPair (in transaction)",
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

    // --- rate limiting (US3) ---

    @Test
    void theLimitsAreCheckedWithTheNormalizedEmailBeforeTheUserLookup() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        service.login("  Jane@Shop.COM ", PASSWORD, IP);

        InOrder order = inOrder(rateLimiter, userRepository, passwordEncoder);
        order.verify(rateLimiter).checkAllowed("jane@shop.com", IP);
        order.verify(userRepository).findByEmail("jane@shop.com");
        order.verify(passwordEncoder).matches(PASSWORD, USER_HASH);
    }

    @Test
    void aRateLimitedAttemptChecksNothingAndRecordsNothing(CapturedOutput output) {
        doThrow(new TooManyAttemptsException()).when(rateLimiter).checkAllowed("jane@shop.com", IP);

        assertThatThrownBy(() -> service.login("Jane@shop.com", PASSWORD, IP))
                .isInstanceOf(TooManyAttemptsException.class);

        verify(userRepository, never()).findByEmail(anyString());
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(rateLimiter, never()).recordFailure(anyString(), anyString());
        verify(rateLimiter, never()).resetPair(anyString(), anyString());
        verify(sessionRepository, never()).save(any());
        assertThat(transactions.started).isZero();
        assertThat(output).contains("outcome=RATE_LIMITED").contains("clientIp=" + IP)
                .doesNotContain("jane@shop.com").doesNotContain("Jane@shop.com").doesNotContain(PASSWORD);
    }

    @Test
    void aSuccessResetsThePairAndRecordsNoFailure() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.ACTIVE);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        service.login(" JANE@shop.com", PASSWORD, IP);

        verify(rateLimiter, times(1)).resetPair("jane@shop.com", IP);
        verify(rateLimiter, never()).recordFailure(anyString(), anyString());
    }

    @Test
    void anUnknownEmailIsRecordedLikeARegisteredOne() {
        when(userRepository.findByEmail("ghost@shop.com")).thenReturn(Optional.empty());

        assertGenericFailure(() -> service.login(" Ghost@Shop.com ", PASSWORD, IP));

        verify(rateLimiter, times(1)).recordFailure("ghost@shop.com", IP);
    }

    @Test
    void aDisabledAccountWithTheCorrectPasswordIsRecordedAsAFailure() {
        user(42L, "jane@shop.com", Role.CUSTOMER, AccountStatus.DISABLED);
        when(passwordEncoder.matches(PASSWORD, USER_HASH)).thenReturn(true);

        assertGenericFailure(() -> service.login("jane@shop.com", PASSWORD, IP));

        verify(rateLimiter, times(1)).recordFailure("jane@shop.com", IP);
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
        // The failure record has its own REQUIRES_NEW transaction inside LoginRateLimiter; the
        // service itself opens no transaction on a failure.
        assertThat(transactions.started).as("a failed login opens no session transaction").isZero();
        verify(rateLimiter, times(1)).recordFailure(anyString(), eq(IP));
        verify(rateLimiter, never()).resetPair(anyString(), anyString());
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

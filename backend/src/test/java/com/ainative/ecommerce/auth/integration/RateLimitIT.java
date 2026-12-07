package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.support.AuthFixtures;
import com.ainative.ecommerce.support.AuthFixtures.FixtureUser;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Login rate limiting through the full filter chain and a real PostgreSQL (FR-006; research.md
 * R7, R8; quickstart.md A9–A13c, A17; tasks.md T042).
 *
 * <p>The client IP is set with MockMvc's {@code remoteAddr}. {@code 10.0.0.0/8} is configured as
 * a trusted proxy range for the trusted-proxy scenarios (A13c); every other address is untrusted.
 */
@TestPropertySource(properties = "auth.trusted-proxies=10.0.0.0/8")
class RateLimitIT extends PostgresIntegrationTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private static final String IP_X = "198.51.100.10";
    private static final String IP_Y = "198.51.100.20";
    private static final String TRUSTED_PROXY = "10.0.0.5";

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void fixTheClock() {
        clock.setInstant(NOW);
    }

    // --- A9: email + IP limit ---

    @Test
    void a9SixthAttemptForTheSameEmailAndIpIsRejectedEvenWithTheCorrectPassword() throws Exception {
        FixtureUser jane = fixtures.customer("jane@shop.com");
        List<String> emailForms = List.of("jane@shop.com", "Jane@Shop.com", " JANE@SHOP.COM ", "jAnE@shop.com",
                "jane@SHOP.com");

        for (String email : emailForms) {
            login(email, "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }

        assertTooManyAttempts(login("jane@shop.com", AuthFixtures.PASSWORD, IP_X));
        assertThat(sessionCount()).isZero();
        assertThat(statusOf(jane)).isEqualTo("ACTIVE");
        // All five mixed-case forms were recorded under the normalized email.
        assertThat(attemptCount("jane@shop.com", IP_X)).isEqualTo(5);
    }

    // --- A10: per-IP limit ---

    @Test
    void a10SixthAttemptFromTheSameIpIsRejectedWhateverTheEmail() throws Exception {
        fixtures.customer("jane@shop.com");

        for (int i = 1; i <= 5; i++) {
            login("user" + i + "@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }

        assertTooManyAttempts(login("jane@shop.com", AuthFixtures.PASSWORD, IP_X));
        assertThat(sessionCount()).isZero();
        // Another IP is not affected.
        login("jane@shop.com", AuthFixtures.PASSWORD, IP_Y).andExpect(status().isOk());
    }

    // --- A11: registered and unknown emails are limited identically ---

    @Test
    void a11RateLimitDoesNotRevealWhetherAnEmailIsRegistered() throws Exception {
        fixtures.customer("jane@shop.com");

        for (int i = 0; i < 5; i++) {
            login("jane@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
            login("ghost@shop.com", "wrong-password", IP_Y).andExpect(status().isUnauthorized());
        }
        MockHttpServletResponse registered = assertTooManyAttempts(login("jane@shop.com", "wrong-password", IP_X));
        MockHttpServletResponse unknown = assertTooManyAttempts(login("ghost@shop.com", "wrong-password", IP_Y));

        assertThat(unknown.getContentAsByteArray()).isEqualTo(registered.getContentAsByteArray());
        assertThat(headersWithoutRequestId(unknown)).isEqualTo(headersWithoutRequestId(registered));

        List<Map<String, Object>> registeredRows = attemptRows("jane@shop.com");
        List<Map<String, Object>> unknownRows = attemptRows("ghost@shop.com");
        assertThat(registeredRows).hasSize(5);
        assertThat(unknownRows).hasSize(5);
        for (int i = 0; i < 5; i++) {
            assertThat(registeredRows.get(i).get("ip")).isEqualTo(IP_X);
            assertThat(unknownRows.get(i).get("ip")).isEqualTo(IP_Y);
            assertThat(registeredRows.get(i).get("pair_reset_at")).isNull();
            assertThat(unknownRows.get(i).get("pair_reset_at")).isNull();
            assertThat(instant(registeredRows.get(i).get("attempted_at"))).isEqualTo(NOW);
            assertThat(instant(unknownRows.get(i).get("attempted_at"))).isEqualTo(NOW);
        }
    }

    // --- A12: disabled-account attempts count ---

    @Test
    void a12CorrectPasswordAttemptsOnADisabledAccountCountAsFailures() throws Exception {
        FixtureUser disabled = fixtures.disabled("disabled@shop.com");

        for (int i = 0; i < 5; i++) {
            login("disabled@shop.com", AuthFixtures.PASSWORD, IP_X).andExpect(status().isUnauthorized());
        }

        assertTooManyAttempts(login("disabled@shop.com", AuthFixtures.PASSWORD, IP_X));
        assertThat(attemptCount("disabled@shop.com", IP_X)).isEqualTo(5);
        assertThat(statusOf(disabled)).isEqualTo("DISABLED");
    }

    // --- A13: window expiry ---

    @Test
    void a13AttemptsAreCheckedNormallyOnceTheFifteenMinuteWindowHasPassed() throws Exception {
        fixtures.customer("jane@shop.com");
        for (int i = 0; i < 5; i++) {
            login("jane@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }

        // One microsecond before the window ends, the failures still count.
        clock.setInstant(NOW.plus(WINDOW).minusNanos(1_000));
        assertTooManyAttempts(login("jane@shop.com", AuthFixtures.PASSWORD, IP_X));

        // Exactly 15 minutes later they have left the window.
        clock.setInstant(NOW.plus(WINDOW));
        login("jane@shop.com", AuthFixtures.PASSWORD, IP_X).andExpect(status().isOk());
    }

    @Test
    void rateLimitedAttemptsAreNotRecordedSoTheyDoNotExtendTheBlock() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("jane@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }
        for (int i = 0; i < 3; i++) {
            assertTooManyAttempts(login("jane@shop.com", "wrong-password", IP_X));
        }

        assertThat(attemptCount("jane@shop.com", IP_X)).isEqualTo(5);
    }

    // --- A13a: no targeted lockout ---

    @Test
    void a13aFailuresFromOneIpDoNotBlockTheSameEmailFromAnotherIp() throws Exception {
        fixtures.customer("jane@shop.com");
        for (int i = 0; i < 5; i++) {
            login("jane@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }

        login("jane@shop.com", AuthFixtures.PASSWORD, IP_Y).andExpect(status().isOk());
        assertTooManyAttempts(login("jane@shop.com", AuthFixtures.PASSWORD, IP_X));
    }

    // --- A13b: success resets only the email + IP pair ---

    @Test
    void a13bSuccessResetsThePairButNotThePerIpCount() throws Exception {
        fixtures.customer("jane@shop.com");
        // Another pair from IP Y for the same email, which the reset must leave alone.
        login("jane@shop.com", "wrong-password", IP_Y).andExpect(status().isUnauthorized());
        for (int i = 0; i < 4; i++) {
            login("jane@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        }

        clock.advance(Duration.ofSeconds(30));
        Instant successAt = clock.instant();
        login("jane@shop.com", AuthFixtures.PASSWORD, IP_X).andExpect(status().isOk());

        List<Map<String, Object>> pairX = jdbcTemplate.queryForList(
                "SELECT pair_reset_at FROM login_attempts WHERE email = ? AND host(ip_address) = ?",
                "jane@shop.com", IP_X);
        assertThat(pairX).hasSize(4)
                .allSatisfy(row -> assertThat(instant(row.get("pair_reset_at"))).isEqualTo(successAt));
        Object pairYReset = jdbcTemplate.queryForObject(
                "SELECT pair_reset_at FROM login_attempts WHERE host(ip_address) = ?", Object.class, IP_Y);
        assertThat(pairYReset).isNull();

        // The per-IP count for X is still 4: one more failure from X, with any email, blocks X.
        login("other@shop.com", "wrong-password", IP_X).andExpect(status().isUnauthorized());
        assertTooManyAttempts(login("jane@shop.com", AuthFixtures.PASSWORD, IP_X));
    }

    // --- A13c: client IP and trusted proxies ---

    @Test
    void a13cForwardedForIsIgnoredFromAnUntrustedRemoteAddress() throws Exception {
        perform(loginRequest("jane@shop.com", "wrong-password", "203.0.113.50")
                .header("X-Forwarded-For", "203.0.113.9"))
                .andExpect(status().isUnauthorized());

        assertThat(recordedIps()).containsExactly("203.0.113.50");
    }

    @Test
    void a13cForwardedForIsUsedFromATrustedProxy() throws Exception {
        perform(loginRequest("jane@shop.com", "wrong-password", TRUSTED_PROXY)
                .header("X-Forwarded-For", "203.0.113.9"))
                .andExpect(status().isUnauthorized());

        assertThat(recordedIps()).containsExactly("203.0.113.9");
    }

    @Test
    void a13cAForgedLeftMostEntryBeforeATrustedChainIsIgnored() throws Exception {
        perform(loginRequest("jane@shop.com", "wrong-password", TRUSTED_PROXY)
                .header("X-Forwarded-For", "198.51.100.66, 203.0.113.9, 10.0.0.7"))
                .andExpect(status().isUnauthorized());

        assertThat(recordedIps()).containsExactly("203.0.113.9");
    }

    @Test
    void a13cTheForwardedClientIsTheOneThatGetsLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            perform(loginRequest("user" + i + "@shop.com", "wrong-password", TRUSTED_PROXY)
                    .header("X-Forwarded-For", "203.0.113.9"))
                    .andExpect(status().isUnauthorized());
        }

        assertTooManyAttempts(perform(loginRequest("jane@shop.com", "wrong-password", TRUSTED_PROXY)
                .header("X-Forwarded-For", "203.0.113.9")));
        // Another client behind the same proxy is not limited.
        perform(loginRequest("jane@shop.com", "wrong-password", TRUSTED_PROXY)
                .header("X-Forwarded-For", "203.0.113.77"))
                .andExpect(status().isUnauthorized());
    }

    // --- A17: validation errors are not counted ---

    @Test
    void a17ValidationFailuresAreNotRecordedAndDoNotCount() throws Exception {
        fixtures.customer("jane@shop.com");

        for (int i = 0; i < 3; i++) {
            postJson("{\"password\": \"x\"}", IP_X).andExpect(status().isBadRequest());           // missing email
            login("not-an-email", "x", IP_X).andExpect(status().isBadRequest());                   // malformed email
            login("jane@shop.com", "", IP_X).andExpect(status().isBadRequest());                    // empty password
        }

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM login_attempts", Integer.class)).isZero();
        login("jane@shop.com", AuthFixtures.PASSWORD, IP_X).andExpect(status().isOk());
    }

    // --- helpers ---

    private ResultActions login(String email, String password, String ip) throws Exception {
        return perform(loginRequest(email, password, ip));
    }

    private MockHttpServletRequestBuilder loginRequest(String email, String password, String ip) throws Exception {
        return post(LOGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password)))
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                });
    }

    private ResultActions postJson(String body, String ip) throws Exception {
        return perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body).with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request);
    }

    /** The single generic body of contract response {@code TooManyAttempts}, with no Retry-After header. */
    private static MockHttpServletResponse assertTooManyAttempts(ResultActions result) throws Exception {
        return result
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.detail").value("Too many attempts. Please try again later."))
                .andExpect(jsonPath("$.instance").value(LOGIN))
                .andExpect(header().doesNotExist(HttpHeaders.RETRY_AFTER))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse();
    }

    private int sessionCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM auth_sessions", Integer.class);
    }

    private String statusOf(FixtureUser user) {
        return jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.id());
    }

    private int attemptCount(String email, String ip) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM login_attempts WHERE email = ? AND host(ip_address) = ?",
                Integer.class, email, ip);
    }

    private List<Map<String, Object>> attemptRows(String email) {
        return jdbcTemplate.queryForList(
                "SELECT host(ip_address) AS ip, attempted_at, pair_reset_at FROM login_attempts "
                        + "WHERE email = ? ORDER BY id", email);
    }

    private List<String> recordedIps() {
        return jdbcTemplate.queryForList("SELECT host(ip_address) FROM login_attempts ORDER BY id", String.class);
    }

    /** Every header except {@code X-Request-Id}, a fresh random UUID on every response. */
    private static Map<String, List<String>> headersWithoutRequestId(MockHttpServletResponse response) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (String name : response.getHeaderNames()) {
            if (!name.equalsIgnoreCase("X-Request-Id")) {
                headers.put(name, response.getHeaders(name));
            }
        }
        return headers;
    }

    private static Instant instant(Object timestamp) {
        if (timestamp instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        return ((java.sql.Timestamp) timestamp).toInstant();
    }
}

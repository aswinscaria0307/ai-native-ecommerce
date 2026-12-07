package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.auth.application.SessionTokenService;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code POST /api/v1/auth/login} through the full filter chain and a real PostgreSQL
 * (quickstart.md A1–A7a, A17; tasks.md T025).
 */
class LoginIT extends PostgresIntegrationTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SessionTokenService sessionTokenService;

    // --- A1, A2: valid logins ---

    @Test
    void a1CustomerLogsIn() throws Exception {
        clock.setInstant(NOW);
        fixtures.customer("jane@shop.com");

        login("jane@shop.com", AuthFixtures.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-06T18:00:00Z"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void a2AdminLogsIn() throws Exception {
        fixtures.admin("admin@shop.com");

        login("admin@shop.com", AuthFixtures.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void theDatabaseHoldsOnlyTheTokenHashAndAnEightHourExpiry() throws Exception {
        clock.setInstant(NOW);
        FixtureUser user = fixtures.customer("jane@shop.com");

        String body = login("jane@shop.com", AuthFixtures.PASSWORD)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).get("token").asText();

        assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]{43}");
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT user_id, token_hash, created_at, expires_at, revoked_at FROM auth_sessions");
        assertThat(row.get("user_id")).isEqualTo(user.id());
        assertThat(row.get("token_hash")).isEqualTo(sessionTokenService.hash(token));
        assertThat(instant(row.get("created_at"))).isEqualTo(NOW);
        assertThat(instant(row.get("expires_at"))).isEqualTo(NOW.plus(Duration.ofHours(8)));
        assertThat(row.get("revoked_at")).isNull();
        Integer rowsContainingRawToken = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM auth_sessions WHERE token_hash = ? OR id::text = ?",
                Integer.class, token, token);
        assertThat(rowsContainingRawToken).isZero();
    }

    // --- A3: email case and surrounding spaces (validation runs on the trimmed value) ---

    @Test
    void a3EmailWithSpacesAndMixedCaseLogsIntoTheNormalizedAccount() throws Exception {
        fixtures.customer("jane@shop.com");

        login(" Jane@Shop.com ", AuthFixtures.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void theLengthLimitAppliesToTheTrimmedEmail() throws Exception {
        // Exactly 254 characters once trimmed; 258 with the surrounding spaces.
        String email = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(57) + ".com";
        assertThat(email).hasSize(254);
        fixtures.customer(email);

        login("  " + email + "  ", AuthFixtures.PASSWORD).andExpect(status().isOk());
    }

    // --- A4–A7a: every failure is the same generic 401 ---

    @Test
    void a4ToA7aFailuresAreByteIdentical() throws Exception {
        fixtures.customer("jane@shop.com");
        fixtures.disabled("disabled@shop.com");

        // Six failures: each from its own IP, so the per-IP rate limit (US3, 5 per 15 minutes)
        // doesn't turn the sixth into a 429.
        MockHttpServletResponse wrongPassword = assertGeneric401(login("jane@shop.com", "wrong-password", "198.51.100.1"));
        List<MockHttpServletResponse> others = List.of(
                assertGeneric401(login("ghost@shop.com", AuthFixtures.PASSWORD, "198.51.100.2")),    // A5 unknown email
                assertGeneric401(login("disabled@shop.com", AuthFixtures.PASSWORD, "198.51.100.3")), // A6 disabled, correct
                assertGeneric401(login("disabled@shop.com", "wrong-password", "198.51.100.4")),      // A7 disabled, wrong
                assertGeneric401(login("jane@shop.com", "   ", "198.51.100.5")),                     // A7a all whitespace
                assertGeneric401(login("jane@shop.com", "é".repeat(37), "198.51.100.6")));           // over 72 UTF-8 bytes

        for (MockHttpServletResponse other : others) {
            assertThat(other.getContentAsByteArray()).isEqualTo(wrongPassword.getContentAsByteArray());
            assertThat(headersWithoutRequestId(other)).isEqualTo(headersWithoutRequestId(wrongPassword));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM auth_sessions", Integer.class)).isZero();
    }

    @Test
    void a7aAllWhitespacePasswordIs401Not400() throws Exception {
        fixtures.customer("jane@shop.com");

        assertGeneric401(login("jane@shop.com", "   "));
    }

    // --- A17: validation errors are 400 with errors[] ---

    @Test
    void a17MissingEmail() throws Exception {
        postJson("{\"password\": \"x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors[*].field", hasItem("email")));
    }

    @Test
    void a17MalformedEmail() throws Exception {
        login("not-an-email", "x")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("email")));
    }

    @Test
    void a17BlankEmailAfterTrimming() throws Exception {
        login("   ", "x")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("email")));
    }

    @Test
    void a17EmptyPassword() throws Exception {
        login("jane@shop.com", "")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("password")))
                .andExpect(jsonPath("$.errors.length()").value(1));
    }

    @Test
    void a17MissingPassword() throws Exception {
        postJson("{\"email\": \"jane@shop.com\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("password")));
    }

    @Test
    void passwordOver256CharactersIsRejectedAtTheHttpLayer() throws Exception {
        login("jane@shop.com", "p".repeat(257))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("password")));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        postJson("{\"email\": ")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    // --- helpers ---

    private ResultActions login(String email, String password) throws Exception {
        return postJson(objectMapper.writeValueAsString(Map.of("email", email, "password", password)));
    }

    private ResultActions login(String email, String password, String remoteAddr) throws Exception {
        return mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password)))
                .with(request -> {
                    request.setRemoteAddr(remoteAddr);
                    return request;
                }));
    }

    private ResultActions postJson(String body) throws Exception {
        return mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static MockHttpServletResponse assertGeneric401(ResultActions result) throws Exception {
        return result
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Invalid email or password."))
                .andExpect(jsonPath("$.instance").value(LOGIN))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse();
    }

    /**
     * Every header except {@code X-Request-Id}, which is a fresh random UUID on every response
     * (plan.md Approval Record #9) and so carries no information about the failure.
     */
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

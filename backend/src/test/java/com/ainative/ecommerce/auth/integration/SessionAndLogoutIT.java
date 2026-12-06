package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.auth.api.Role;
import com.ainative.ecommerce.auth.api.AuthenticationService;
import com.ainative.ecommerce.auth.api.AuthenticatedUser;
import com.ainative.ecommerce.support.AuthFixtures;
import com.ainative.ecommerce.support.AuthFixtures.FixtureUser;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Bearer-token authentication and logout (quickstart.md A14–A16, A18–A20; tasks.md T033).
 * Sessions come from {@link AuthFixtures}, except where a test logs in through US1 on purpose.
 */
class SessionAndLogoutIT extends PostgresIntegrationTest {

    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private ObjectMapper objectMapper;

    // --- A14: logout, then the token is rejected ---

    @Test
    void a14LogoutReturns204AndTheTokenIsThenRejected() throws Exception {
        clock.setInstant(NOW);
        FixtureUser user = fixtures.customer("jane@shop.com");
        String token = fixtures.createSession(user);

        logout(token)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(revokedAt(token)).isEqualTo(NOW);
        assertUnauthenticated(logout(token));
        assertThat(authenticationService.authenticate(token)).isEmpty();
    }

    @Test
    void a14LogoutWorksWithATokenFromTheLoginEndpoint() throws Exception {
        fixtures.customer("jane@shop.com");
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("email", "jane@shop.com", "password", AuthFixtures.PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).get("token").asText();

        logout(token).andExpect(status().isNoContent());
        assertUnauthenticated(logout(token));
    }

    // --- A15: other sessions survive ---

    @Test
    void a15LogoutRevokesOnlyThePresentedSession() throws Exception {
        FixtureUser user = fixtures.customer("jane@shop.com");
        String first = fixtures.createSession(user);
        String second = fixtures.createSession(user);

        logout(first).andExpect(status().isNoContent());

        assertThat(revokedAt(first)).isNotNull();
        assertThat(revokedAt(second)).isNull();
        assertThat(authenticationService.authenticate(second)).isPresent();
        logout(second).andExpect(status().isNoContent());
    }

    // --- A16: missing, garbage or expired tokens ---

    @Test
    void a16MissingTokenIs401() throws Exception {
        assertUnauthenticated(mockMvc.perform(post(LOGOUT)));
    }

    @Test
    void a16GarbageTokenIs401() throws Exception {
        assertUnauthenticated(logout("garbage"));
        assertUnauthenticated(logout("q7Vb3mJx0f6sYc1Zt9wK2pLrN8eHdUa4oGiB5TyMvXQ"));
    }

    @Test
    void a16ExpiredTokenIs401() throws Exception {
        clock.setInstant(NOW);
        FixtureUser user = fixtures.customer("jane@shop.com");
        String token = fixtures.createSession(user, NOW.minus(Duration.ofHours(9)), NOW.minus(Duration.ofHours(1)));

        assertUnauthenticated(logout(token));
    }

    // --- A18: account disabled after login ---

    @Test
    void a18TokenOfAnAccountDisabledAfterLoginIs401() throws Exception {
        FixtureUser user = fixtures.customer("jane@shop.com");
        String token = fixtures.createSession(user);
        assertThat(authenticationService.authenticate(token)).isPresent();

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", user.id());

        assertUnauthenticated(logout(token));
        assertThat(authenticationService.authenticate(token)).isEmpty();
        // Rejected by the lookup itself; the session row needs no change.
        assertThat(revokedAt(token)).isNull();
    }

    // --- A19: 8-hour absolute expiry, using the test clock ---

    @Test
    void a19TokenIsRejectedEightHoursAfterIssue() throws Exception {
        clock.setInstant(NOW);
        FixtureUser user = fixtures.customer("jane@shop.com");
        String token = fixtures.createSession(user);

        clock.advance(Duration.ofHours(8).minusSeconds(1));
        assertThat(authenticationService.authenticate(token)).as("one second before expiry").isPresent();

        clock.advance(Duration.ofSeconds(1));
        assertThat(authenticationService.authenticate(token)).as("at expiry").isEmpty();
        assertUnauthenticated(logout(token));
    }

    // --- A20: the role comes from the token, through the session lookup ---

    @Test
    void a20AuthenticateReturnsTheRoleOfTheTokensAccount() {
        FixtureUser customer = fixtures.customer("jane@shop.com");
        FixtureUser admin = fixtures.admin("admin@shop.com");
        String customerToken = fixtures.createSession(customer);
        String adminToken = fixtures.createSession(admin);

        Optional<AuthenticatedUser> resolvedCustomer = authenticationService.authenticate(customerToken);
        Optional<AuthenticatedUser> resolvedAdmin = authenticationService.authenticate(adminToken);

        assertThat(resolvedCustomer).get().extracting(AuthenticatedUser::role).isEqualTo(Role.CUSTOMER);
        assertThat(resolvedCustomer).get().extracting(AuthenticatedUser::userId).isEqualTo(customer.id());
        assertThat(resolvedCustomer).get().extracting(AuthenticatedUser::sessionId).isEqualTo(sessionId(customerToken));
        assertThat(resolvedAdmin).get().extracting(AuthenticatedUser::role).isEqualTo(Role.ADMIN);
        assertThat(resolvedAdmin).get().extracting(AuthenticatedUser::userId).isEqualTo(admin.id());
    }

    @Test
    void authenticateRejectsBlankAndUnknownTokens() {
        assertThat(authenticationService.authenticate("")).isEmpty();
        assertThat(authenticationService.authenticate("not-a-token")).isEmpty();
    }

    // --- helpers ---

    private ResultActions logout(String token) throws Exception {
        return mockMvc.perform(post(LOGOUT).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static void assertUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Authentication required."));
    }

    private Instant revokedAt(String token) {
        OffsetDateTime revoked = jdbcTemplate.queryForObject(
                "SELECT revoked_at FROM auth_sessions WHERE token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
                OffsetDateTime.class, token);
        return revoked == null ? null : revoked.toInstant();
    }

    private UUID sessionId(String token) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM auth_sessions WHERE token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
                UUID.class, token);
    }
}

package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * With the application's default configuration ({@code AUTH_TRUSTED_PROXIES} unset, so
 * {@code auth.trusted-proxies} is empty), {@code X-Forwarded-For} is ignored and the failure is
 * recorded under the connection address (FR-006; research.md R8; Phase 5 review, 2026-12-07).
 *
 * <p>Unlike {@code RateLimitIT}, this class sets no trusted proxies.
 */
class TrustedProxyDefaultsIT extends PostgresIntegrationTest {

    @Autowired
    private AuthProperties authProperties;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void noTrustedProxiesAreConfiguredByDefault() {
        assertThat(authProperties.trustedProxies()).isEmpty();
    }

    @Test
    void forwardedForIsIgnoredAndTheConnectionAddressIsRecorded() throws Exception {
        // Private and loopback addresses are not trusted implicitly either.
        loginFrom("10.0.0.5", "203.0.113.9");
        loginFrom("127.0.0.1", "203.0.113.9, 10.0.0.7");
        loginFrom("198.51.100.10", "203.0.113.9");

        List<String> recorded = jdbcTemplate.queryForList(
                "SELECT host(ip_address) FROM login_attempts ORDER BY id", String.class);
        assertThat(recorded).containsExactly("10.0.0.5", "127.0.0.1", "198.51.100.10");
    }

    private void loginFrom(String remoteAddr, String forwardedFor) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("email", "jane@shop.com", "password", "wrong-password")))
                        .header("X-Forwarded-For", forwardedFor)
                        .with(request -> {
                            request.setRemoteAddr(remoteAddr);
                            return request;
                        }))
                .andExpect(status().isUnauthorized());
    }
}

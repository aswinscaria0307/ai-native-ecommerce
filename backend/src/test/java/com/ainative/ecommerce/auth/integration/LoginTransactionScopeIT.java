package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.support.AuthFixtures;
import com.ainative.ecommerce.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * In the real application wiring, the BCrypt check runs outside any transaction and holds no
 * database connection (plan.md → Request Flows → Login, step 5; Phase 3 review, 2026-12-06).
 *
 * <p>The application's {@link PasswordEncoder} is wrapped in a spy that records, at the moment
 * of each {@code matches} call, whether a transaction is active and how many pooled connections
 * are in use, then runs the real BCrypt check.
 */
class LoginTransactionScopeIT extends PostgresIntegrationTest {

    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Boolean> transactionActiveDuringMatches = new ArrayList<>();
    private final List<Integer> activeConnectionsDuringMatches = new ArrayList<>();

    @BeforeEach
    void recordStateDuringMatches() {
        HikariDataSource hikari = (HikariDataSource) dataSource;
        doAnswer(invocation -> {
            transactionActiveDuringMatches.add(TransactionSynchronizationManager.isActualTransactionActive());
            activeConnectionsDuringMatches.add(hikari.getHikariPoolMXBean().getActiveConnections());
            return invocation.callRealMethod();
        }).when(passwordEncoder).matches(anyString(), anyString());
    }

    @Test
    void successfulLoginChecksThePasswordOutsideATransaction() throws Exception {
        fixtures.customer("jane@shop.com");

        login("jane@shop.com", AuthFixtures.PASSWORD, status().isOk());

        assertNoTransactionOrConnectionDuringTheCheck();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM auth_sessions", Integer.class)).isEqualTo(1);
    }

    @Test
    void failedLoginsCheckThePasswordOutsideATransaction() throws Exception {
        fixtures.customer("jane@shop.com");
        fixtures.disabled("disabled@shop.com");

        login("jane@shop.com", "wrong-password", status().isUnauthorized());
        login("ghost@shop.com", AuthFixtures.PASSWORD, status().isUnauthorized());
        login("disabled@shop.com", AuthFixtures.PASSWORD, status().isUnauthorized());
        login("jane@shop.com", "é".repeat(37), status().isUnauthorized());

        assertThat(transactionActiveDuringMatches).hasSize(4);
        assertNoTransactionOrConnectionDuringTheCheck();
    }

    private void assertNoTransactionOrConnectionDuringTheCheck() {
        assertThat(transactionActiveDuringMatches).as("one BCrypt check per login").isNotEmpty()
                .as("no transaction is active during the BCrypt check").containsOnly(false);
        assertThat(activeConnectionsDuringMatches).as("no pooled connection is held during the BCrypt check")
                .containsOnly(0);
    }

    private void login(String email, String password, ResultMatcher expectedStatus) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(expectedStatus);
    }
}

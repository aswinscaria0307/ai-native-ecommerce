package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.support.PostgresIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code 401} responses produced by the Spring Security filter chain use RFC 9457 Problem Details
 * with {@code WWW-Authenticate: Bearer} (contract response {@code Unauthenticated}; tasks.md T019;
 * Phase 2 review, 2026-12-06). These requests never reach a controller: the authentication entry
 * point answers them.
 */
class UnauthenticatedAccessIT extends PostgresIntegrationTest {

    @Test
    void logoutWithoutTokenGets401ProblemDetail() throws Exception {
        assertUnauthenticatedProblem(post("/api/v1/auth/logout"), "/api/v1/auth/logout");
    }

    @Test
    void anyOtherApiPathWithoutTokenGets401ProblemDetail() throws Exception {
        assertUnauthenticatedProblem(get("/api/v1/orders"), "/api/v1/orders");
    }

    @Test
    void loginIsPublicOnlyForPost() throws Exception {
        assertUnauthenticatedProblem(get("/api/v1/auth/login"), "/api/v1/auth/login");
    }

    @Test
    void theBodyIsTheSameWhateverTheCredentialsLookLike() throws Exception {
        String noHeader = assertUnauthenticatedProblem(post("/api/v1/auth/logout"), "/api/v1/auth/logout");
        String bearer = assertUnauthenticatedProblem(
                post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"),
                "/api/v1/auth/logout");
        String basic = assertUnauthenticatedProblem(
                post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"),
                "/api/v1/auth/logout");

        assertThat(bearer).isEqualTo(noHeader);
        assertThat(basic).isEqualTo(noHeader);
    }

    @Test
    void theResponseCarriesAServerGeneratedRequestId() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/logout").header("X-Request-Id", "client-value"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        String requestId = result.getResponse().getHeader("X-Request-Id");
        assertThat(requestId).isNotEqualTo("client-value");
        assertThat(UUID.fromString(requestId).toString()).isEqualTo(requestId);
    }

    /** Asserts the contract's {@code Unauthenticated} response and returns the body. */
    private String assertUnauthenticatedProblem(MockHttpServletRequestBuilder request, String path) throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Authentication required."))
                .andExpect(jsonPath("$.instance").value(path))
                .andReturn().getResponse().getContentAsString()
                .replace(path, "<path>");
    }
}

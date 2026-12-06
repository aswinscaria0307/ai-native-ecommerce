package com.ainative.ecommerce.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ainative.ecommerce.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The generated OpenAPI document declares {@code POST /api/v1/auth/logout} as in
 * {@code specs/001-user-authentication/contracts/auth-api.yaml} (tasks.md T034).
 */
class LogoutContractIT extends PostgresIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode api;
    private JsonNode logout;

    @BeforeEach
    void loadApiDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        api = objectMapper.readTree(body);
        logout = api.path("paths").path("/api/v1/auth/logout").path("post");
    }

    @Test
    void declaresTheLogoutOperation() {
        assertThat(logout.isMissingNode()).as("POST /api/v1/auth/logout is declared").isFalse();
        assertThat(logout.path("operationId").asText()).isEqualTo("logout");
        assertThat(texts(logout.path("tags"))).contains("Authentication");
    }

    @Test
    void requiresBearerAuth() {
        JsonNode security = logout.path("security");
        assertThat(security.size()).as("one security requirement").isEqualTo(1);
        assertThat(security.get(0).has("bearerAuth")).isTrue();

        JsonNode scheme = api.path("components").path("securitySchemes").path("bearerAuth");
        assertThat(scheme.path("type").asText()).isEqualTo("http");
        assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
    }

    @Test
    void takesNoRequestBodyOrParameters() {
        // The principal comes from the token; it must not leak into the documented inputs.
        assertThat(logout.has("requestBody")).isFalse();
        assertThat(logout.path("parameters").size()).isZero();
    }

    @Test
    void declares204WithNoContent() {
        JsonNode noContent = logout.path("responses").path("204");
        assertThat(noContent.isMissingNode()).as("204 declared").isFalse();
        assertThat(noContent.has("content")).as("204 has no body").isFalse();
    }

    @Test
    void declares401ProblemDetailWithWwwAuthenticate() {
        JsonNode unauthorized = logout.path("responses").path("401");
        assertThat(unauthorized.isMissingNode()).as("401 declared").isFalse();
        String ref = unauthorized.path("content").path("application/problem+json").path("schema").path("$ref").asText();
        assertThat(ref).endsWith("/ProblemDetail");
        assertThat(unauthorized.path("headers").has("WWW-Authenticate")).isTrue();
    }

    @Test
    void declaresOnlyTheContractResponses() {
        List<String> codes = new ArrayList<>();
        logout.path("responses").fieldNames().forEachRemaining(codes::add);
        assertThat(codes).containsExactlyInAnyOrder("204", "401");
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }
}

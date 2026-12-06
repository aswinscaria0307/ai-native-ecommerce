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
 * The generated OpenAPI document declares {@code POST /api/v1/auth/login} as in
 * {@code specs/001-user-authentication/contracts/auth-api.yaml} (tasks.md T026).
 */
class LoginContractIT extends PostgresIntegrationTest {

    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode api;
    private JsonNode login;

    @BeforeEach
    void loadApiDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        api = objectMapper.readTree(body);
        login = api.path("paths").path("/api/v1/auth/login").path("post");
    }

    @Test
    void declaresThePublicLoginOperation() {
        assertThat(login.isMissingNode()).as("POST /api/v1/auth/login is declared").isFalse();
        assertThat(login.path("operationId").asText()).isEqualTo("login");
        assertThat(texts(login.path("tags"))).contains("Authentication");
        assertThat(login.path("security").isArray()).as("security is declared").isTrue();
        assertThat(login.path("security")).as("security: [] (public endpoint)").isEmpty();
    }

    @Test
    void requestBodyIsARequiredLoginRequest() {
        JsonNode requestBody = login.path("requestBody");
        assertThat(requestBody.path("required").asBoolean()).isTrue();
        assertThat(ref(requestBody.path("content").path("application/json").path("schema")))
                .isEqualTo("LoginRequest");
    }

    @Test
    void loginRequestSchemaMatchesTheContract() {
        JsonNode schema = schema("LoginRequest");
        assertThat(texts(schema.path("required"))).containsExactlyInAnyOrder("email", "password");

        JsonNode email = schema.path("properties").path("email");
        assertThat(email.path("type").asText()).isEqualTo("string");
        assertThat(email.has("format")).as("email has no format").isFalse();
        assertThat(email.has("maxLength")).as("email has no maxLength").isFalse();
        assertThat(email.path("description").asText()).contains("Surrounding spaces are allowed");

        JsonNode password = schema.path("properties").path("password");
        assertThat(password.path("type").asText()).isEqualTo("string");
        assertThat(password.path("format").asText()).isEqualTo("password");
        assertThat(password.path("minLength").asInt()).isEqualTo(1);
        assertThat(password.path("maxLength").asInt()).isEqualTo(256);
    }

    @Test
    void response200IsALoginResponseWithNoStore() {
        JsonNode ok = login.path("responses").path("200");
        assertThat(ok.isMissingNode()).as("200 declared").isFalse();
        assertThat(ref(ok.path("content").path("application/json").path("schema"))).isEqualTo("LoginResponse");
        assertThat(ok.path("headers").has("Cache-Control")).isTrue();
    }

    @Test
    void loginResponseSchemaMatchesTheContract() {
        JsonNode schema = schema("LoginResponse");
        assertThat(texts(schema.path("required")))
                .containsExactlyInAnyOrder("token", "tokenType", "expiresAt", "role");
        JsonNode properties = schema.path("properties");
        assertThat(properties.path("token").path("type").asText()).isEqualTo("string");
        assertThat(texts(properties.path("tokenType").path("enum"))).containsExactly("Bearer");
        assertThat(properties.path("expiresAt").path("type").asText()).isEqualTo("string");
        assertThat(properties.path("expiresAt").path("format").asText()).isEqualTo("date-time");
        assertThat(roleValues(properties.path("role"))).containsExactlyInAnyOrder("CUSTOMER", "ADMIN");
    }

    @Test
    void errorResponsesAreProblemDetails() {
        JsonNode responses = login.path("responses");
        assertThat(ref(responses.path("400").path("content").path(PROBLEM_JSON).path("schema")))
                .isEqualTo("ValidationProblemDetail");
        assertThat(ref(responses.path("401").path("content").path(PROBLEM_JSON).path("schema")))
                .isEqualTo("ProblemDetail");
        assertThat(ref(responses.path("429").path("content").path(PROBLEM_JSON).path("schema")))
                .isEqualTo("ProblemDetail");
    }

    @Test
    void problemDetailSchemasMatchTheContract() {
        JsonNode problem = schema("ProblemDetail");
        assertThat(texts(problem.path("required"))).containsExactlyInAnyOrder("type", "title", "status");
        assertThat(fieldNames(problem.path("properties")))
                .containsExactlyInAnyOrder("type", "title", "status", "detail", "instance");

        JsonNode validation = schema("ValidationProblemDetail");
        List<String> refs = new ArrayList<>();
        JsonNode errors = null;
        for (JsonNode part : validation.path("allOf")) {
            if (part.has("$ref")) {
                refs.add(ref(part));
            } else {
                assertThat(texts(part.path("required"))).contains("errors");
                errors = part.path("properties").path("errors");
            }
        }
        assertThat(refs).containsExactly("ProblemDetail");
        assertThat(errors).isNotNull();
        assertThat(errors.path("type").asText()).isEqualTo("array");
        assertThat(texts(errors.path("items").path("required"))).containsExactlyInAnyOrder("field", "message");
    }

    // --- helpers ---

    private JsonNode schema(String name) {
        JsonNode schema = api.path("components").path("schemas").path(name);
        assertThat(schema.isMissingNode()).as("schema %s is declared", name).isFalse();
        return schema;
    }

    /** The role may be inlined or a reference to a {@code Role} schema. */
    private List<String> roleValues(JsonNode role) {
        JsonNode resolved = role.has("$ref") ? schema(ref(role)) : role;
        return texts(resolved.path("enum"));
    }

    private static String ref(JsonNode schema) {
        String ref = schema.path("$ref").asText();
        return ref.substring(ref.lastIndexOf('/') + 1);
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    private static List<String> fieldNames(JsonNode object) {
        List<String> names = new ArrayList<>();
        object.fieldNames().forEachRemaining(names::add);
        return names;
    }
}

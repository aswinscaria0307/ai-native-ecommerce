package com.ainative.ecommerce.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.io.Serial;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The shared RFC 9457 handler (research.md R9; tasks.md T017), exercised through Spring MVC's
 * real request parsing and validation with a test-only controller.
 *
 * <p>Error details sent to clients must be generic: they never include parser messages,
 * exception messages, class names or request content (requirements NFR-008; Phase 2 review,
 * 2026-12-06).
 */
class GlobalExceptionHandlerTest {

    /** Appears in request bodies and exception messages; must never reach a response. */
    private static final String SENTINEL = "SENTINEL-7f3a9c";

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    // --- malformed or missing bodies: 400, generic detail, empty errors[] ---

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
        "{\"email\": \"" + SENTINEL + "\", \"password\": ",           // truncated JSON
        "{\"email\": \"" + SENTINEL + "\" \"password\": \"x\"}",       // missing comma
        "{\"email\": {\"" + SENTINEL + "\": true}}",                   // wrong type for a field
        "[\"" + SENTINEL + "\"]",                                      // array instead of object
        "not json at all " + SENTINEL,
    })
    void malformedBodyGivesGeneric400WithoutParserDetails(String body) throws Exception {
        String response = mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.UNREADABLE_BODY_DETAIL))
                .andExpect(jsonPath("$.instance").value("/test/body"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors", empty()))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetails(response);
    }

    @Test
    void missingBodyGivesGeneric400() throws Exception {
        String response = mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.UNREADABLE_BODY_DETAIL))
                .andExpect(jsonPath("$.errors", empty()))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetails(response);
    }

    // --- Bean Validation: 400 with errors[] of {field, message} ---

    @Test
    void validationFailureListsEachFieldError() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.VALIDATION_FAILED_DETAIL))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].message").value("must not be blank"));
    }

    // --- ApiException: status, title and detail come from the exception ---

    @Test
    void apiExceptionBecomesProblemDetailFromItsFields() throws Exception {
        mockMvc.perform(get("/test/api-error"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict Title"))
                .andExpect(jsonPath("$.detail").value("Conflict detail."))
                .andExpect(jsonPath("$.instance").value("/test/api-error"));
    }

    // --- unexpected errors: 500 with no internal details ---

    @Test
    void unexpectedErrorGivesGeneric500() throws Exception {
        String response = mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.UNEXPECTED_ERROR_DETAIL))
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetails(response);
        assertThat(response).doesNotContain("IllegalStateException", "password=");
    }

    // --- Spring Security exceptions are left to Spring Security (decision 3) ---

    @Test
    void accessDeniedIsRethrownForSpringSecurity() {
        assertThatThrownBy(() -> mockMvc.perform(get("/test/access-denied")))
                .hasRootCauseInstanceOf(AccessDeniedException.class);
    }

    @Test
    void authenticationExceptionIsRethrownForSpringSecurity() {
        assertThatThrownBy(() -> mockMvc.perform(get("/test/authentication")))
                .hasRootCauseInstanceOf(BadCredentialsException.class);
    }

    private static void assertNoInternalDetails(String response) {
        assertThat(response).doesNotContain(
                SENTINEL, "JSON", "parse", "Unexpected", "Cannot", "Source", "line:", "column:",
                "com.fasterxml", "jackson", "Exception", "org.springframework");
    }

    // --- test-only controller ---

    record TestBody(@NotBlank String email, String password) {
    }

    static final class TestConflictException extends ApiException {

        @Serial
        private static final long serialVersionUID = 1L;

        TestConflictException() {
            super(HttpStatus.CONFLICT, "Conflict Title", "Conflict detail.");
        }
    }

    @RestController
    static class TestController {

        @PostMapping("/test/body")
        void body(@Valid @RequestBody TestBody body) {
            // Validation and parsing are what's under test.
        }

        @GetMapping("/test/api-error")
        void apiError() {
            throw new TestConflictException();
        }

        @GetMapping("/test/boom")
        void boom() {
            throw new IllegalStateException("internal " + SENTINEL + " jdbc:postgresql://db password=hunter2");
        }

        @GetMapping("/test/access-denied")
        void accessDenied() {
            throw new AccessDeniedException(SENTINEL);
        }

        @GetMapping("/test/authentication")
        void authentication() {
            throw new BadCredentialsException(SENTINEL);
        }
    }
}

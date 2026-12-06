package com.ainative.ecommerce.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared OpenAPI schemas for the project-wide error format (architecture §9; research.md R9).
 * Controllers reference them by name ({@code #/components/schemas/ProblemDetail} and
 * {@code #/components/schemas/ValidationProblemDetail}), so every API documents errors the same
 * way as {@code specs/001-user-authentication/contracts/auth-api.yaml}.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    static final String PROBLEM_DETAIL = "ProblemDetail";
    static final String VALIDATION_PROBLEM_DETAIL = "ValidationProblemDetail";

    @Bean
    public OpenApiCustomizer problemDetailSchemas() {
        return openApi -> {
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            openApi.getComponents().addSchemas(PROBLEM_DETAIL, problemDetail());
            openApi.getComponents().addSchemas(VALIDATION_PROBLEM_DETAIL, validationProblemDetail());
        };
    }

    private static Schema<Object> problemDetail() {
        ObjectSchema schema = new ObjectSchema();
        schema.setDescription("RFC 9457 Problem Details. The project-wide error structure.");
        schema.addProperty("type", new StringSchema().format("uri-reference"));
        schema.addProperty("title", new StringSchema());
        schema.addProperty("status", new IntegerSchema());
        schema.addProperty("detail", new StringSchema());
        schema.addProperty("instance", new StringSchema().format("uri-reference"));
        schema.setRequired(List.of("type", "title", "status"));
        return schema;
    }

    private static Schema<Object> validationProblemDetail() {
        ObjectSchema violation = new ObjectSchema();
        violation.addProperty("field", new StringSchema());
        violation.addProperty("message", new StringSchema());
        violation.setRequired(List.of("field", "message"));

        ArraySchema errors = new ArraySchema();
        errors.setItems(violation);

        ObjectSchema errorsPart = new ObjectSchema();
        errorsPart.addProperty("errors", errors);
        errorsPart.setRequired(List.of("errors"));

        Schema<Object> problemReference = new Schema<>();
        problemReference.set$ref("#/components/schemas/" + PROBLEM_DETAIL);

        ComposedSchema schema = new ComposedSchema();
        schema.addAllOfItem(problemReference);
        schema.addAllOfItem(errorsPart);
        return schema;
    }
}

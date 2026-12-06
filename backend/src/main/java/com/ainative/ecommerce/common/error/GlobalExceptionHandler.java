package com.ainative.ecommerce.common.error;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The single shared exception handler: every error response is RFC 9457 Problem Details
 * ({@code application/problem+json}) (architecture §9; research.md R9).
 *
 * <ul>
 *   <li>{@link ApiException}: status, title and detail come from the exception. Business
 *       modules reach this handler only through that base type; this class never references
 *       feature-module classes.</li>
 *   <li>Bean Validation and malformed or missing bodies: {@code 400} with an {@code errors}
 *       array of {@code {field, message}} entries (contract {@code ValidationProblemDetail}).
 *       A malformed body has no field to report, so its array is empty.</li>
 *   <li>Other Spring MVC errors (405, 415, unknown path and so on): the standard Problem Details
 *       from {@link ResponseEntityExceptionHandler}.</li>
 *   <li>Anything else: {@code 500} with a generic detail and no internal information
 *       (requirements NFR-008). The exception is logged on the server.</li>
 * </ul>
 *
 * <p>Extending {@link ResponseEntityExceptionHandler} also makes Spring Boot's own Problem
 * Details handler back off, so this stays the one handler.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    static final String ERRORS_PROPERTY = "errors";
    static final String VALIDATION_FAILED_DETAIL = "Request validation failed.";
    static final String UNREADABLE_BODY_DETAIL = "Request body is missing or malformed.";
    static final String UNEXPECTED_ERROR_DETAIL = "An unexpected error occurred.";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** One entry of the {@code errors} array. */
    public record FieldViolation(String field, String message) {
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getDetail());
        body.setTitle(ex.getTitle());
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    /**
     * Last resort for unexpected errors. Spring Security's exceptions are rethrown, so its
     * filters still answer them with {@code 401} or {@code 403} instead of a {@code 500}.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) throws Exception {
        if (ex instanceof AuthenticationException || ex instanceof AccessDeniedException) {
            throw ex;
        }
        log.error("Unexpected error while handling the request", ex);
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR_DETAIL);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldViolation> errors = new ArrayList<>();
        ex.getBindingResult().getFieldErrors().forEach(error -> errors.add(toViolation(error)));
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> errors.add(new FieldViolation(error.getObjectName(), messageOf(error))));
        return badRequest(ex, VALIDATION_FAILED_DETAIL, errors, headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (!status.is4xxClientError()) {
            // Return-value validation failures are server errors, not client input errors.
            return super.handleHandlerMethodValidationException(ex, headers, status, request);
        }
        List<FieldViolation> errors = new ArrayList<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            if (result instanceof ParameterErrors parameterErrors) {
                parameterErrors.getFieldErrors().forEach(error -> errors.add(toViolation(error)));
            } else {
                String parameter = result.getMethodParameter().getParameterName();
                result.getResolvableErrors()
                        .forEach(error -> errors.add(new FieldViolation(parameter, messageOf(error))));
            }
        }
        return badRequest(ex, VALIDATION_FAILED_DETAIL, errors, headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return badRequest(ex, UNREADABLE_BODY_DETAIL, List.of(), headers, request);
    }

    private ResponseEntity<Object> badRequest(
            Exception ex, String detail, List<FieldViolation> errors, HttpHeaders headers, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        body.setProperty(ERRORS_PROPERTY, List.copyOf(errors));
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    private static FieldViolation toViolation(FieldError error) {
        return new FieldViolation(error.getField(), messageOf(error));
    }

    private static String messageOf(MessageSourceResolvable error) {
        String message = error.getDefaultMessage();
        return message != null ? message : "is invalid";
    }
}

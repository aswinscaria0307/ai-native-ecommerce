package com.ainative.ecommerce.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request a server-generated id (research.md R14; plan.md Approval Record #9).
 *
 * <ul>
 *   <li>A new random UUID is generated for every request. Any incoming {@code X-Request-Id}
 *       header is ignored, so clients can't inject values into the logs.</li>
 *   <li>The id is put in the logging context ({@code MDC} key {@code requestId}) and returned
 *       in the {@code X-Request-Id} response header.</li>
 *   <li>The filter runs ahead of the Spring Security filter chain, and sets the header before
 *       the chain runs, so {@code 401} responses carry it too.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        MDC.put(MDC_KEY, requestId);
        try {
            response.setHeader(HEADER, requestId);
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}

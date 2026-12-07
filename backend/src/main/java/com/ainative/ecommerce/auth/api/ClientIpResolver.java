package com.ainative.ecommerce.auth.api;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Works out the client IP of a request for login rate limiting (research.md R8; FR-006).
 *
 * <p>An interface in the public {@code auth.api} package, so {@code AuthController} doesn't
 * depend on {@code auth.security}, where the implementation lives (plan.md Approval Record #15).
 */
public interface ClientIpResolver {

    /**
     * The client IP as a normalized literal, for example {@code 203.0.113.9} or
     * {@code 2001:db8:0:0:0:0:0:1}. {@code X-Forwarded-For} is honoured only from a configured
     * trusted proxy.
     */
    String resolve(HttpServletRequest request);
}

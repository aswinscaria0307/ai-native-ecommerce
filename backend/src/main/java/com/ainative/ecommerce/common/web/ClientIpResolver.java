package com.ainative.ecommerce.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Works out the client IP of a request for login rate limiting (research.md R8; FR-006).
 *
 * <p>Shared by every module, because client IP resolution is application-wide (plan.md Approval
 * Record #16). The implementation is {@link TrustedProxyClientIpResolver}; the auth module
 * registers the bean from {@code auth.trusted-proxies}.
 */
public interface ClientIpResolver {

    /**
     * The client IP as a normalized literal, for example {@code 203.0.113.9} or
     * {@code 2001:db8:0:0:0:0:0:1}. {@code X-Forwarded-For} is honoured only from a configured
     * trusted proxy.
     */
    String resolve(HttpServletRequest request);
}

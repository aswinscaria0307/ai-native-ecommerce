package com.ainative.ecommerce.auth.security;

import com.ainative.ecommerce.auth.api.AuthenticatedUser;
import com.ainative.ecommerce.auth.api.AuthenticationService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates {@code Authorization: Bearer <token>} requests (research.md R1, R3; ADR-002).
 *
 * <p>A valid token puts an {@link AuthenticatedUser} in the {@code SecurityContext}, with the
 * authority {@code ROLE_<role>}. A missing header, another scheme, an empty token or a token that
 * isn't valid leaves the request unauthenticated, and the chain continues: protected paths are
 * then answered by {@link ProblemDetailAuthenticationEntryPoint} with the same {@code 401} for
 * every reason, so the response reveals nothing about the token.
 *
 * <p>Created by {@link SecurityConfig} and registered only in the security filter chain. It is
 * deliberately not a Spring bean, so Spring Boot doesn't also register it as a servlet filter.
 */
public class BearerTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AuthenticationService authenticationService;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public BearerTokenAuthenticationFilter(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        bearerToken(request)
                .flatMap(authenticationService::authenticate)
                .ifPresent(this::setAuthentication);
        chain.doFilter(request, response);
    }

    private static Optional<String> bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return Optional.empty();
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }

    private void setAuthentication(AuthenticatedUser user) {
        // The raw token is not kept as the credential.
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
    }
}

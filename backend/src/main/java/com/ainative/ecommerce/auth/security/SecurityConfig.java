package com.ainative.ecommerce.auth.security;

import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.api.AuthenticationService;
import com.ainative.ecommerce.common.web.ClientIpResolver;
import com.ainative.ecommerce.common.web.TrustedProxyClientIpResolver;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Security baseline (research.md R3, R4; ADR-002; tasks.md T019).
 *
 * <ul>
 *   <li>Stateless: no HTTP session. The API authenticates with Bearer tokens only, and sets no
 *       cookies, so CSRF protection is disabled for {@code /api/**} (R3).</li>
 *   <li>Public: {@code POST /api/v1/auth/login} and the OpenAPI document and UI. Everything
 *       else requires authentication.</li>
 *   <li>{@link BearerTokenAuthenticationFilter} authenticates bearer tokens, before
 *       {@link AnonymousAuthenticationFilter}.</li>
 *   <li>Unauthenticated requests get {@code 401} Problem Details from
 *       {@link ProblemDetailAuthenticationEntryPoint}.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
            AuthenticationService authenticationService) throws Exception {
        http
                .addFilterBefore(new BearerTokenAuthenticationFilter(authenticationService),
                        AnonymousAuthenticationFilter.class)
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(authenticationEntryPoint));
        return http.build();
    }

    /** BCrypt with the configured cost factor ({@code auth.password.bcrypt-strength}, 12 by default; R4). */
    @Bean
    public PasswordEncoder passwordEncoder(AuthProperties authProperties) {
        return new BCryptPasswordEncoder(authProperties.password().bcryptStrength());
    }

    /**
     * Client IP resolution for login rate limiting, trusting {@code X-Forwarded-For} only from
     * {@code auth.trusted-proxies} (empty by default; research.md R8; plan.md Approval Record #16).
     */
    @Bean
    public ClientIpResolver clientIpResolver(AuthProperties authProperties) {
        return new TrustedProxyClientIpResolver(authProperties.trustedProxies());
    }
}

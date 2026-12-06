package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ainative.ecommerce.auth.api.Role;
import com.ainative.ecommerce.auth.api.AuthenticationService;
import com.ainative.ecommerce.auth.api.AuthenticatedUser;
import com.ainative.ecommerce.auth.security.BearerTokenAuthenticationFilter;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** tasks.md T032; research.md R1; ADR-002. */
class BearerTokenAuthenticationFilterTest {

    private static final String TOKEN = "q7Vb3mJx0f6sYc1Zt9wK2pLrN8eHdUa4oGiB5TyMvXQ";

    private final AuthenticationService authenticationService = mock(AuthenticationService.class);
    private final BearerTokenAuthenticationFilter filter = new BearerTokenAuthenticationFilter(authenticationService);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void missingHeaderLeavesTheRequestUnauthenticated() throws Exception {
        assertThat(run(new MockHttpServletRequest())).isNull();
        verify(authenticationService, never()).authenticate(anyString());
    }

    @ParameterizedTest(name = "[{index}] Authorization: \"{0}\"")
    @ValueSource(strings = {
        "Basic dXNlcjpwYXNz",          // another scheme
        "Token " + TOKEN,               // another scheme
        "Bearer",                       // scheme only
        "Bearer ",                      // empty token
        "Bearer    ",                   // blank token
        "Bearer" + TOKEN,               // no separator
    })
    void nonBearerOrEmptyTokenLeavesTheRequestUnauthenticated(String header) throws Exception {
        assertThat(run(withAuthorization(header))).isNull();
        verify(authenticationService, never()).authenticate(anyString());
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void validTokenPutsTheAuthenticatedUserInTheSecurityContext(Role role) throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(42L, role, UUID.randomUUID());
        when(authenticationService.authenticate(TOKEN)).thenReturn(Optional.of(user));

        Authentication authentication = run(withAuthorization("Bearer " + TOKEN));

        assertThat(authentication).isNotNull();
        assertThat(authentication.isAuthenticated()).isTrue();
        assertThat(authentication.getPrincipal()).isEqualTo(user);
        assertThat(((AuthenticatedUser) authentication.getPrincipal()).role()).isEqualTo(role);
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_" + role.name());
        // The raw token is not kept as the credential.
        assertThat(authentication.getCredentials()).isNull();
    }

    @Test
    void theSchemeIsCaseInsensitive() throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(42L, Role.CUSTOMER, UUID.randomUUID());
        when(authenticationService.authenticate(TOKEN)).thenReturn(Optional.of(user));

        assertThat(run(withAuthorization("bearer " + TOKEN))).isNotNull();
    }

    @Test
    void unknownTokenLeavesTheRequestUnauthenticated() throws Exception {
        when(authenticationService.authenticate(TOKEN)).thenReturn(Optional.empty());

        assertThat(run(withAuthorization("Bearer " + TOKEN))).isNull();
        verify(authenticationService).authenticate(TOKEN);
    }

    @Test
    void theChainAlwaysContinues() throws Exception {
        when(authenticationService.authenticate(anyString())).thenReturn(Optional.empty());
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);

        filter.doFilter(withAuthorization("Bearer garbage"), new MockHttpServletResponse(),
                (req, res) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isTrue();
    }

    /** Runs the filter and returns the authentication seen by the rest of the chain. */
    private Authentication run(MockHttpServletRequest request) throws Exception {
        AtomicReference<Authentication> seen = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication()));
        return seen.get();
    }

    private static MockHttpServletRequest withAuthorization(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", value);
        return request;
    }
}

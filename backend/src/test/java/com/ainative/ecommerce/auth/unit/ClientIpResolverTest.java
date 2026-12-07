package com.ainative.ecommerce.auth.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.api.ClientIpResolver;
import com.ainative.ecommerce.auth.security.TrustedProxyClientIpResolver;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Client IP resolution with trusted proxies: {@link TrustedProxyClientIpResolver} (research.md
 * R8; quickstart.md A13c; tasks.md T040).
 *
 * <p>{@code X-Forwarded-For} is read only when the connection comes from a trusted proxy, from
 * right to left, skipping trusted entries. Anything unexpected falls back to the connection
 * address, so a client can never choose its own IP.
 */
class ClientIpResolverTest {

    private static final List<String> TRUSTED = List.of("10.0.0.0/8", "192.0.2.1", "2001:db8:ffff::/48");

    private final ClientIpResolver resolver = new TrustedProxyClientIpResolver(properties(TRUSTED));

    // --- untrusted connection ---

    @Test
    void anUntrustedRemoteAddressIgnoresForwardedFor() {
        assertThat(resolver.resolve(request("203.0.113.50", "198.51.100.1"))).isEqualTo("203.0.113.50");
    }

    @Test
    void withoutTheHeaderTheRemoteAddressIsUsed() {
        assertThat(resolver.resolve(request("203.0.113.50", null))).isEqualTo("203.0.113.50");
        assertThat(resolver.resolve(request("10.0.0.5", null))).isEqualTo("10.0.0.5");
    }

    // --- trusted connection: right-to-left walk ---

    @Test
    void aTrustedRemoteAddressUsesTheForwardedClient() {
        assertThat(resolver.resolve(request("10.0.0.5", "203.0.113.9"))).isEqualTo("203.0.113.9");
    }

    @Test
    void trustedEntriesAreSkippedFromTheRight() {
        assertThat(resolver.resolve(request("10.0.0.5", "203.0.113.9, 192.0.2.1, 10.1.2.3")))
                .isEqualTo("203.0.113.9");
    }

    @Test
    void aForgedLeftMostEntryIsIgnored() {
        // The client sent "198.51.100.66"; the edge proxy appended the real client, 203.0.113.9.
        assertThat(resolver.resolve(request("10.0.0.5", "198.51.100.66, 203.0.113.9, 10.0.0.7")))
                .isEqualTo("203.0.113.9");
    }

    @Test
    void severalForwardedForHeadersAreReadAsOneList() {
        MockHttpServletRequest request = request("10.0.0.5", null);
        request.addHeader("X-Forwarded-For", "198.51.100.66");
        request.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.7");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.9");
    }

    @Test
    void aHeaderOfOnlyTrustedEntriesFallsBackToTheRemoteAddress() {
        assertThat(resolver.resolve(request("10.0.0.5", "10.0.0.6, 192.0.2.1"))).isEqualTo("10.0.0.5");
    }

    @Test
    void anEmptyHeaderFallsBackToTheRemoteAddress() {
        assertThat(resolver.resolve(request("10.0.0.5", "  "))).isEqualTo("10.0.0.5");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not-an-ip",
            "203.0.113.9, garbage",
            "example.com",
            "203.0.113.9:443",
            "256.1.1.1",
            "01.2.3.4",
            "203.0.113.9,,10.0.0.7",
            "[2001:db8::1]",
            "fe80::1%eth0"})
    void anInvalidEntryFallsBackToTheRemoteAddress(String header) {
        assertThat(resolver.resolve(request("10.0.0.5", header))).isEqualTo("10.0.0.5");
    }

    @Test
    void anInvalidEntryLeftOfTheClientIsNeverReached() {
        // The walk stops at the first untrusted entry, so entries further left are not parsed.
        assertThat(resolver.resolve(request("10.0.0.5", "garbage, 203.0.113.9"))).isEqualTo("203.0.113.9");
    }

    // --- IPv6 ---

    @Test
    void ipv6ProxiesAndClientsAreSupported() {
        assertThat(resolver.resolve(request("2001:db8:ffff::5", "2001:db8:1::9, 2001:db8:ffff::6")))
                .isEqualTo("2001:db8:1:0:0:0:0:9");
    }

    @Test
    void anUntrustedIpv6RemoteAddressIgnoresForwardedFor() {
        assertThat(resolver.resolve(request("2001:db8:1::1", "203.0.113.9"))).isEqualTo("2001:db8:1:0:0:0:0:1");
    }

    @Test
    void anIpv6RangeDoesNotMatchIpv4AddressesOrTheOtherWayRound() {
        ClientIpResolver ipv4Only = new TrustedProxyClientIpResolver(properties(List.of("0.0.0.0/0")));
        ClientIpResolver ipv6Only = new TrustedProxyClientIpResolver(properties(List.of("::/0")));

        assertThat(ipv4Only.resolve(request("2001:db8::1", "203.0.113.9"))).isEqualTo("2001:db8:0:0:0:0:0:1");
        assertThat(ipv6Only.resolve(request("10.0.0.5", "203.0.113.9"))).isEqualTo("10.0.0.5");
    }

    @Test
    void rangeBoundariesAreExact() {
        ClientIpResolver narrow = new TrustedProxyClientIpResolver(properties(List.of("10.0.0.0/30")));

        assertThat(narrow.resolve(request("10.0.0.3", "203.0.113.9"))).isEqualTo("203.0.113.9");
        assertThat(narrow.resolve(request("10.0.0.4", "203.0.113.9"))).isEqualTo("10.0.0.4");
    }

    // --- configuration ---

    @Test
    void theTrustedProxyListIsEmptyByDefault() {
        AuthProperties defaults = properties(null);
        ClientIpResolver defaultResolver = new TrustedProxyClientIpResolver(defaults);

        assertThat(defaults.trustedProxies()).isEmpty();
        assertThat(defaultResolver.resolve(request("10.0.0.5", "203.0.113.9"))).isEqualTo("10.0.0.5");
        assertThat(defaultResolver.resolve(request("127.0.0.1", "203.0.113.9"))).isEqualTo("127.0.0.1");
    }

    @Test
    void blankEntriesInTheConfiguredListAreIgnored() {
        ClientIpResolver withBlank = new TrustedProxyClientIpResolver(properties(List.of("", " ")));

        assertThat(withBlank.resolve(request("10.0.0.5", "203.0.113.9"))).isEqualTo("10.0.0.5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.0.0.0/33", "2001:db8::/129", "10.0.0.0/-1", "proxy.internal", "10.0.0.0/x"})
    void anInvalidTrustedProxyEntryStopsStartup(String entry) {
        assertThatThrownBy(() -> new TrustedProxyClientIpResolver(properties(List.of(entry))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("auth.trusted-proxies");
    }

    // --- helpers ---

    private static MockHttpServletRequest request(String remoteAddr, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    private static AuthProperties properties(List<String> trustedProxies) {
        return new AuthProperties(
                new AuthProperties.Session(Duration.ofHours(8)),
                new AuthProperties.Password(12),
                new AuthProperties.RateLimit(5, 5, Duration.ofMinutes(15), Duration.ofHours(24), Duration.ofHours(1)),
                trustedProxies);
    }
}

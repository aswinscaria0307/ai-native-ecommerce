package com.ainative.ecommerce.auth.security;

import com.ainative.ecommerce.auth.api.ClientIpResolver;
import com.ainative.ecommerce.auth.application.AuthProperties;
import com.ainative.ecommerce.auth.application.IpLiterals;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The {@link ClientIpResolver}: works out the client IP for login rate limiting (research.md R8;
 * FR-006).
 *
 * <ol>
 *   <li>The connection address ({@code getRemoteAddr()}) is used as is, and
 *       {@code X-Forwarded-For} ignored, unless it is in {@code auth.trusted-proxies}.</li>
 *   <li>From a trusted proxy, {@code X-Forwarded-For} is read right to left, skipping trusted
 *       entries. The first untrusted entry is the client.</li>
 *   <li>A missing header, a header of only trusted entries, or an entry that isn't an IP
 *       literal gives the connection address.</li>
 * </ol>
 *
 * <p>{@code auth.trusted-proxies} is a list of IPv4 and IPv6 CIDR ranges (a bare address means
 * that one address). It is empty by default, so forwarded headers are never trusted unless
 * configured. An invalid entry stops startup.
 */
@Component
public class TrustedProxyClientIpResolver implements ClientIpResolver {

    static final String FORWARDED_FOR = "X-Forwarded-For";

    private final List<CidrRange> trustedProxies;

    public TrustedProxyClientIpResolver(AuthProperties authProperties) {
        this.trustedProxies = authProperties.trustedProxies().stream()
                .map(String::strip)
                .filter(entry -> !entry.isEmpty())
                .map(CidrRange::parse)
                .toList();
    }

    @Override
    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        Optional<InetAddress> remote = IpLiterals.parse(remoteAddr);
        if (remote.isEmpty()) {
            return remoteAddr;
        }
        String connectionAddress = remote.get().getHostAddress();
        if (!isTrusted(remote.get())) {
            return connectionAddress;
        }
        List<String> entries = forwardedForEntries(request);
        for (int i = entries.size() - 1; i >= 0; i--) {
            Optional<InetAddress> entry = IpLiterals.parse(entries.get(i));
            if (entry.isEmpty()) {
                return connectionAddress;
            }
            if (!isTrusted(entry.get())) {
                return entry.get().getHostAddress();
            }
        }
        return connectionAddress;
    }

    private boolean isTrusted(InetAddress address) {
        return trustedProxies.stream().anyMatch(range -> range.contains(address));
    }

    /** Every comma-separated entry of every {@code X-Forwarded-For} header, in order, trimmed. */
    private static List<String> forwardedForEntries(HttpServletRequest request) {
        List<String> entries = new ArrayList<>();
        for (String header : Collections.list(request.getHeaders(FORWARDED_FOR))) {
            if (header.isBlank()) {
                continue;
            }
            for (String entry : header.split(",", -1)) {
                entries.add(entry.strip());
            }
        }
        return entries;
    }

    /** An IPv4 or IPv6 CIDR range. An IPv4 range never matches an IPv6 address, or the other way round. */
    private static final class CidrRange {

        private final byte[] network;
        private final int prefixLength;

        private CidrRange(byte[] network, int prefixLength) {
            this.network = network;
            this.prefixLength = prefixLength;
        }

        static CidrRange parse(String entry) {
            int slash = entry.indexOf('/');
            String addressPart = slash < 0 ? entry : entry.substring(0, slash);
            InetAddress address = IpLiterals.parse(addressPart).orElseThrow(() -> invalid(entry));
            byte[] bytes = address.getAddress();
            int maxPrefix = bytes.length * 8;
            int prefix = maxPrefix;
            if (slash >= 0) {
                try {
                    prefix = Integer.parseInt(entry.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw invalid(entry);
                }
                if (prefix < 0 || prefix > maxPrefix) {
                    throw invalid(entry);
                }
            }
            return new CidrRange(bytes, prefix);
        }

        boolean contains(InetAddress address) {
            byte[] candidate = address.getAddress();
            if (candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }

        private static IllegalArgumentException invalid(String entry) {
            return new IllegalArgumentException(
                    "Invalid auth.trusted-proxies entry '" + entry + "': expected an IP address or CIDR range");
        }
    }
}

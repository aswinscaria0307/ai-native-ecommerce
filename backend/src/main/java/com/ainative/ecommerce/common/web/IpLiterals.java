package com.ainative.ecommerce.common.web;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Parses IP address literals without ever doing a DNS lookup (research.md R8). JDK only.
 *
 * <p>{@link InetAddress#getByName(String)} resolves host names, so a value is passed to it only
 * after it has been checked to be an IPv4 dotted quad or a string that the JDK must treat as an
 * IPv6 literal. Anything else, such as a host name, a port suffix, brackets or an IPv6 zone id,
 * is rejected.
 *
 * <p>Used by {@link TrustedProxyClientIpResolver} for {@code X-Forwarded-For} entries and
 * trusted-proxy ranges, and by the auth module's {@code LoginRateLimiter} to map the resolved
 * client IP to {@code INET}.
 */
public final class IpLiterals {

    private static final String OCTET = "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
    private static final Pattern IPV4 = Pattern.compile(OCTET + "(\\." + OCTET + "){3}");
    /** Hex digits and colons, plus dots for an embedded IPv4 part such as {@code ::ffff:192.0.2.1}. */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*");

    private IpLiterals() {
    }

    /** The address, if {@code value} is exactly an IPv4 or IPv6 literal. */
    public static Optional<InetAddress> parse(String value) {
        if (value == null || !(IPV4.matcher(value).matches() || IPV6.matcher(value).matches())) {
            return Optional.empty();
        }
        try {
            // A literal: the JDK only checks its format and never queries DNS.
            return Optional.of(InetAddress.getByName(value));
        } catch (UnknownHostException e) {
            return Optional.empty();
        }
    }
}

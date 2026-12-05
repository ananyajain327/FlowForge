package com.flowforge.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Resolves client IP for rate limiting/auditing using a trusted-proxy policy.
 *
 * <p>Forwarded headers are trusted only when the immediate peer (remote address) is a trusted proxy.
 * This avoids spoofing when requests bypass the proxy or when proxy peers are untrusted.</p>
 */
@Component
public class ClientIpResolver {

    private final List<TrustedProxy> trustedProxies;

    public ClientIpResolver(@Value("${flowforge.security.trusted-proxies:127.0.0.1,::1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16}") String trustedProxies) {
        this.trustedProxies = parseTrustedProxies(trustedProxies);
    }

    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = normalizeIp(request.getRemoteAddr());
        if (remote == null) {
            return "unknown";
        }
        if (isTrustedProxy(remote)) {
            String xff = headerValue(request, "X-Forwarded-For");
            if (xff != null) {
                // left-most is original client per common proxy convention
                String first = xff.split(",")[0].trim();
                String candidate = normalizeIp(first);
                if (candidate != null) {
                    return candidate;
                }
            }
            String xRealIp = normalizeIp(headerValue(request, "X-Real-IP"));
            if (xRealIp != null) {
                return xRealIp;
            }
        }
        return remote;
    }

    public boolean isTrustedProxy(String ip) {
        InetAddress address = parseInetAddress(ip);
        if (address == null) {
            return false;
        }
        for (TrustedProxy proxy : trustedProxies) {
            if (proxy.matches(address)) {
                return true;
            }
        }
        return false;
    }

    private static String headerValue(HttpServletRequest request, String name) {
        String value = request.getHeader(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private static List<TrustedProxy> parseTrustedProxies(String raw) {
        List<TrustedProxy> result = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String token : raw.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            TrustedProxy parsed = TrustedProxy.parse(t);
            if (parsed != null) {
                result.add(parsed);
            }
        }
        return result;
    }

    static String normalizeIp(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        // strip RFC 7239/bracketed port forms: [::1]:1234 or 127.0.0.1:1234
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            if (end > 0) {
                value = value.substring(1, end);
            }
        } else if (value.chars().filter(ch -> ch == ':').count() == 1 && value.contains(".")) {
            // IPv4 with port
            value = value.substring(0, value.indexOf(':'));
        } else if (value.startsWith("::ffff:") && value.indexOf('.') > 0) {
            value = value.substring("::ffff:".length());
        }
        InetAddress parsed = parseInetAddress(value);
        if (parsed == null) {
            return null;
        }
        return parsed.getHostAddress();
    }

    private static InetAddress parseInetAddress(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return InetAddress.getByName(value.trim());
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    private interface TrustedProxy {
        boolean matches(InetAddress address);

        static TrustedProxy parse(String token) {
            String t = token.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty()) return null;
            int slash = t.indexOf('/');
            if (slash < 0) {
                InetAddress addr = parseInetAddress(t);
                return addr == null ? null : new ExactProxy(addr);
            }
            String ipPart = t.substring(0, slash).trim();
            String prefixPart = t.substring(slash + 1).trim();
            InetAddress network = parseInetAddress(ipPart);
            if (network == null) return null;
            final int prefix;
            try {
                prefix = Integer.parseInt(prefixPart);
            } catch (NumberFormatException ex) {
                return null;
            }
            int max = (network instanceof Inet4Address) ? 32 : ((network instanceof Inet6Address) ? 128 : -1);
            if (max < 0 || prefix < 0 || prefix > max) return null;
            return new CidrProxy(network, prefix);
        }
    }

    private static final class ExactProxy implements TrustedProxy {
        private final InetAddress address;
        private ExactProxy(InetAddress address) { this.address = address; }
        @Override public boolean matches(InetAddress candidate) { return address.equals(candidate); }
    }

    private static final class CidrProxy implements TrustedProxy {
        private final byte[] network;
        private final int prefix;
        private final Class<?> family;

        private CidrProxy(InetAddress network, int prefix) {
            this.network = network.getAddress();
            this.prefix = prefix;
            this.family = network.getClass();
        }

        @Override
        public boolean matches(InetAddress candidate) {
            if (candidate == null || !family.isInstance(candidate)) return false;
            byte[] cand = candidate.getAddress();
            if (cand.length != network.length) return false;
            int fullBytes = prefix / 8;
            int remainingBits = prefix % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (cand[i] != network[i]) return false;
            }
            if (remainingBits == 0) return true;
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (cand[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}

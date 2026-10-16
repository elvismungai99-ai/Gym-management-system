package com.gym.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolves the real client IP without trusting spoofable headers.
 *
 * {@code X-Forwarded-For} is only honoured when the direct peer is a configured trusted
 * proxy (e.g. the nginx/load-balancer in front of the API). The chain is then walked from
 * right to left, skipping trusted hops, so a client cannot inject a fake left-most entry
 * to evade rate limiting or poison audit logs.
 *
 * Entries may be exact addresses or IPv4 CIDR ranges (e.g. {@code 172.16.0.0/12} for a
 * Docker network whose proxy IP is not fixed).
 */
@Component
public class ClientIpResolver {

    private final Set<String> trustedExact;
    private final List<long[]> trustedRanges; // {network, mask}

    public ClientIpResolver(@Value("${app.security.trusted-proxies:}") String trustedProxiesCsv) {
        Set<String> entries = Arrays.stream(trustedProxiesCsv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .collect(Collectors.toUnmodifiableSet());
        this.trustedExact = entries.stream().filter(e -> !e.contains("/")).collect(Collectors.toUnmodifiableSet());
        this.trustedRanges = entries.stream().filter(e -> e.contains("/")).map(ClientIpResolver::parseCidr)
                .filter(r -> r != null).toList();
    }

    private boolean isTrusted(String ip) {
        if (ip == null) return false;
        if (trustedExact.contains(ip)) return true;
        long addr = ipv4ToLong(ip);
        if (addr < 0) return false;
        for (long[] range : trustedRanges) {
            if ((addr & range[1]) == range[0]) return true;
        }
        return false;
    }

    private static long[] parseCidr(String cidr) {
        String[] parts = cidr.split("/");
        long network = ipv4ToLong(parts[0]);
        int prefix;
        try {
            prefix = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (network < 0 || prefix < 0 || prefix > 32) return null;
        long mask = prefix == 0 ? 0 : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
        return new long[]{network & mask, mask};
    }

    private static long ipv4ToLong(String ip) {
        String[] octets = ip.split("\\.");
        if (octets.length != 4) return -1;
        long value = 0;
        for (String octet : octets) {
            int n;
            try {
                n = Integer.parseInt(octet);
            } catch (NumberFormatException e) {
                return -1;
            }
            if (n < 0 || n > 255) return -1;
            value = (value << 8) | n;
        }
        return value;
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        if (!isTrusted(remoteAddr)) {
            return remoteAddr;
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (!StringUtils.hasText(forwardedFor)) {
            return remoteAddr;
        }

        String[] hops = forwardedFor.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if (StringUtils.hasText(hop) && !isTrusted(hop)) {
                return hop;
            }
        }
        return remoteAddr;
    }
}

package com.gym.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Generates and verifies short-lived HMAC-signed QR check-in tokens for members.
 * Format: {@code APEXGYM:<memberCode>:<expiresEpochSeconds>:<hexSignature>}
 */
@Service
public class QrPassService {

    private static final String PREFIX = "APEXGYM";
    private static final long DEFAULT_TTL_SECONDS = 300; // 5 minutes

    @Value("${app.jwt.secret}")
    private String signingSecret = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    public record GeneratedQr(String payload, long expiresAtEpochSeconds) {}

    public GeneratedQr generateForMember(String memberCode) {
        long expiresAt = Instant.now().getEpochSecond() + DEFAULT_TTL_SECONDS;
        String sig = sign(memberCode, expiresAt);
        String payload = String.format("%s:%s:%d:%s", PREFIX, memberCode, expiresAt, sig);
        return new GeneratedQr(payload, expiresAt);
    }

    /**
     * Resolves a scanned QR payload (or plain member code) to a verified member code.
     * Throws {@link IllegalArgumentException} if a signed QR token is tampered or expired.
     */
    public Optional<String> resolveMemberCode(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawInput.trim();
        if (!trimmed.startsWith(PREFIX + ":")) {
            return Optional.of(trimmed.toUpperCase());
        }

        String[] parts = trimmed.split(":");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Invalid QR pass format.");
        }
        String memberCode = parts[1];
        long expiresAt;
        try {
            expiresAt = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid QR pass timestamp.");
        }
        if (Instant.now().getEpochSecond() > expiresAt) {
            throw new IllegalArgumentException("QR pass has expired. Please refresh the member's pass.");
        }
        String expectedSig = sign(memberCode, expiresAt);
        if (!MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                parts[3].getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid QR pass signature.");
        }
        return Optional.of(memberCode);
    }

    private String sign(String memberCode, long expiresAt) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((memberCode + ":" + expiresAt).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw).substring(0, 24);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign QR pass", e);
        }
    }
}

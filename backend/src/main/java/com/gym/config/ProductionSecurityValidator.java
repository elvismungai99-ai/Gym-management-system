package com.gym.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Fail-fast guard against insecure deployments.
 *
 * Outside the {@code dev}/{@code test} profiles the application refuses to start when it
 * would run with publicly known default secrets, wildcard CORS, insecure cookies, or an
 * M-Pesa callback URL that is not protected by a strong secret token.
 */
@Slf4j
@Component
public class ProductionSecurityValidator {

    static final String DEFAULT_JWT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static final int MIN_JWT_SECRET_BYTES = 32;

    private final Environment environment;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.cors.allowed-origins:}")
    private String corsOrigins;

    @Value("${app.auth.refresh-cookie.secure:true}")
    private boolean secureCookie;

    @Value("${gym.payment.mpesa.callback-url:}")
    private String mpesaCallbackUrl;

    @Value("${gym.payment.mpesa.callback-token:}")
    private String mpesaCallbackToken;

    @Value("${gym.payment.mpesa.base-url-override:}")
    private String mpesaBaseUrlOverride;

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    /** Runs during context initialisation, before the web server opens its port. */
    @PostConstruct
    public void validate() {
        boolean relaxed = environment.acceptsProfiles(Profiles.of("dev", "test"));
        List<String> problems = collectProblems();

        if (problems.isEmpty()) {
            log.info("[SECURITY] Startup security configuration check passed");
            return;
        }

        if (relaxed) {
            problems.forEach(p -> log.warn("[SECURITY][DEV ONLY] {}", p));
            return;
        }

        problems.forEach(p -> log.error("[SECURITY] {}", p));
        throw new IllegalStateException("Refusing to start with insecure configuration: " + String.join(" | ", problems));
    }

    List<String> collectProblems() {
        List<String> problems = new ArrayList<>();

        if (jwtSecret == null || DEFAULT_JWT_SECRET.equals(jwtSecret)) {
            problems.add("JWT_SECRET is unset or uses the public default value");
        } else if (jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
            problems.add("JWT_SECRET must be at least " + MIN_JWT_SECRET_BYTES + " bytes");
        }

        if (corsOrigins == null || corsOrigins.contains("*")) {
            problems.add("CORS_ALLOWED_ORIGINS must list explicit origins (no wildcards)");
        }

        if (!secureCookie) {
            problems.add("Refresh cookie must be Secure (app.auth.refresh-cookie.secure=true)");
        }

        if (mpesaBaseUrlOverride != null && !mpesaBaseUrlOverride.isBlank()) {
            problems.add("gym.payment.mpesa.base-url-override is for local testing only and must not be set");
        }

        if (mpesaCallbackUrl != null && !mpesaCallbackUrl.isBlank()) {
            if (!mpesaCallbackUrl.startsWith("https://")) {
                problems.add("MPESA_CALLBACK_URL must be an https:// URL");
            }
            if (mpesaCallbackToken == null || mpesaCallbackToken.length() < 24) {
                problems.add("MPESA_CALLBACK_TOKEN must be a random value of at least 24 characters when MPESA_CALLBACK_URL is set");
            }
        }

        return problems;
    }
}

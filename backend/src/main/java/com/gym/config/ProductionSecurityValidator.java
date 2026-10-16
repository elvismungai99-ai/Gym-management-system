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
 * would run with publicly known default secrets, wildcard CORS, insecure cookies, or with
 * simulated payment gateways that would grant memberships without collecting money.
 * (In LIVE mode simulated gateways are refused at runtime by PaymentGatewayRegistry.)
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

    @Value("${gym.payment.mode:SIMULATION}")
    private String paymentMode;

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    /** Runs during context initialisation, before the web server opens its port. */
    @PostConstruct
    public void validate() {
        boolean relaxed = environment.acceptsProfiles(Profiles.of("dev", "test"));
        List<String> problems = collectProblems();

        if (problems.isEmpty()) {
            log.info("[SECURITY] Startup security configuration check passed (payment mode: {})", paymentMode);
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

        if (!"LIVE".equalsIgnoreCase(paymentMode)) {
            problems.add("gym.payment.mode must be LIVE: SIMULATION gateways would activate unpaid memberships");
        }

        return problems;
    }
}

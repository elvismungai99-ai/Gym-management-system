package com.gym.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.dto.AuthDTOs.ApiErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitingFilter extends OncePerRequestFilter {

    private final RateLimiterService rateLimiterService;
    private final ObjectMapper objectMapper;
    private final ClientIpResolver clientIpResolver;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        if (!rateLimiterService.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        String uri = request.getRequestURI();
        if (!uri.startsWith("/api/v1/")) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = clientIpResolver.resolve(request);
        boolean isAuthRoute = isCredentialEndpoint(uri);

        boolean allowed = isAuthRoute
                ? rateLimiterService.tryAcquireAuth(clientIp)
                : rateLimiterService.tryAcquireApi(clientIp);

        if (!allowed) {
            long retryAfterSeconds = rateLimiterService.getRetryAfterSeconds(clientIp, isAuthRoute);
            log.warn("[RATE_LIMIT_EXCEEDED] clientIp={} uri={} isAuthRoute={} retryAfter={}s",
                    clientIp, uri, isAuthRoute, retryAfterSeconds);

            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));

            ApiErrorResponse errorResponse = ApiErrorResponse.builder()
                    .status(HttpStatus.TOO_MANY_REQUESTS.value())
                    .error("Too Many Requests")
                    .message("Rate limit exceeded for your IP address. Please retry in " + retryAfterSeconds + " second(s).")
                    .path(uri)
                    .timestamp(LocalDateTime.now())
                    .build();

            objectMapper.writeValue(response.getOutputStream(), errorResponse);
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Endpoints that accept credentials or secrets (guessable by brute force) get the strict
     * bucket. Session plumbing (/auth/me, /auth/refresh, /auth/logout) uses the general bucket
     * so ordinary page reloads never lock a user out.
     */
    private static boolean isCredentialEndpoint(String uri) {
        return CREDENTIAL_ENDPOINTS.contains(uri);
    }

    private static final java.util.Set<String> CREDENTIAL_ENDPOINTS = java.util.Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/register",
            "/api/v1/auth/bootstrap",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification",
            "/api/v1/auth/accept-invite",
            "/api/v1/auth/invitation",
            "/api/v1/auth/change-password"
    );
}

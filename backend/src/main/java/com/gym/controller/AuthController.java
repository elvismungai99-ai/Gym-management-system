package com.gym.controller;

import com.gym.config.JwtUtils;
import com.gym.dto.AuthDTOs.*;
import com.gym.service.AuthService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    /** HttpOnly cookie carrying the refresh token. Never readable by page JavaScript. */
    public static final String REFRESH_COOKIE = "gym_refresh_token";
    /** Header the SPA must send with cookie-authenticated calls; forces a CORS preflight. */
    public static final String CSRF_GUARD_HEADER = "X-Requested-With";

    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final AuthService authService;
    private final JwtUtils jwtUtils;

    @Value("${app.auth.refresh-cookie.secure:true}")
    private boolean secureCookie;

    @Value("${app.auth.refresh-cookie.same-site:Strict}")
    private String cookieSameSite;

    @GetMapping("/bootstrap-status")
    public ResponseEntity<BootstrapStatusResponse> getBootstrapStatus() {
        return ResponseEntity.ok(authService.getBootstrapStatus());
    }

    @PostMapping("/bootstrap")
    public ResponseEntity<UserDto> bootstrapSystem(@Valid @RequestBody BootstrapRequest request) {
        return ResponseEntity.ok(authService.bootstrapSystem(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(authService.login(request));
    }

    @PostMapping("/register")
    public ResponseEntity<UserDto> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(authService.register(request));
    }

    @GetMapping("/invitation")
    public ResponseEntity<InvitationDetailsResponse> getInvitationDetails(@RequestParam String token) {
        return ResponseEntity.ok(authService.getInvitationDetails(token));
    }

    @PostMapping("/accept-invite")
    public ResponseEntity<AuthResponse> acceptInvitation(@Valid @RequestBody AcceptInvitationRequest request) {
        return withRefreshCookie(authService.acceptInvitation(request));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);
        return ResponseEntity.ok(Map.of("message", "If an account exists with this email, password reset instructions have been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString())
                .body(Map.of("message", "Password has been successfully reset. You can now log in with your new password."));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request);
        return ResponseEntity.ok(Map.of("message", "Email address has been successfully verified."));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Map<String, String>> resendVerification(@RequestParam String email) {
        authService.resendVerification(email);
        return ResponseEntity.ok(Map.of("message",
                "If this account exists and is not yet verified, a new verification email has been sent."));
    }

    /**
     * Rotates the session. The browser SPA authenticates with the HttpOnly cookie plus the
     * {@value #CSRF_GUARD_HEADER} header; native/mobile clients may send the token in the body.
     */
    @PostMapping("/refresh")
    public ResponseEntity<RefreshTokenResponse> refresh(
            @RequestBody(required = false) RefreshTokenRequest body,
            HttpServletRequest request) {
        String token = resolveRefreshToken(body, request);
        if (!StringUtils.hasText(token)) {
            throw new BadCredentialsException("No active session");
        }

        RefreshTokenResponse rotated;
        try {
            rotated = authService.refreshToken(new RefreshTokenRequest(token));
        } catch (RuntimeException e) {
            // Drop the dead cookie so the browser stops presenting it
            return ResponseEntity.status(401)
                    .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString())
                    .build();
        }

        String newRefresh = rotated.getRefreshToken();
        rotated.setRefreshToken(cameFromBody(body) ? newRefresh : null);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(newRefresh).toString())
                .body(rotated);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@AuthenticationPrincipal UserDetails userDetails,
                                                      HttpServletRequest request) {
        String email = userDetails != null ? userDetails.getUsername() : null;

        // Allow logout with only the refresh cookie (e.g. after the access token expired)
        if (email == null && hasCsrfGuard(request)) {
            String cookieToken = readRefreshCookie(request);
            if (cookieToken != null && jwtUtils.validateTokenType(cookieToken, JwtUtils.TOKEN_TYPE_REFRESH)) {
                email = jwtUtils.getUsernameFromJwtToken(cookieToken);
            }
        }

        if (email != null) {
            authService.logout(email);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString())
                .body(Map.of("message", "Logged out successfully and active session invalidated"));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, String>> changePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangePasswordRequest request) {
        if (userDetails == null) {
            return ResponseEntity.status(401).build();
        }
        authService.changePassword(userDetails.getUsername(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString())
                .body(Map.of("message", "Password changed successfully. All previous sessions invalidated."));
    }

    @PostMapping("/staff")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<UserDto> registerStaff(@Valid @RequestBody StaffRegistrationRequest request,
                                                 @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(authService.registerStaff(request, userDetails.getUsername()));
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> getCurrentUser(@AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(authService.getCurrentUser(userDetails.getUsername()));
    }

    // ---------------------------------------------------------------------------------
    // Cookie helpers
    // ---------------------------------------------------------------------------------

    private ResponseEntity<AuthResponse> withRefreshCookie(AuthResponse auth) {
        String refresh = auth.getRefreshToken();
        auth.setRefreshToken(null); // never expose the refresh token to page JavaScript
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (refresh != null) {
            builder.header(HttpHeaders.SET_COOKIE, refreshCookie(refresh).toString());
        }
        return builder.body(auth);
    }

    private ResponseCookie refreshCookie(String token) {
        return ResponseCookie.from(REFRESH_COOKIE, token)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(cookieSameSite)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ofMillis(jwtUtils.getRefreshExpirationMs()))
                .build();
    }

    private ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite(cookieSameSite)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
    }

    private String resolveRefreshToken(RefreshTokenRequest body, HttpServletRequest request) {
        if (cameFromBody(body)) {
            return body.getRefreshToken();
        }
        // Cookie-based refresh requires the custom header: a cross-site form/image request
        // cannot set it, and a cross-origin fetch that does is blocked by CORS preflight.
        return hasCsrfGuard(request) ? readRefreshCookie(request) : null;
    }

    private static boolean cameFromBody(RefreshTokenRequest body) {
        return body != null && StringUtils.hasText(body.getRefreshToken());
    }

    private static boolean hasCsrfGuard(HttpServletRequest request) {
        return StringUtils.hasText(request.getHeader(CSRF_GUARD_HEADER));
    }

    private static String readRefreshCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) {
            if (REFRESH_COOKIE.equals(cookie.getName()) && StringUtils.hasText(cookie.getValue())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}

package com.gym.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final CustomUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String jwt = parseJwt(request);
            if (jwt != null && jwtUtils.validateJwtToken(jwt)) {
                String tokenType = jwtUtils.getTokenType(jwt);
                // Reject refresh tokens presented to general API endpoints
                if (JwtUtils.TOKEN_TYPE_REFRESH.equalsIgnoreCase(tokenType)) {
                    log.warn("Attempted to access API with a refresh token instead of an access token");
                    filterChain.doFilter(request, response);
                    return;
                }

                String username = jwtUtils.getUsernameFromJwtToken(jwt);
                UserDetails userDetails = userDetailsService.loadUserByUsername(username);

                // Enforce active account status and lockout verification
                if (!userDetails.isEnabled()) {
                    log.warn("Authentication rejected: user {} is inactive or deactivated", username);
                    filterChain.doFilter(request, response);
                    return;
                }

                if (!userDetails.isAccountNonLocked()) {
                    log.warn("Authentication rejected: user {} is suspended or temporarily locked", username);
                    filterChain.doFilter(request, response);
                    return;
                }

                // Verify token version (session invalidation check)
                Long tokenVersionFromJwt = jwtUtils.getTokenVersion(jwt);
                if (userDetails instanceof UserPrincipal principal && tokenVersionFromJwt != null) {
                    if (tokenVersionFromJwt != principal.getTokenVersion()) {
                        log.warn("Authentication rejected: token version mismatch for user {} (session invalidated)", username);
                        filterChain.doFilter(request, response);
                        return;
                    }
                }

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        } catch (Exception e) {
            log.error("Cannot set user authentication: {}", e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    private String parseJwt(HttpServletRequest request) {
        String headerAuth = request.getHeader("Authorization");
        if (StringUtils.hasText(headerAuth) && headerAuth.startsWith("Bearer ")) {
            return headerAuth.substring(7);
        }

        // Fallback: check cookie if present
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if ("gym_access_token".equals(cookie.getName()) && StringUtils.hasText(cookie.getValue())) {
                    return cookie.getValue();
                }
            }
        }

        return null;
    }
}

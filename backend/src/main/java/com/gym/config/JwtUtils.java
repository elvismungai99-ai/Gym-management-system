package com.gym.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Component
public class JwtUtils {

    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_TOKEN_TYPE = "tokenType";
    public static final String CLAIM_TOKEN_VERSION = "tokenVersion";

    public static final String ISSUER = "apexgym-api";

    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REFRESH = "REFRESH";

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.issuer:apexgym-api}")
    private String issuer = ISSUER;

    @Value("${app.jwt.access-expiration-ms:900000}")
    private long jwtAccessExpirationMs;

    @Value("${app.jwt.refresh-expiration-ms:604800000}")
    private long jwtRefreshExpirationMs;

    private SecretKey getSigningKey() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public long getAccessExpirationMs() {
        return jwtAccessExpirationMs;
    }

    public long getRefreshExpirationMs() {
        return jwtRefreshExpirationMs;
    }

    public String generateAccessToken(UserDetails userPrincipal, long tokenVersion) {
        List<String> roles = userPrincipal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());

        return Jwts.builder()
                .issuer(issuer)
                .id(UUID.randomUUID().toString())
                .subject(userPrincipal.getUsername())
                .claim(CLAIM_ROLES, roles)
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .claim(CLAIM_TOKEN_VERSION, tokenVersion)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtAccessExpirationMs))
                .signWith(getSigningKey())
                .compact();
    }

    public String generateAccessToken(Authentication authentication, long tokenVersion) {
        UserDetails userPrincipal = (UserDetails) authentication.getPrincipal();
        return generateAccessToken(userPrincipal, tokenVersion);
    }

    // Deprecated backward compatible method
    public String generateToken(Authentication authentication) {
        return generateAccessToken(authentication, 1L);
    }

    public String generateRefreshToken(UserDetails userPrincipal, long tokenVersion) {
        return generateRefreshToken(userPrincipal, tokenVersion, UUID.randomUUID().toString());
    }

    /**
     * Issues a refresh token whose {@code jti} is registered server-side, enabling
     * rotation and reuse detection (see RefreshTokenService).
     */
    public String generateRefreshToken(UserDetails userPrincipal, long tokenVersion, String tokenId) {
        return Jwts.builder()
                .issuer(issuer)
                .id(tokenId)
                .subject(userPrincipal.getUsername())
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_REFRESH)
                .claim(CLAIM_TOKEN_VERSION, tokenVersion)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtRefreshExpirationMs))
                .signWith(getSigningKey())
                .compact();
    }

    public Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String getTokenId(String token) {
        return getClaims(token).getId();
    }

    public String getUsernameFromJwtToken(String token) {
        return getClaims(token).getSubject();
    }

    public String getTokenType(String token) {
        return getClaims(token).get(CLAIM_TOKEN_TYPE, String.class);
    }

    public Long getTokenVersion(String token) {
        Object version = getClaims(token).get(CLAIM_TOKEN_VERSION);
        if (version instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public List<String> getRolesFromToken(String token) {
        Claims claims = getClaims(token);
        List<String> roles = claims.get(CLAIM_ROLES, List.class);
        return roles != null ? roles : Collections.emptyList();
    }

    public boolean validateJwtToken(String authToken) {
        try {
            Jwts.parser().verifyWith(getSigningKey()).requireIssuer(issuer).build().parseSignedClaims(authToken);
            return true;
        } catch (SecurityException | MalformedJwtException e) {
            log.warn("Invalid JWT signature or format: {}", e.getMessage());
        } catch (ExpiredJwtException e) {
            log.debug("JWT token is expired: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.warn("JWT token is unsupported: {}", e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("JWT claims string is empty: {}", e.getMessage());
        } catch (JwtException e) {
            // Covers missing/incorrect issuer and any other claim validation failure
            log.warn("JWT rejected: {}", e.getMessage());
        }
        return false;
    }

    public boolean validateTokenType(String authToken, String expectedType) {
        if (!validateJwtToken(authToken)) {
            return false;
        }
        String type = getTokenType(authToken);
        return expectedType.equals(type);
    }
}

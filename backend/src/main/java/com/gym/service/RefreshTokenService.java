package com.gym.service;

import com.gym.config.ClientIpResolver;
import com.gym.config.JwtUtils;
import com.gym.entity.RefreshToken;
import com.gym.entity.User;
import com.gym.repository.RefreshTokenRepository;
import com.gym.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Issues, rotates and revokes refresh tokens.
 *
 * Every refresh consumes the presented token and issues a new one in the same family.
 * If a token that was already rotated is presented again after the grace window, the
 * token was almost certainly stolen (both the thief and the user hold a copy), so the
 * whole family is revoked and the user's token version is bumped, killing every
 * session and outstanding access token.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    public static final String REASON_ROTATED = "ROTATED";
    public static final String REASON_REUSE_DETECTED = "REUSE_DETECTED";
    public static final String REASON_LOGOUT = "LOGOUT";
    public static final String REASON_CREDENTIALS_CHANGED = "CREDENTIALS_CHANGED";

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final JwtUtils jwtUtils;
    private final AuditService auditService;
    private final ClientIpResolver clientIpResolver;

    /**
     * Concurrent refreshes (e.g. two browser tabs waking up together) legitimately present
     * the same token twice within a few seconds. Inside this window a rotated token is
     * accepted once more instead of being treated as theft.
     */
    @Value("${app.jwt.refresh-reuse-grace-seconds:20}")
    private long reuseGraceSeconds = 20;

    public record IssuedToken(String token, UUID familyId) {}

    @Transactional
    public IssuedToken issue(User user, UserDetails userDetails, UUID familyId) {
        String tokenId = UUID.randomUUID().toString();
        String jwt = jwtUtils.generateRefreshToken(userDetails, user.getTokenVersion(), tokenId);
        UUID family = familyId != null ? familyId : UUID.randomUUID();

        HttpServletRequest request = currentRequest();
        RefreshToken record = RefreshToken.builder()
                .user(user)
                .tokenHash(hash(tokenId))
                .familyId(family)
                .expiresAt(LocalDateTime.now().plusNanos(jwtUtils.getRefreshExpirationMs() * 1_000_000L))
                .createdIp(request != null ? clientIpResolver.resolve(request) : null)
                .userAgent(request != null ? truncate(request.getHeader("User-Agent"), 255) : null)
                .build();
        refreshTokenRepository.save(record);
        return new IssuedToken(jwt, family);
    }

    /**
     * Validates a presented refresh token and marks it consumed. Returns the record so the
     * caller can issue the successor in the same family. Must run in a transaction that is
     * NOT rolled back on rejection so that reuse revocations persist.
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public RefreshToken consume(String refreshJwt) {
        String tokenId = jwtUtils.getTokenId(refreshJwt);
        if (tokenId == null) {
            throw new BadCredentialsException("Refresh token is not registered");
        }

        RefreshToken record = refreshTokenRepository.findByTokenHash(hash(tokenId))
                .orElseThrow(() -> new BadCredentialsException("Refresh token is not registered"));

        if (record.isExpired()) {
            throw new BadCredentialsException("Refresh token has expired");
        }

        if (record.isRevoked()) {
            boolean rotatedRecently = REASON_ROTATED.equals(record.getRevokeReason())
                    && record.getRevokedAt().isAfter(LocalDateTime.now().minusSeconds(reuseGraceSeconds));
            if (rotatedRecently) {
                log.info("[AUTH] Concurrent refresh within grace window for family {}", record.getFamilyId());
                return record;
            }

            handleReuse(record);
            throw new BadCredentialsException("Refresh token reuse detected. All sessions have been revoked.");
        }

        record.setRevokedAt(LocalDateTime.now());
        record.setRevokeReason(REASON_ROTATED);
        refreshTokenRepository.save(record);
        return record;
    }

    @Transactional
    public void linkSuccessor(RefreshToken previous, String successorJwt) {
        String successorId = jwtUtils.getTokenId(successorJwt);
        refreshTokenRepository.findByTokenHash(hash(successorId)).ifPresent(next -> {
            previous.setReplacedById(next.getId());
            refreshTokenRepository.save(previous);
        });
    }

    @Transactional
    public void revokeAllForUser(User user, String reason) {
        refreshTokenRepository.revokeAllForUser(user.getId(), LocalDateTime.now(), reason);
    }

    private void handleReuse(RefreshToken record) {
        User user = record.getUser();
        refreshTokenRepository.revokeFamily(record.getFamilyId(), LocalDateTime.now(), REASON_REUSE_DETECTED);
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);

        log.warn("[SECURITY] REFRESH_TOKEN_REUSE_DETECTED user={} family={}", user.getEmail(), record.getFamilyId());
        auditService.log("REFRESH_TOKEN_REUSE_DETECTED", "USER", user.getId().toString(),
                "A previously rotated refresh token was replayed. All sessions revoked as a precaution.",
                user.getEmail(), user.getRole().name());
    }

    /** Housekeeping: drop long-expired rows so the table stays small. */
    @Scheduled(cron = "${app.jwt.refresh-cleanup-cron:0 30 3 * * ?}")
    @Transactional
    public void purgeExpired() {
        int removed = refreshTokenRepository.deleteExpiredBefore(LocalDateTime.now().minusDays(1));
        if (removed > 0) {
            log.info("[AUTH] Purged {} expired refresh tokens", removed);
        }
    }

    static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }
}

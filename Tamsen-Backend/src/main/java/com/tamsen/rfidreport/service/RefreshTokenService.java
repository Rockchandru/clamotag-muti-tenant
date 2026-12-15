package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RefreshTokenService — FIXED complete version.
 *
 * ISSUES WITH ORIGINAL CONCEPT (and how they are fixed here):
 *
 * Issue 1 — No revocation flag
 *   Old: deleting the row was the only way to revoke.
 *   Fix: is_revoked flag added. Token can be invalidated without deleting the record.
 *   This lets audit trail see "this token was revoked at X time".
 *
 * Issue 2 — No expiry check on use
 *   Old: validateToken(token) only checks JWT signature, not DB expiry.
 *   Fix: DB expiry_date is also checked. Even if JWT is valid, DB expiry wins.
 *
 * Issue 3 — Multiple active tokens per user (no limit)
 *   Old: unlimited refresh tokens per user — one per device.
 *   Fix: max 5 active tokens per user. Oldest is revoked when limit exceeded.
 *   This prevents token hoarding after many logins.
 *
 * Issue 4 — No last_used_at tracking
 *   Old: no way to know if a token is being actively used.
 *   Fix: last_used_at updated on every refresh call.
 *   Enables "inactive session" detection.
 *
 * Issue 5 — Expired tokens never cleaned up (table grows forever)
 *   Old: no cleanup job.
 *   Fix: @Scheduled cleanup runs daily, removes tokens expired > 7 days ago.
 *
 * CORRECT REFRESH TOKEN FLOW:
 *   1. Login  → generate accessToken (15min) + refreshToken (7 days) → save to DB
 *   2. Access expired → POST /auth/refresh-token { refreshToken }
 *   3. Server validates: JWT signature ✓ + DB exists ✓ + not revoked ✓ + not expired ✓
 *   4. Update last_used_at → generate new accessToken → return
 *   5. Logout → set is_revoked=true on all user's tokens (or specific device)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository         userRepository;
    private final JwtUtil                jwtUtil;
    private final AuditService           auditService;

    private static final int MAX_ACTIVE_TOKENS_PER_USER = 5;

    // ─────────────────────────────────────────────────────────────
    // SAVE NEW REFRESH TOKEN
    // ─────────────────────────────────────────────────────────────

    /**
     * Called at login. Saves the refresh token to DB.
     * Enforces MAX_ACTIVE_TOKENS_PER_USER per user.
     */
    @Transactional
    public RefreshToken saveRefreshToken(User user, String token,
                                         String deviceInfo, Date expiryDate) {
        // Enforce max active tokens per user
        List<RefreshToken> activeTokens = refreshTokenRepository
                .findActiveTokensByUserId(user.getId());

        if (activeTokens.size() >= MAX_ACTIVE_TOKENS_PER_USER) {
            // Revoke oldest token (sorted by issued_at ASC)
            activeTokens.stream()
                    .min(Comparator.comparing(RefreshToken::getCreatedAt))
                    .ifPresent(oldest -> {
                        oldest.setIsRevoked(true);
                        oldest.setRevokedAt(LocalDateTime.now());
                        refreshTokenRepository.save(oldest);
                        log.info("Revoked oldest refresh token for userId={} (limit={})",
                                user.getId(), MAX_ACTIVE_TOKENS_PER_USER);
                    });
        }

        RefreshToken rt = RefreshToken.builder()
                .token(token)
                .user(user)
                .deviceInfo(deviceInfo != null ? deviceInfo : "unknown")
                .expiryDate(expiryDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .isRevoked(false)
                .build();

        return refreshTokenRepository.save(rt);
    }

    // ─────────────────────────────────────────────────────────────
    // VALIDATE + USE REFRESH TOKEN
    // ─────────────────────────────────────────────────────────────

    /**
     * Full validation of a refresh token.
     * Returns the associated User if valid.
     * Throws 401 with specific reason if invalid.
     */
    @Transactional
    public User validateAndUse(String token) {
        // Step 1: JWT signature check
        if (!jwtUtil.validateToken(token)) {
            log.warn("Refresh token failed JWT validation");
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TOKEN-401",
                    "Refresh token signature is invalid or malformed. Please log in again.");
        }

        // Step 2: DB existence check
        RefreshToken stored = refreshTokenRepository.findByToken(token)
                .orElseThrow(() -> {
                    log.warn("Refresh token not found in DB — may have been cleaned up");
                    return new CustomMessageException(HttpStatus.UNAUTHORIZED, "TOKEN-401",
                            "Refresh token not recognized. Please log in again.");
                });

        // Step 3: Revocation check
        if (Boolean.TRUE.equals(stored.getIsRevoked())) {
            log.warn("Attempt to use REVOKED refresh token userId={}", stored.getUser().getId());
            // Security: if a revoked token is being used, revoke ALL tokens for this user
            // (could indicate token theft)
            revokeAllForUser(stored.getUser().getId(), "Revoked token reuse detected");
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TOKEN-401",
                    "This session has been revoked. All sessions have been terminated for "
                            + "security. Please log in again.");
        }

        // Step 4: DB expiry check (even if JWT says valid)
        if (stored.getExpiryDate() != null
                && stored.getExpiryDate().isBefore(LocalDateTime.now())) {
            log.info("Refresh token expired for userId={}", stored.getUser().getId());
            stored.setIsRevoked(true);
            stored.setRevokedAt(LocalDateTime.now());
            refreshTokenRepository.save(stored);
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TOKEN-401",
                    "Your session has expired. Please log in again.");
        }

        // Step 5: User still active check
        User user = stored.getUser();
        if (user == null || !User.Status.ACTIVE.equals(user.getStatus())) {
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TOKEN-401",
                    "Your account is inactive. Please contact your administrator.");
        }

        // Update last_used_at
        stored.setLastUsedAt(LocalDateTime.now());
        refreshTokenRepository.save(stored);

        log.debug("Refresh token validated for userId={}", user.getId());
        return user;
    }

    // ─────────────────────────────────────────────────────────────
    // REVOKE
    // ─────────────────────────────────────────────────────────────

    /**
     * Revoke a single token (used on logout for specific device).
     */
    @Transactional
    public void revokeToken(String token) {
        refreshTokenRepository.findByToken(token).ifPresent(rt -> {
            rt.setIsRevoked(true);
            rt.setRevokedAt(LocalDateTime.now());
            refreshTokenRepository.save(rt);
            log.info("Refresh token revoked for userId={}", rt.getUser().getId());
        });
    }

    /**
     * Revoke ALL tokens for a user (used on logout-all-devices or security event).
     */
    @Transactional
    public void revokeAllForUser(Long userId, String reason) {
        List<RefreshToken> active = refreshTokenRepository.findActiveTokensByUserId(userId);
        LocalDateTime now = LocalDateTime.now();
        active.forEach(rt -> {
            rt.setIsRevoked(true);
            rt.setRevokedAt(now);
        });
        refreshTokenRepository.saveAll(active);
        log.info("Revoked {} refresh tokens for userId={} reason='{}'",
                active.size(), userId, reason);

        auditService.log(AuditLog.Action.TOKEN_REVOKE, "USER", userId,
                null, Map.of("revokedCount", active.size(), "reason", reason),
                "All sessions revoked: " + reason);
    }

    // ─────────────────────────────────────────────────────────────
    // CLEANUP JOB
    // ─────────────────────────────────────────────────────────────

    /**
     * Scheduled cleanup — runs every day at 2 AM.
     * Deletes refresh tokens that:
     *   - Are revoked AND older than 7 days, OR
     *   - Are expired (expiry_date < now) AND older than 7 days
     *
     * This prevents the refresh_tokens table from growing indefinitely.
     */
    @Scheduled(cron = "0 0 2 * * ?")  // 2:00 AM daily
    @Transactional
    public void cleanupExpiredTokens() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(7);
        int deleted = refreshTokenRepository.deleteExpiredAndRevokedBefore(cutoff);
        log.info("Refresh token cleanup: deleted {} expired/revoked tokens older than {}",
                deleted, cutoff);
    }

    // ─────────────────────────────────────────────────────────────
    // ACTIVE SESSION LIST (for user dashboard)
    // ─────────────────────────────────────────────────────────────

    /**
     * Returns active sessions for a user (for "logged-in devices" feature).
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getActiveSessions(Long userId) {
        return refreshTokenRepository.findActiveTokensByUserId(userId)
                .stream()
                .map(rt -> {
                    Map<String, Object> session = new LinkedHashMap<>();
                    session.put("deviceInfo",  rt.getDeviceInfo());
                    session.put("lastUsedAt",  rt.getLastUsedAt());
                    session.put("createdAt",   rt.getCreatedAt());
                    session.put("expiresAt",   rt.getExpiryDate());
                    return session;
                })
                .collect(Collectors.toList());
    }
}
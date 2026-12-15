package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * RefreshToken — UPDATED entity.
 *
 * New fields added:
 *   is_revoked    — explicit revocation flag (prevents deleted-row race condition)
 *   revoked_at    — timestamp of revocation
 *   last_used_at  — tracks when token was last used for refresh
 *   device_info   — browser/app identifier from User-Agent header
 *
 * These fields are required by RefreshTokenService for full
 * validation, revocation, and session tracking.
 */
@Entity
@Table(name = "refresh_tokens",
        indexes = {
                @Index(name = "idx_rt_token",      columnList = "token"),
                @Index(name = "idx_rt_user_active", columnList = "user_id, is_revoked"),
                @Index(name = "idx_rt_expiry",      columnList = "expiry_date, is_revoked")
        })
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The raw JWT refresh token string
    /*@Column(name = "token", nullable = false, unique = true, length = 500)
    private String token;*/


    @Lob
    @Column(name = "token", nullable = false, columnDefinition = "TEXT")
    private String token;

    // Which user this token belongs to
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // When this token expires (mirrors JWT exp claim + stored for DB-level enforcement)
    @Column(name = "expiry_date")
    private LocalDateTime expiryDate;

    // ── NEW FIELDS ────────────────────────────────────────────────

    // Explicit revocation (logout, security event, password change)
    @Column(name = "is_revoked", nullable = false)
    @Builder.Default
    private Boolean isRevoked = false;

    // When was it revoked
    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    // Last time this token was used to get a new access token
    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    // Device/browser identifier from User-Agent header
    @Column(name = "device_info", length = 500)
    private String deviceInfo;

    // Audit
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        if (isRevoked == null) isRevoked = false;
    }
}
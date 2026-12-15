package com.tamsen.rfidreport.model;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * AuditLog — records every significant state change in the system.
 *
 * Populated by AuditService which is called from all controllers
 * (or via Spring AOP aspect for zero boilerplate).
 *
 * Table: audit_logs
 */
@Entity
@Table(name = "audit_logs")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── Who ─────────────────────────────────────────────────────
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "username", length = 150)
    private String username;          // snapshot

    @Column(name = "user_type", length = 50)
    private String userType;

    // ── Scope ────────────────────────────────────────────────────
    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "company_id")
    private Long companyId;

    // ── What ─────────────────────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 50)
    private Action action;

    @Column(name = "entity_type", nullable = false, length = 100)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    // ── Diff ─────────────────────────────────────────────────────
    // ── FIX: use TEXT instead of JSON for MariaDB ──────────────────────
    // Stores JSON as a text string. No cast(? as json) syntax needed.
    @Column(name = "old_value", columnDefinition = "longtext")
    private String oldValueJson;

    @Column(name = "new_value", columnDefinition = "longtext")
    private String newValueJson;
    // ── Context ──────────────────────────────────────────────────
    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "notes", length = 500)
    private String notes;

    // ── When ─────────────────────────────────────────────────────
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    // ── Action enum ───────────────────────────────────────────────
    public enum Action {
        CREATE, UPDATE, DELETE,
        ACTIVATE, DEACTIVATE,
        LOGIN, LOGOUT,
        PERMISSION_CHANGE,
        ROLE_ASSIGN, ROLE_REMOVE,
        PASSWORD_CHANGE,
        TOKEN_REFRESH, TOKEN_REVOKE
    }
}
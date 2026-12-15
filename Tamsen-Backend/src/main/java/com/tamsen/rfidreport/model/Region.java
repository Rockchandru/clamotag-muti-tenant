package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Region entity — sits between Tenant and Company.
 *
 * Hierarchy: Tenant → Region → Company → Branch → User
 *
 * One Tenant can have many Regions (India, UAE, etc.)
 * Each Region can have many Companies.
 * region_id is nullable on Company for backward compatibility.
 *
 * Safe delete rule:
 *   Cannot delete a region if companies still linked to it.
 *   Remove all companies from region first, then delete region.
 */
@Entity
@Table(
        name = "regions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_region_code_tenant",
                        columnNames = {"tenant_id", "region_code"})
        },
        indexes = {
                @Index(name = "idx_region_tenant",      columnList = "tenant_id"),
                @Index(name = "idx_region_code",        columnList = "region_code"),
                @Index(name = "idx_region_tenant_status", columnList = "tenant_id,status")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Region {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── Parent Tenant ─────────────────────────────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    // ── Identity ──────────────────────────────────────────────────────
    /** Short code unique within tenant — e.g. "INDIA", "UAE" */
    @Column(name = "region_code", nullable = false, length = 50)
    private String regionCode;

    /** Display name — e.g. "India Region", "UAE Region" */
    @Column(name = "region_name", nullable = false, length = 100)
    private String regionName;

    @Column(length = 300)
    private String description;

    // ── Status ────────────────────────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.ACTIVE;

    public enum Status { ACTIVE, INACTIVE }

    // ── Soft delete ───────────────────────────────────────────────────
    @Column(name = "deleted_at", nullable = true)
    private LocalDateTime deletedAt;

    // ── Audit columns ─────────────────────────────────────────────────
    @Column(name = "created_by", nullable = true)
    private Long createdBy;

    @Column(name = "updated_by", nullable = true)
    private Long updatedBy;

    @Column(name = "deleted_by", nullable = true)
    private Long deletedBy;

    // ── Timestamps ────────────────────────────────────────────────────
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist  protected void onCreate() { createdAt = updatedAt = LocalDateTime.now(); }
    @PreUpdate   protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}
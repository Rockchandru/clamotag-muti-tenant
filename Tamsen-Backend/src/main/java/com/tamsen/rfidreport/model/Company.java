package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Company entity — updated with region FK.
 *
 * Hierarchy: Tenant → Region → Company → Branch → User
 *
 * region_id is nullable for backward compatibility with
 * existing companies that were created before the Region layer.
 */
@Entity
@Table(
        name = "companies",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_company_code_tenant",
                        columnNames = {"tenant_id", "company_code"})
        },
        indexes = {
                @Index(name = "idx_company_tenant",         columnList = "tenant_id"),
                @Index(name = "idx_company_region",         columnList = "region_id"),
                @Index(name = "idx_company_code",           columnList = "company_code"),
                @Index(name = "idx_company_tenant_status",  columnList = "tenant_id,status"),
                @Index(name = "idx_company_region_status",  columnList = "region_id,status"),
                @Index(name = "idx_company_deleted_at",     columnList = "deleted_at")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── Parent Tenant ─────────────────────────────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    /**
     * Parent Region (optional for backward compat).
     * When set: Tenant → Region → Company
     * When null: Tenant → Company (legacy behaviour, still works)
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "region_id", nullable = true)
    private Region region;

    // ── Identity ──────────────────────────────────────────────────────
    @Column(name = "company_code", nullable = false, length = 50)
    private String companyCode;

    @Column(name = "company_name", nullable = false, length = 200)
    private String companyName;

    @Column(length = 300)
    private String description;

    // ── Contact ───────────────────────────────────────────────────────
    @Column(length = 150)
    private String email;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(length = 300)
    private String address;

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
    @Column(name = "created_by", nullable = true) private Long createdBy;
    @Column(name = "updated_by", nullable = true) private Long updatedBy;
    @Column(name = "deleted_by", nullable = true) private Long deletedBy;

    // ── Timestamps ────────────────────────────────────────────────────
    @Column(nullable = false, updatable = false) private LocalDateTime createdAt;
    @Column(nullable = false)                    private LocalDateTime updatedAt;

    // ── Helpers ───────────────────────────────────────────────────────
    public Long getRegionId() {
        return region != null ? region.getId() : null;
    }

    @PrePersist protected void onCreate() { createdAt = updatedAt = LocalDateTime.now(); }
    @PreUpdate  protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}
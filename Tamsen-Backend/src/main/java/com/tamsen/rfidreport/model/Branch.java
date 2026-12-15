package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Branch entity — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #8  — Added deletedAt for proper soft delete (was only using status string)
 *  FIX #9  — Added createdBy, updatedBy, deletedBy audit columns
 *  FIX #7  — Added composite index (tenant_id, company_id, status)
 */
@Entity
@Table(name = "branches",
        indexes = {
                @Index(name = "idx_branch_tenant",          columnList = "tenant_id"),
                @Index(name = "idx_branch_company",         columnList = "company_id"),
                // FIX #7 — composite index for common filtered queries
                @Index(name = "idx_branch_company_status",  columnList = "company_id,status"),
                @Index(name = "idx_branch_tenant_company",  columnList = "tenant_id,company_id")
        })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── Parent relationships ──────────────────────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = true)
    private Company company;

    // ── Fields ────────────────────────────────────────────────────────
    @Column(nullable = false, length = 150)
    private String branchName;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String state;

    @Column(length = 300)
    private String address;

    @Column(length = 20)
    private String contactPhone;

    @Column(length = 20)
    @Builder.Default
    private String status = "ACTIVE"; // "ACTIVE" | "INACTIVE"

    // ── FIX #8: Proper soft delete — deletedAt timestamp ─────────────
    @Column(name = "deleted_at", nullable = true)
    private LocalDateTime deletedAt;

    // ── FIX #9: Audit columns ─────────────────────────────────────────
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

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}






















/*
package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "branches",
        indexes = { @Index(name = "idx_branch_tenant", columnList = "tenant_id") })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(nullable = false, length = 150)
    private String branchName;       // "Adyar Clinic"

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String state;

    @Column(length = 300)
    private String address;

    @Column(length = 20)
    private String contactPhone;

    @Column(length = 20)
    @Builder.Default
    private String status = "ACTIVE"; // "ACTIVE" | "INACTIVE"

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }
    @PreUpdate  protected void onUpdate() { this.updatedAt = LocalDateTime.now(); }
}*/

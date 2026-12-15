// ================================================================
// FILE: model/TenantSuperAdmin.java
// ================================================================
package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "tenant_super_admins",
        indexes = {
                @Index(name = "idx_tsa_tenant", columnList = "tenant_id"),
                @Index(name = "idx_tsa_user",   columnList = "user_id")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TenantSuperAdmin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false, unique = true)
    private Tenant tenant;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist protected void onCreate() { createdAt = LocalDateTime.now(); }
}



































/*
package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

*/
/**
 * TENANT SUPER ADMIN MAPPING
 *
 * Tracks which User is the Super Admin of which Tenant.
 * One-to-one: each Tenant has exactly ONE Super Admin.
 *
 * This is the authoritative record for "who is Super Admin of Tenant X".
 * The referenced User will have user_type = SUPER_ADMIN and tenant_id = this tenant.
 *//*

@Entity
@Table(
        name = "tenant_super_admins",
        indexes = {
                @Index(name = "idx_tsa_tenant", columnList = "tenant_id"),
                @Index(name = "idx_tsa_user",   columnList = "user_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantSuperAdmin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    */
/**
     * The tenant this Super Admin belongs to.
     * Unique: one Super Admin per tenant.
     *//*

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false, unique = true)
    private Tenant tenant;

    */
/**
     * The User record that acts as Super Admin.
     * user_type = SUPER_ADMIN, tenant = this tenant.
     *//*

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}*/

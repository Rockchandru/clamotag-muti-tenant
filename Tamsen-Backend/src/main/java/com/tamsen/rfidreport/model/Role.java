// ================================================================
// FILE: model/Role.java  — FINAL REFACTORED
// ================================================================

package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Role entity — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #19 — Added company_id column for company-scoped roles
 *  FIX #7  — Added composite index (tenant_id, company_id)
 *
 * Scope rules:
 *  company_id = NULL  → tenant-wide role, visible to all companies in the tenant
 *  company_id = X     → company-scoped role, visible only within company X
 */
@Entity
@Table(
        name = "roles",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_role_tenant_company",
                        columnNames = {"tenant_id", "company_id", "role_name"})
        },
        indexes = {
                @Index(name = "idx_role_tenant",         columnList = "tenant_id"),
                @Index(name = "idx_role_name",           columnList = "role_name"),
                @Index(name = "idx_role_company",        columnList = "company_id"),
                // FIX #7 — composite index for company-scoped role lookups
                @Index(name = "idx_role_tenant_company", columnList = "tenant_id,company_id")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // NULL for MASTERADMIN global role; set for all other roles
    @Column(name = "tenant_id", nullable = true)
    private Long tenantId;

    /**
     * FIX #19: company_id for company-scoped roles.
     * NULL  = tenant-wide role (all companies in tenant can use it)
     * Set   = role belongs to this specific company only
     */
    @Column(name = "company_id", nullable = true)
    private Long companyId;

    @Column(name = "role_name", nullable = false, length = 100)
    private String roleName;

    @Column(length = 255)
    private String description;

    @Column(name = "created_date")
    private LocalDate createdDate;

    @Column(name = "status", length = 20)
    @Builder.Default
    private String status = "Active";

    // true = auto-generated system role — cannot be deleted or modified
    @Column(name = "is_system_role")
    @Builder.Default
    private Boolean isSystemRole = false;

    @OneToMany(mappedBy = "role", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    @OneToMany(mappedBy = "role", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<RolePermission> rolePermissions = new HashSet<>();

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Role r)) return false;
        return id != null && id.equals(r.id);
    }
    @Override public int hashCode() { return getClass().hashCode(); }
}






































/*
package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(
        name = "roles",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_role_tenant", columnNames = {"tenant_id", "role_name"})
        },
        indexes = {
                @Index(name = "idx_role_tenant",  columnList = "tenant_id"),
                @Index(name = "idx_role_name",    columnList = "role_name")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // NULL only for MASTERADMIN global role; every other role must have a tenant
    @Column(name = "tenant_id", nullable = true)
    private Long tenantId;

    @Column(name = "role_name", nullable = false, length = 100)
    private String roleName;

    @Column(length = 255)
    private String description;

    @Column(name = "created_date")
    private LocalDate createdDate;

    @Column(name = "status", length = 20)
    @Builder.Default
    private String status = "Active";

    // true = auto-generated system role (MASTERADMIN, SUPERADMIN) — cannot be deleted
    @Column(name = "is_system_role")
    @Builder.Default
    private Boolean isSystemRole = false;

    @OneToMany(mappedBy = "role", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    @OneToMany(mappedBy = "role", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<RolePermission> rolePermissions = new HashSet<>();

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Role r)) return false;
        return id != null && id.equals(r.id);
    }
    @Override public int hashCode() { return getClass().hashCode(); }
}

*/




































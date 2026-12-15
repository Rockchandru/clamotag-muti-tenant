package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * User entity — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #2  — branch_id now stored as Long FK (was Integer)
 *  FIX #7  — composite indexes (company_id,status), (tenant_id,company_id,user_type)
 *  FIX #9  — createdBy, updatedBy, deletedBy audit columns
 */
@Entity
@Table(
        name = "users",
        indexes = {
                @Index(name = "idx_user_username",           columnList = "username"),
                @Index(name = "idx_user_email",              columnList = "email"),
                @Index(name = "idx_user_tenant",             columnList = "tenant_id"),
                @Index(name = "idx_user_company",            columnList = "company_id"),
                @Index(name = "idx_user_type",               columnList = "user_type"),
                // FIX #7 — composite indexes
                @Index(name = "idx_user_tenant_type",        columnList = "tenant_id,user_type"),
                @Index(name = "idx_user_company_type",       columnList = "company_id,user_type"),
                @Index(name = "idx_user_company_status",     columnList = "company_id,status"),
                @Index(name = "idx_user_tenant_company_type",columnList = "tenant_id,company_id,user_type"),
                @Index(name = "idx_user_branch",             columnList = "branch_id"),
                @Index(name = "idx_user_region",             columnList = "region_id")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    public enum UserType { MASTERADMIN, SUPERADMIN, COMPANY_ADMIN, BRANCH_MANAGER, USER }
    public enum Status    { ACTIVE, INACTIVE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── User type ─────────────────────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(name = "user_type", nullable = false, length = 20)
    @Builder.Default
    private UserType userType = UserType.USER;

    // ── Tenant (nullable for MASTERADMIN only) ────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = true)
    @JsonIgnore
    private Tenant tenant;

    // ── Company (null for MASTERADMIN and SUPERADMIN) ─────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = true)
    @JsonIgnore
    private Company company;


    // ── Region (optional) ───────────────────────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "region_id", nullable = true)
    @JsonIgnore
    private Region region;

    // ── Credentials ───────────────────────────────────────────────────
    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @Column(nullable = false)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String passwordHash;

    @Column(length = 150)
    private String fullName;

    @Column(unique = true, length = 120)
    private String email;

    @Column(name = "generated_password", length = 255)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String generatedPassword;

    // ── Branch assignment ─────────────────────────────────────────────
    // FIX #2 — changed from Integer to Long to properly match branch PK type
    @Column(name = "branch_id")
    private Long branch_id;

    @Column(length = 10)
    private String branch_access;

    @Column
    private Integer created_by;

    @Column(name = "is_super_admin")
    @Builder.Default
    private Boolean isSuperAdmin = false;

    @Column(name = "selected_role_id")
    private Integer selectedRoleId;

    @Column(name = "preferences", columnDefinition = "json")
    @Convert(converter = com.tamsen.rfidreport.util.MapToJsonConverter.class)
    @Builder.Default
    private Map<String, Object> preferences = new HashMap<>();

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id", referencedColumnName = "id")
    private Staff staff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Status status = Status.ACTIVE;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonIgnore
    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<UserPermission> permissions = new HashSet<>();

    // ── FIX #9: Audit columns ─────────────────────────────────────────
    @Column(name = "created_by_user_id", nullable = true)
    private Long createdByUserId;

    @Column(name = "updated_by_user_id", nullable = true)
    private Long updatedByUserId;

    @Column(name = "deleted_by_user_id", nullable = true)
    private Long deletedByUserId;

    // ── Timestamps ────────────────────────────────────────────────────
    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column(nullable = true)
    private LocalDateTime deletedAt;

    @Column(length = 600)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String refresh_token;

    // ── Helpers ───────────────────────────────────────────────────────
    public String getClientCode() {
        if (tenant != null && tenant.getClientCode() != null) return tenant.getClientCode();
        return (staff != null) ? staff.getClientCode() : null;
    }

    public Long getTenantId() { return (tenant  != null) ? tenant.getId()  : null; }
    public Long getCompanyId(){ return (company != null) ? company.getId() : null; }

    // add region
    public Long getRegionId() {
        return (region != null) ? region.getId() : null;
    }

    public boolean isMasterAdmin()   { return UserType.MASTERADMIN.equals(this.userType); }
    public boolean isSuperAdminUser(){ return UserType.SUPERADMIN.equals(this.userType); }
    public boolean isCompanyAdmin()  { return UserType.COMPANY_ADMIN.equals(this.userType); }
    public boolean isBranchManager() { return UserType.BRANCH_MANAGER.equals(this.userType); }

    @PrePersist
    protected void onCreate() {
        this.createdAt  = LocalDateTime.now();
        this.updatedAt  = LocalDateTime.now();
        this.isSuperAdmin = UserType.SUPERADMIN.equals(this.userType)
                || UserType.MASTERADMIN.equals(this.userType);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt  = LocalDateTime.now();
        this.isSuperAdmin = UserType.SUPERADMIN.equals(this.userType)
                || UserType.MASTERADMIN.equals(this.userType);
    }
}






















/*

package com.tamsen.rfidreport.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Entity
@Table(
        name = "users",
        indexes = {
                @Index(name = "idx_user_username",    columnList = "username"),
                @Index(name = "idx_user_email",       columnList = "email"),
                @Index(name = "idx_user_tenant",      columnList = "tenant_id"),
                @Index(name = "idx_user_type",        columnList = "user_type"),
                @Index(name = "idx_user_tenant_type", columnList = "tenant_id,user_type")
        }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    public enum UserType { MASTERADMIN, SUPERADMIN, USER }
    public enum Status    { ACTIVE, INACTIVE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── User type ─────────────────────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(name = "user_type", nullable = false, length = 20)
    @Builder.Default
    private UserType userType = UserType.USER;

    // ── Tenant (nullable only for MASTERADMIN) ────────────────────────
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = true)
    @JsonIgnore
    private Tenant tenant;

    // ── Credentials ───────────────────────────────────────────────────
    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String passwordHash;

    @Column(length = 150)
    private String fullName;

    @Column(unique = true, length = 120)
    private String email;

    // ── Used once: plain-text password returned after SUPERADMIN creation
    // Cleared after first display. Never stored permanently in production.
    @Column(name = "generated_password", length = 255)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String generatedPassword;

    // ── Legacy fields ─────────────────────────────────────────────────
    @Column
    private Integer branch_id;
    @Column(length = 10)
    private String branch_access;
    @Column
    private Integer created_by;

    // ── Legacy super admin flag (kept for JWT filter backward compat) ──
    @Column(name = "is_super_admin")
    @Builder.Default
    private Boolean isSuperAdmin = false;

    @Column(name = "selected_role_id")
    private Integer selectedRoleId;

    @Column(name = "preferences", columnDefinition = "json")
    @Convert(converter = com.tamsen.rfidreport.util.MapToJsonConverter.class)
    @Builder.Default
    private Map<String, Object> preferences = new HashMap<>();

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id", referencedColumnName = "id")
    private Staff staff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Status status = Status.ACTIVE;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonIgnore
    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnore
    @Builder.Default
    private Set<UserPermission> permissions = new HashSet<>();

    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime updatedAt;
    @Column(nullable = true)
    private LocalDateTime deletedAt;

    @Column(length = 600)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String refresh_token;

    // ── Helpers ───────────────────────────────────────────────────────
    public String getClientCode() {
        if (tenant != null && tenant.getClientCode() != null) return tenant.getClientCode();
        return (staff != null) ? staff.getClientCode() : null;
    }

    public Long getTenantId() {
        return (tenant != null) ? tenant.getId() : null;
    }

    public boolean isMasterAdmin() { return UserType.MASTERADMIN.equals(this.userType); }
    public boolean isSuperAdminUser() { return UserType.SUPERADMIN.equals(this.userType); }

    @PrePersist
    protected void onCreate() {
        this.createdAt  = LocalDateTime.now();
        this.updatedAt  = LocalDateTime.now();
        this.isSuperAdmin = UserType.SUPERADMIN.equals(this.userType)
                || UserType.MASTERADMIN.equals(this.userType);
    }
    @PreUpdate
    protected void onUpdate() {
        this.updatedAt  = LocalDateTime.now();
        this.isSuperAdmin = UserType.SUPERADMIN.equals(this.userType)
                || UserType.MASTERADMIN.equals(this.userType);
    }
}
*/



























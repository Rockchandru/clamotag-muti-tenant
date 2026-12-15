// ================================================================
// FILE: model/Tenant.java  — UPDATED (added primaryBranchName)
// ================================================================
package com.tamsen.rfidreport.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "tenants",
        indexes = { @Index(name = "idx_tenant_code", columnList = "tenantCode") }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Tenant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String tenantCode;

    @Column(nullable = false, length = 200)
    private String hospitalName;

    @Column(length = 150)
    private String email;

    @Column(length = 20)
    private String contactPhone;

    @Column(name = "client_code", unique = true, length = 50)
    private String clientCode;

    @Column(length = 300)
    private String address;

    // NEW: primary branch name entered at tenant creation
    @Column(name = "primary_branch_name", length = 200)
    private String primaryBranchName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.ACTIVE;

    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime updatedAt;
    @Column
    private LocalDateTime deletedAt;

    public enum Status { ACTIVE, INACTIVE }

    @PrePersist  protected void onCreate() { createdAt = updatedAt = LocalDateTime.now(); }
    @PreUpdate   protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}































/*
package com.tamsen.rfidreport.model;


import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "tenants", indexes = {
        @Index(name = "idx_tenant_code", columnList = "tenantCode")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Tenant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String tenantCode;          // e.g. "APOLLO", "FORTIS"

    @Column(nullable = false, length = 200)
    private String hospitalName;        // e.g. "Apollo Hospitals"

    @Column(length = 150)
    private String email;

    @Column(length = 20)
    private String contactPhone;

    @Column(name = "client_code")
    private String clientCode;

    @Column(length = 300)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.ACTIVE;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column
    private LocalDateTime deletedAt;    // soft delete

    public enum Status {
        ACTIVE, INACTIVE
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}*/

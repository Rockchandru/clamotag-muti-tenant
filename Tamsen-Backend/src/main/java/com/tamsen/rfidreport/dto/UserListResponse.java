package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * UserListResponse — updated with companyId and companyName fields.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserListResponse {

    private Long   id;
    private String username;
    private String fullName;
    private String email;

    // ── Role ──────────────────────────────────────────────────────────
    private String role;
    private Long   roleId;

    // ── Tenant scope ──────────────────────────────────────────────────
    private Long   tenantId;
    private String tenantName;
    private String clientCode;

    // ── Company scope — NEW ───────────────────────────────────────────
    private Long   companyId;
    private String companyName;

    // ── Status / Type ─────────────────────────────────────────────────
    private String status;
    private String userType;

    private LocalDateTime createdAt;
}
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/**
 * LoginResponse — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #2  — branchId added for BRANCH_MANAGER scope in response
 *  FIX #13 — companyId and companyName confirmed present
 *
 * Field matrix:
 *  MASTERADMIN    : accessToken, userType, clientCode="MASTER"
 *  SUPERADMIN     : + tenantId, hospitalName
 *  COMPANY_ADMIN  : + companyId, companyName
 *  BRANCH_MANAGER : + companyId, companyName, branchId
 *  USER/STAFF     : + companyId, companyName, branchId (if assigned)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {

    private String  accessToken;
    private String  refreshToken;
    private String  tokenType = "Bearer";
    private String  message;
    private String  clientCode;
    private Integer selectedRoleId;
    private List<RoleDto>  roles;
    private List<String>   permissions;
    private Boolean hideScreen;
    private Boolean isSuperAdmin;
    private String  userType;
    private String  username;

    // ── Tenant scope ─────────────────────────────────────────────
    private Long    tenantId;
    private String  hospitalName;

    // ── Company scope ─────────────────────────────────────────────
    private Long    companyId;
    private String  companyName;

    // ── Region scope ─────────────────────────────────────────────
    private Long    regionId;
    private String  regionName;

    // ── Branch scope (FIX #2) ─────────────────────────────────────
    private Long    branchId;


    private  List<UserModuleAccessDTO> modules;


    public LoginResponse(String accessToken, String refreshToken,
                         String message, String clientCode,
                         Integer selectedRoleId) {
        this.accessToken    = accessToken;
        this.refreshToken   = refreshToken;
        this.message        = message;
        this.clientCode     = clientCode;
        this.selectedRoleId = selectedRoleId;
        this.tokenType      = "Bearer";
    }
}





























/*
// ================================================================
// FILE: dto/LoginResponse.java  (existing + userType)
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data @NoArgsConstructor @AllArgsConstructor
public class LoginResponse {
    private String  accessToken;
    private String  refreshToken;
    private String  tokenType = "Bearer";
    private String  message;
    private String  clientCode;
    private Integer selectedRoleId;
    private List<RoleDto>  roles;
    private List<String>   permissions;
    private Boolean hideScreen;
    private Boolean isSuperAdmin;
    private String  userType;
    private Long    tenantId;
    private String  hospitalName;
    private String username;

    public LoginResponse(String accessToken, String refreshToken,
                         String message, String clientCode, Integer selectedRoleId) {
        this.accessToken    = accessToken;
        this.refreshToken   = refreshToken;
        this.message        = message;
        this.clientCode     = clientCode;
        this.selectedRoleId = selectedRoleId;
        this.tokenType      = "Bearer";
    }
}*/

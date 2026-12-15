// ================================================================
// FILE: dto/TenantCreateResponse.java
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.Builder;
import lombok.Data;

/**
 * Returned immediately after tenant creation.
 * Contains auto-generated SuperAdmin credentials — show once, store securely.
 */
@Data
@Builder
public class TenantCreateResponse {

    // Tenant info
    private Long   tenantId;
    private String tenantCode;
    private String hospitalName;
    private String clientCode;          // auto-generated unique code
    private String status;

    // Auto-generated SuperAdmin credentials (SHOW ONCE)
    private String superAdminUsername;  // format: superadmin_tenantname
    private String superAdminPassword;  // auto-generated secure password
    private String superAdminRole;      // "SUPERADMIN"

    // First branch info
    private Long   branchId;
    private String branchName;          // = primaryBranchName

    private String message;
}
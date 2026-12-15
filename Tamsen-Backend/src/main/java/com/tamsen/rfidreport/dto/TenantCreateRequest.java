// ================================================================
// FILE: dto/TenantCreateRequest.java
// ================================================================
package com.tamsen.rfidreport.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Request to create a new Tenant.
 * MASTERADMIN only.
 * primaryBranchName is MANDATORY — becomes the first branch of this tenant.
 */
@Data
public class TenantCreateRequest {

    @NotBlank(message = "Tenant code is required")
    private String tenantCode;          // e.g. "APOLLO"

    @NotBlank(message = "Hospital name is required")
    private String hospitalName;        // e.g. "Apollo Hospitals"

    @NotBlank(message = "Primary branch name is required")
    private String primaryBranchName;   // e.g. "Chennai Main Branch" — MANDATORY

    private String email;
    private String contactPhone;
    private String address;
    private String city;
    private String state;
}
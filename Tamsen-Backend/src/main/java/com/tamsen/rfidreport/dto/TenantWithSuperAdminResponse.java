// ================================================================
// FILE: dto/TenantWithSuperAdminResponse.java
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data @Builder
public class TenantWithSuperAdminResponse {
    private Long   tenantId;
    private String tenantCode;
    private String hospitalName;
    private String email;
    private String contactPhone;
    private String address;
    private String clientCode;
    private String status;
    private String primaryBranchName;
    private LocalDateTime createdAt;
    private SuperAdminResponse superAdmin;
    private boolean hasSuperAdmin;
}
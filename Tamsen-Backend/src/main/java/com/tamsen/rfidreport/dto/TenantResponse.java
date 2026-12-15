// ================================================================
// FILE: dto/TenantResponse.java  (existing, keep)
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class TenantResponse {
    private Long   id;
    private String tenantCode;
    private String hospitalName;
    private String email;
    private String contactPhone;
    private String address;
    private String status;
    private String clientCode;
    private String primaryBranchName;
    private boolean hasSuperAdmin;
    private LocalDateTime createdAt;
}
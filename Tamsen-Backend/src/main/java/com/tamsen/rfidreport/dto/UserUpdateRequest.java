// ================================================================
// FILE: dto/UserUpdateRequest.java  (existing, keep)
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class UserUpdateRequest {
    private String fullName;
    private String email;
    private Long   roleId;
    private String status;
    // RBAC-002: re-derive region when company changes
    private Long   companyId;
}
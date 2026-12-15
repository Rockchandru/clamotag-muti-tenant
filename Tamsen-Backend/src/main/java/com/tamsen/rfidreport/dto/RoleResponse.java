// ================================================================
// FILE: dto/RoleResponse.java  (existing + tenantId, isSystemRole)
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDate;

@Data @AllArgsConstructor @NoArgsConstructor @Builder
public class RoleResponse {
    private Long      id;
    private String    roleName;
    private String    description;
    private String    status;
    private LocalDate createdDate;
    private Long      tenantId;
    private Boolean   isSystemRole;
}
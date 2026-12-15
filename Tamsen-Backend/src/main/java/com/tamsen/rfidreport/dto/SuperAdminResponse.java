// ================================================================
// FILE: dto/SuperAdminResponse.java
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data @Builder
public class SuperAdminResponse {
    private Long   userId;
    private String username;
    private String email;
    private String fullName;
    private String status;
    private Long   tenantId;
    private String tenantCode;
    private String hospitalName;
    private LocalDateTime createdAt;
}
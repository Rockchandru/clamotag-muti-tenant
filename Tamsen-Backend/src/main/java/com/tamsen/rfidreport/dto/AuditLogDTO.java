package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// ─────────────────────────────────────────────────────────────────
// DTO — field names match the frontend AuditEntry interface exactly
// ─────────────────────────────────────────────────────────────────
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public  class AuditLogDTO {
    private Long   id;
    private Long   userId;
    private String username;
    private String userType;
    private Long   tenantId;
    private Long   companyId;
    private String action;
    private String entityType;
    private Long   entityId;
    /** Parsed from oldValueJson — frontend expects Record<string,any> | null */
    private Object oldValue;
    /** Parsed from newValueJson — frontend expects Record<string,any> | null */
    private Object newValue;
    private String ipAddress;
    private String userAgent;
    private String notes;
    private LocalDateTime createdAt;
}

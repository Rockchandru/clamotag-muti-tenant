package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * RegionResponse — returned by all Region API endpoints.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegionResponse {

    private Long   id;
    private String regionCode;
    private String regionName;
    private String description;
    private String status;

    // ── Parent Tenant info ────────────────────────────────────────────
    private Long   tenantId;
    private String tenantCode;
    private String hospitalName;

    // ── Counts (filled on demand) ─────────────────────────────────────
    private Long companyCount;

    private LocalDateTime createdAt;
}
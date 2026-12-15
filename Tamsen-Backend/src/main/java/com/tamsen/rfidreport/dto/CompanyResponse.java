package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompanyResponse {

    private Long   id;
    private String companyCode;
    private String companyName;
    private String description;
    private String email;
    private String contactPhone;
    private String address;
    private String status;

    // Parent info
    private Long   tenantId;
    private String tenantCode;
    private String hospitalName;

    // Counts (optional, filled on demand)
    private Long branchCount;
    private Long userCount;

    // ── Region info (new) ─────────────────────────────────────────────
    private Long   regionId;
    private String regionName;

    private LocalDateTime createdAt;
}
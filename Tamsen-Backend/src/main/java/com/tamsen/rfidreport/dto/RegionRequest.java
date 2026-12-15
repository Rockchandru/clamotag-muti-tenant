package com.tamsen.rfidreport.dto;

import lombok.*;

/**
 * RegionRequest — used for create and update.
 */
@Data
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor

public class RegionRequest {

    /** Short unique code within tenant — e.g. "INDIA", "UAE" */
    private String regionCode;

    /** Display name — e.g. "India Region", "UAE Region" */
    private String regionName;

    private String description;

    /** "ACTIVE" | "INACTIVE" — used for update only */
    private String status;

    /** Required only when MASTERADMIN calls the global endpoint */
    private Long tenantId;
}
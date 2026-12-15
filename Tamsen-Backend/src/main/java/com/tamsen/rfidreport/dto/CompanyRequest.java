package com.tamsen.rfidreport.dto;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CompanyRequest {

    @NotBlank(message = "Company code is required")
    private String companyCode;

    @NotBlank(message = "Company name is required")
    private String companyName;

    private String description;
    private String email;
    private String contactPhone;
    private String address;

    /**
     * Optional — links this company to a region.
     * If supplied, region must belong to the same tenant.
     */
    private Long regionId;

    /** Only required when MASTERADMIN calls the global endpoint */
    private Long tenantId;

    private String status; // "ACTIVE" | "INACTIVE"
}
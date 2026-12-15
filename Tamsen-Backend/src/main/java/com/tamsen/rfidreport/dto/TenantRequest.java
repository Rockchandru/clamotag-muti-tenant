
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class TenantRequest {
    private String tenantCode;
    private String hospitalName;
    private String email;
    private String contactPhone;
    private String address;
    private String clientCode;
    private String status;
    private String primaryBranchName;
    private String city;
    private String state;

}
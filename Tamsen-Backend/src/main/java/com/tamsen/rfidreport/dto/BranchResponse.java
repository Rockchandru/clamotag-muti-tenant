
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class BranchResponse {
    private Long   id;
    private String branchName;
    private String city;
    private String state;
    private String address;
    private String contactPhone;
    private Long   tenantId;
    private String hospitalName;
    private String status;
    private LocalDateTime createdAt;
}
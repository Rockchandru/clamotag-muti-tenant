package com.tamsen.rfidreport.dto;

import lombok.Data;

/**
 * BranchRequest — updated with companyId field.
 * companyId is required for all new branch creation under the Tenant → Company → Branch hierarchy.
 */
@Data
public class BranchRequest {

        private String branchName;
        private String city;
        private String state;
        private String address;
        private String contactPhone;
        private String status;

        /** Required for company-scoped branch creation */
        private Long companyId;

        /** Required only when MASTERADMIN creates a branch globally */
        private Long tenantId;
}
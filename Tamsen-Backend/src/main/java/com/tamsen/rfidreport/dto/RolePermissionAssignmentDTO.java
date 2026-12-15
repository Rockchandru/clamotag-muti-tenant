package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public class RolePermissionAssignmentDTO {
        private Long id;
        private boolean create;
        private boolean edit;
        private boolean delete;
        private boolean view;
        private boolean allowAll;

    }


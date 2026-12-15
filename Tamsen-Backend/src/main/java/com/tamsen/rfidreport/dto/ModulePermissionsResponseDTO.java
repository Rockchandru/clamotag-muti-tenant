package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
    @NoArgsConstructor
    @AllArgsConstructor
    public class ModulePermissionsResponseDTO {
        private Long moduleId;
        private String moduleName;


    // ── NEW flat flags ──────────────────────────────
    private boolean canCreate;
    private boolean canEdit;
    private boolean canDelete;
    private boolean canView;
    private boolean canAll;

    // kept for backward compat — now always a single summary row  -- at the login only asigned module with permisions only .
        private List<RolePermissionAssignmentDTO> permissions;

    }

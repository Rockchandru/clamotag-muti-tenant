package com.tamsen.rfidreport.dto;


import lombok.*;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ModulePermissionsUpdateDTO {
    private Long moduleId;


    // ── NEW flat flags ──────────────────────────────
    private boolean canCreate;
    private boolean canEdit;
    private boolean canDelete;
    private boolean canView;
    private boolean canAll;




//  kept for backward compat — backend ignores this list now

    private List<PermissionUpdateDTO> permissions;
}

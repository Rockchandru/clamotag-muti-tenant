package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder

public class PermissionsDTO {
    private Long id;
    @JsonProperty("permission_name") // ensures snake_case in JSON private String permissionName;
    private String permissionName;
    private String description;

    // Flags for UI checkboxes
    private boolean create;
    private boolean edit;
    private boolean delete;
    private boolean view;
    private boolean allowAll;

}

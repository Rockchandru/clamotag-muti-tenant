package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModuleWithPermissionsDTO {
    private Long id;
    private String module_name;
    private String description;
    private List<PermissionsDTO> permissions;
}
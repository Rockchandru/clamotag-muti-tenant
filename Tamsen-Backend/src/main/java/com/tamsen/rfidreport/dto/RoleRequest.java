// ================================================================
// FILE: dto/RoleRequest.java  (existing, keep)
// ================================================================
package com.tamsen.rfidreport.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Data @NoArgsConstructor @AllArgsConstructor
public class RoleRequest {
    private String       roleName;
    private String       description;
    private Set<Integer> permissions = new HashSet<>();
    private LocalDate    createdDate;
    private String       status;
}
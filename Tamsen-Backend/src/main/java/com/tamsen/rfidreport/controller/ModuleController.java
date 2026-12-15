package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.model.RfidModule;
import com.tamsen.rfidreport.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.tamsen.rfidreport.repository.ModuleRepository;
import java.util.List;

/**
 * ModuleController — SECURED version.
 *
 * CRITICAL BUG FIXED:
 *   Original had ZERO @PreAuthorize annotations.
 *   Any authenticated user (staff, USER role) could:
 *     - GET all modules/permissions
 *     - POST create new modules
 *     - PUT update permissions
 *     - DELETE any module
 *   This is a major security vulnerability — now fully secured.
 *
 * Access rules:
 *   READ  (allmodules, allmodulespermissions) → MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
 *   WRITE (add, update, delete, permissions)  → MASTERADMIN, SUPERADMIN only
 */
@RestController
@RequestMapping("/api/module")
@RequiredArgsConstructor
@Slf4j
public class ModuleController {

    private final ModuleRepository moduleRepository;
    private final AuthService      authService;

    /**
     * GET /api/module/allmodules
     * Simple module list — id + name only (no permissions detail).
     * Used by Role Management dropdowns.
     *
     * Response 200:
     * { "success": true, "data": [
     *   { "id": 1, "module_name": "lead_module", "description": "Lead Module" }
     * ]}
     */
    @GetMapping("/allmodules")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ModuleDTO>>> getModules() {
        log.debug("GET /allmodules");
        List<ModuleDTO> dtos = moduleRepository.findAll().stream()
                .map(e -> {
                    ModuleDTO m = new ModuleDTO();
                    m.setId(e.getId());
                    m.setDescription(e.getDescription());
                    m.setModule_name(e.getModuleName());
                    return m;
                }).toList();
        return ResponseEntity.ok(ApiResponse.ok("Modules fetched", dtos));
    }

    /**
     * GET /api/module/allmodulespermissions
     * Full module + permission matrix.
     * Used by Role Management permission matrix modal.
     *
     * Response 200:
     * { "success": true, "data": [
     *   { "id": 1, "description": "Lead Module",
     *     "permissions": [
     *       { "id": 1, "permissionName": "create_lead", "create": true, ... }
     *     ]}
     * ]}
     */
    @GetMapping("/allmodulespermissions")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ModuleWithPermissionsDTO>>> getModulesWithPermissions() {
        log.debug("GET /allmodulespermissions");
        return ResponseEntity.ok(
                ApiResponse.ok("Modules with permissions fetched",
                        authService.getAllModulesWithPermissions()));
    }

    /**
     * POST /api/module/add-module
     * Creates a new system module. Name is snake_case normalized.
     * Access: MASTERADMIN, SUPERADMIN only.
     *
     * Request: { "description": "Patient Records" }
     * Response 201: created module
     * Response 409: duplicate module name
     */
    @PostMapping("/add-module")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RfidModule>> addModule(
            @RequestBody ModuleWithPermissionsDTO request) {
        log.info("Creating module: description='{}'", request.getDescription());
        RfidModule module = authService.addModule(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Module created successfully", module));
    }

    /**
     * PUT /api/module/update-module/{id}
     * Access: MASTERADMIN, SUPERADMIN only.
     *
     * Request: { "description": "Lead Module v2" }
     * Response 200: updated module | 404: not found
     */
    @PutMapping("/update-module/{id}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<RfidModule>> updateModule(
            @PathVariable Long id,
            @RequestBody ModuleWithPermissionsDTO request) {
        log.info("Updating module id={}", id);
        return ResponseEntity.ok(
                ApiResponse.ok("Module updated", authService.updateModule(id, request)));
    }

    /**
     * DELETE /api/module/delete-module/{id}
     * BLOCKED if permissions are still linked to this module (409).
     * Access: MASTERADMIN, SUPERADMIN only.
     *
     * Response 200: deleted | 409: has linked permissions | 404: not found
     */
    @DeleteMapping("/delete-module/{id}")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteModule(@PathVariable Long id) {
        log.info("Deleting module id={}", id);
        authService.deleteModule(id);
        return ResponseEntity.ok(ApiResponse.ok("Module deleted successfully", null));
    }

    /**
     * PUT /api/module/permissions
     * Bulk update permissions across all modules.
     * Access: MASTERADMIN, SUPERADMIN only.
     *
     * Request: [{ "moduleId": 1, "permissions": [{ "id": 1, "create": true, ... }] }]
     * Response 200: list of updated permissions
     */
    @PutMapping("/permissions")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<List<PermissionsDTO>>> updateAllModulesPermissions(
            @RequestBody List<ModulePermissionsUpdateDTO> updates) {
        log.info("Bulk updating permissions for {} modules", updates.size());
        return ResponseEntity.ok(
                ApiResponse.ok("Permissions updated",
                        authService.updateAllModulesPermissions(updates)));
    }
}

















/*
    @GetMapping("/allmodulespermissions")
    public ResponseEntity<List<ModuleWithPermissionsDTO>> getModulesWithPermissions() {
        List<RfidModule> modules = moduleRepository.findAllWithPermissions();

        List<ModuleWithPermissionsDTO> moduleWithPermissionsDTOS =
                modules.stream()
                        .map(module -> {
                            ModuleWithPermissionsDTO dto = new ModuleWithPermissionsDTO();
                            dto.setId(module.getId());
                            dto.setDescription(module.getDescription());
                            dto.setModule_name(module.getModuleName());

                            List<PermissionsDTO> permissionDTOS =
                                    module.getPermissions().stream()
                                            .map(p -> PermissionsDTO.builder()
                                                    .id(p.getId())
                                                    .permissionName(p.getPermissionName()) // use camelCase in DTO
                                                    .description(p.getDescription())
                                                    .create(p.getPermissionType() == PermissionType.CREATE)
                                                    .edit(p.getPermissionType() == PermissionType.EDIT)
                                                    .delete(p.getPermissionType() == PermissionType.DELETE)
                                                    .view(p.getPermissionType() == PermissionType.VIEW)
                                                    .allowAll(p.getPermissionType() == PermissionType.ALLOW_ALL)
                                                    .build())
                                            .toList();

                            dto.setPermissions(permissionDTOS);
                            return dto;
                        })
                        .toList();

        return ResponseEntity.ok(moduleWithPermissionsDTOS);
    }

*/

 /*
    @GetMapping("/allmodulespermissions")
    public ResponseEntity<List<ModuleWithPermissionsDTO>> getModulesWithPermissions() {

        List<RfidModule> modules = moduleRepository.findAllWithPermissions();

        List<ModuleWithPermissionsDTO> moduleWithPermissionsDTOS =
                modules.stream()
                        .map(e -> {
                            ModuleWithPermissionsDTO m1 = new ModuleWithPermissionsDTO();
                            m1.setId(e.getId());
                            m1.setDescription(e.getDescription());
                            m1.setModule_name(e.getModuleName());

                            List<PermissionsDTO> permissionDTOS =
                                    e.getPermissions()
                                            .stream()
                                            .map(p -> new PermissionsDTO.builder())

                                                    p.getId(),
                                                    p.getDescription(),
                                                    p.getPermissionName()
                                            ))
                                            .toList();

                            m1.setPermissions(permissionDTOS);
                            return m1;
                        })
                        .toList();
        return ResponseEntity.ok(moduleWithPermissionsDTOS);
    }
    }
*/


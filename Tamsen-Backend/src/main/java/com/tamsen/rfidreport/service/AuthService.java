// ================================================================
// FILE: service/AuthService.java  — FINAL (Login + Role management)
// ================================================================

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * AuthService — FINAL complete version.
 *
 * Fixes applied:
 *  FIX #2  — branchId embedded in JWT for BRANCH_MANAGER users
 *  FIX #6  — role hierarchy validated via AuthorizationService
 *  FIX #11 — SUPERADMIN company switching handled gracefully
 *  FIX #13 — companyId + companyName in LoginResponse
 *  FIX #19 — role soft-delete blocks if permissions assigned
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final UserRepository             userRepository;
    private final RoleRepository             roleRepository;
    private final PermissionRepository       permissionRepository;
    private final UserRoleRepository         userRoleRepository;
    private final StaffRepository            staffRepository;
    private final UserPermissionRepository   userPermissionRepository;
    private final ModuleRepository           moduleRepository;
    private final RolePermissionRepository   rolePermissionRepository;
    private final TenantRepository           tenantRepository;
    private final RefreshTokenRepository     refreshTokenRepository;
    private final PasswordEncoder            passwordEncoder;
    private final JwtUtil                    jwtUtil;
    private final ClientRepository           clientRepository;
    private final AuthorizationService       authorizationService;   // FIX #6 #15


    // ═══════════════════════════════════════════════════════════════
    // LOGIN
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public LoginResponse login(LoginRequest req, String userAgent) {

        log.info("Login attempt: identifier='{}' clientCode='{}'",
                req.getUsername(), req.getClientCode());

        validateLoginRequest(req);

        String identifier = req.getUsername().trim();

        // 1. Find user
        Optional<User> optUser = findUserByIdentifier(identifier);
        if (optUser.isEmpty()) {
            log.warn("User not found: '{}'", identifier);
            return null;
        }
        User user = optUser.get();

        // 2. Password check
        if (!passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            log.warn("Wrong password for: '{}'", identifier);
            return null;
        }

        // 3. Account active check
        if (!User.Status.ACTIVE.equals(user.getStatus())) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403",
                    "Your account is inactive. Contact your administrator to re-activate it.");
        }

        User.UserType userType = user.getUserType();

        // 4. Type-specific validation
        switch (userType) {

            case MASTERADMIN -> {
                log.info("MASTERADMIN login: userId={}", user.getId());
            }

            case SUPERADMIN -> {
                if (req.getClientCode() == null || req.getClientCode().isBlank())
                    throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                            "Client Code is required for Super Admin login.");

                if (user.getTenant() == null)
                    throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR,
                            "LOGIN-500",
                            "Super Admin has no tenant assigned. Contact Master Admin.");

                if (!req.getClientCode().trim().equals(user.getTenant().getClientCode())) {
                    throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "LOGIN-401",
                            "Invalid Client Code. It does not match this organisation's "
                                    + "registered client code.");
                }

                if (!Tenant.Status.ACTIVE.equals(user.getTenant().getStatus()))
                    throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                            "Your organisation account is inactive. Contact Master Admin.");
            }

            case COMPANY_ADMIN, BRANCH_MANAGER, USER -> {
                if (req.getClientCode() == null || req.getClientCode().isBlank())
                    throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                            "Client Code is required.");

                String resolvedClientCode = user.getClientCode();
                if (resolvedClientCode == null ||
                        !req.getClientCode().trim().equalsIgnoreCase(resolvedClientCode)) {
                    throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "LOGIN-401",
                            "Invalid Client Code.");
                }

                if (user.getTenant() != null &&
                        !Tenant.Status.ACTIVE.equals(user.getTenant().getStatus()))
                    throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                            "Your organisation account is inactive.");

                // Company active check
                if (user.getCompany() != null &&
                        Company.Status.INACTIVE.equals(user.getCompany().getStatus())) {
                    throw new CustomMessageException(HttpStatus.FORBIDDEN, "COMPANY-403",
                            "Your company '" + user.getCompany().getCompanyName()
                                    + "' is inactive. Contact your Super Admin.");
                }
            }
        }

        // 5. Load roles and permissions
        Hibernate.initialize(user.getUserRoles());
        Optional.ofNullable(user.getUserRoles())
                .orElse(Collections.emptySet()).forEach(ur -> {
                    if (ur.getRole() != null) {
                        Hibernate.initialize(ur.getRole().getRolePermissions());
                        Optional.ofNullable(ur.getRole().getRolePermissions())
                                .orElse(Collections.emptySet())
                                .forEach(rp -> Hibernate.initialize(rp.getPermission()));
                    }
                });

        List<Role> assignedRoles = getRolesForUser(user.getId());

        List<RoleDto> roleDtos = assignedRoles.stream()
                .map(r -> new RoleDto(r.getId(), r.getRoleName()))
                .collect(Collectors.toList());

        Set<String> permissionSet = new LinkedHashSet<>();
        Optional.ofNullable(user.getUserRoles())
                .orElse(Collections.emptySet()).stream()
                .map(UserRole::getRole).filter(Objects::nonNull)
                .flatMap(r -> Optional.ofNullable(r.getRolePermissions())
                        .orElse(Collections.emptySet()).stream())
                .map(RolePermission::getPermission).filter(Objects::nonNull)
                .map(Permission::getPermissionName)
                .forEach(permissionSet::add);
        List<String> permissions = new ArrayList<>(permissionSet);

        // 6. Determine active role
        Integer activeRoleId = determineActiveRoleId(req, user, assignedRoles);
        if (activeRoleId == null && !assignedRoles.isEmpty())
            activeRoleId = assignedRoles.get(0).getId().intValue();

        // RBAC-006: Non-MASTERADMIN users MUST have at least one active role to login
        if (!User.UserType.MASTERADMIN.equals(userType) && assignedRoles.isEmpty()) {
            log.warn("Login denied — no active roles: userId={} userType={}", user.getId(), userType);
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Login denied — you have no active roles assigned. "
                            + "Contact your administrator to assign an active role.");
        }

        if (activeRoleId == null && !User.UserType.MASTERADMIN.equals(userType)
                && !assignedRoles.isEmpty()) {
            LoginResponse promptResp = new LoginResponse();
            promptResp.setMessage("Select role");
            promptResp.setRoles(roleDtos);
            promptResp.setClientCode(req.getClientCode());
            return promptResp;
        }

        // 7. Resolve scope identifiers
        Long   tenantId   = user.getTenantId();
        Long regionId = user.getRegionId();
        String tenantCode = user.getTenant() != null
                ? user.getTenant().getTenantCode() : null;
        String clientCode = req.getClientCode();

        Long   companyId   = user.getCompanyId();
        String companyCode = user.getCompany() != null
                ? user.getCompany().getCompanyCode() : null;

        // FIX #2: resolve branchId for BRANCH_MANAGER and scoped USERs
        Long branchId = null;
        if (user.getBranch_id() != null) {
            branchId = user.getBranch_id();
        }

        // 8. Generate JWT
        String accessToken;

        switch (userType) {
            case MASTERADMIN -> {
                accessToken = jwtUtil.generateMasterAdminToken(
                        user.getId(), user.getUsername());
                clientCode = "MASTER";
            }
            case SUPERADMIN -> {
                accessToken = jwtUtil.generateSuperAdminToken(
                        user.getId(), user.getUsername(),
                        tenantId, tenantCode,
                        user.getTenant().getClientCode(),
                        activeRoleId, permissions);
                clientCode = user.getTenant().getClientCode();
            }
            case COMPANY_ADMIN -> {
                accessToken = jwtUtil.generateCompanyAdminToken(
                        user.getId(), user.getUsername(),
                        tenantId, tenantCode, user.getClientCode(),
                        companyId, companyCode,regionId,
                        activeRoleId, permissions );
            }
            case BRANCH_MANAGER -> {
                // FIX #2: dedicated BRANCH_MANAGER token with branchId
                accessToken = jwtUtil.generateBranchManagerToken(
                        user.getId(), user.getUsername(),
                        tenantId, tenantCode, user.getClientCode(),
                        companyId, companyCode,
                        branchId,
                        activeRoleId, permissions);
            }
            default -> {
                // USER, STAFF, NURSE
                List<String> roleNames = assignedRoles.stream()
                        .map(Role::getRoleName).collect(Collectors.toList());
                accessToken = jwtUtil.generateUserToken(
                        user.getId(), user.getUsername(), roleNames,
                        tenantId, tenantCode, user.getClientCode(),
                        companyId, companyCode,
                        branchId,regionId,
                        activeRoleId, permissions);
            }
        }

        /*// 9. Refresh token
        String refreshTokenStr = jwtUtil.generateRefreshToken(
                user.getId(), user.getUsername());
        Date refreshExpiry = jwtUtil.getExpiration(refreshTokenStr);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setToken(refreshTokenStr);
        refreshToken.setUser(user);
        refreshToken.setDeviceInfo(userAgent != null ? userAgent : "unknown-device");
        try {
           // refreshToken.setExpiryDate(LocalDateTime.now());      // newly added after the refreshtoken implementation completed throw the error

            refreshToken.setExpiryDate(refreshExpiry.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
        } catch (Exception ignored) {}
        refreshTokenRepository.save(refreshToken);*/

        // 9. Save refresh token with CORRECT expiry from JWT
        String refreshTokenStr = jwtUtil.generateRefreshToken(
                user.getId(), user.getUsername());

        // Read the real expiry from the JWT — generateRefreshToken() uses 7 days
        Date   refreshExpiry = jwtUtil.getExpiration(refreshTokenStr);
        LocalDateTime expiryDateTime = refreshExpiry
                .toInstant()
                .atZone(ZoneId.systemDefault())  // ← import java.time.ZoneId
                .toLocalDateTime();

        // RBAC-007: Resilient refresh token creation for concurrent logins
        RefreshToken refreshToken = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                RefreshToken rt = new RefreshToken();
                rt.setToken(refreshTokenStr);
                rt.setUser(user);
                rt.setDeviceInfo(userAgent != null ? userAgent : "unknown-device");
                rt.setExpiryDate(expiryDateTime);
                rt.setIsRevoked(false);
                refreshToken = refreshTokenRepository.save(rt);
                log.info("Refresh token saved: userId={} expiresAt={}", user.getId(), expiryDateTime);
                break;
            } catch (Exception ex) {
                log.warn("Refresh token save attempt {} failed for userId={}: {}",
                        attempt + 1, user.getId(), ex.getMessage());
                if (attempt == 2) {
                    // On final attempt, generate a new token and try once more
                    refreshTokenStr = jwtUtil.generateRefreshToken(user.getId(), user.getUsername());
                    refreshExpiry = jwtUtil.getExpiration(refreshTokenStr);
                    expiryDateTime = refreshExpiry.toInstant()
                            .atZone(ZoneId.systemDefault()).toLocalDateTime();
                    try {
                        RefreshToken rt = new RefreshToken();
                        rt.setToken(refreshTokenStr);
                        rt.setUser(user);
                        rt.setDeviceInfo(userAgent != null ? userAgent : "unknown-device");
                        rt.setExpiryDate(expiryDateTime);
                        rt.setIsRevoked(false);
                        refreshToken = refreshTokenRepository.save(rt);
                        log.info("Refresh token saved on retry: userId={}", user.getId());
                    } catch (Exception ex2) {
                        log.error("Refresh token save failed after retries for userId={}: {}",
                                user.getId(), ex2.getMessage());
                        throw new CustomMessageException(
                                HttpStatus.INTERNAL_SERVER_ERROR, "LOGIN-500",
                                "Session creation failed due to high load. Please try again.");
                    }
                }
            }
        }

        // 10. Persist selected role
        if (activeRoleId != null
                && !Objects.equals(user.getSelectedRoleId(), activeRoleId)) {
            user.setSelectedRoleId(activeRoleId);
            userRepository.save(user);
        }

        // 11. Build response
        Boolean hideScreen = parseHideScreen(user.getPreferences());

        LoginResponse resp = new LoginResponse();
        resp.setAccessToken(accessToken);
        resp.setRefreshToken(refreshTokenStr);
        resp.setUsername(user.getUsername());
        resp.setTokenType("Bearer");
        resp.setMessage("Login Success");
        resp.setClientCode(clientCode);
        resp.setSelectedRoleId(activeRoleId);
        resp.setRoles(roleDtos);
        resp.setPermissions(permissions);
        resp.setHideScreen(hideScreen != null ? hideScreen : false);
        resp.setIsSuperAdmin(User.UserType.SUPERADMIN.equals(userType)
                || User.UserType.MASTERADMIN.equals(userType));
        resp.setUserType(userType.name());
        resp.setRegionId(regionId);

        // this is the module login response implemented
        resp.setModules(buildModuleAccess(
                resp.getSelectedRoleId() != null ? resp.getSelectedRoleId().intValue() : null
        ));

        resp.setRegionName(
                user.getRegion() != null
                        ? user.getRegion().getRegionName()
                        : null
        );


        // Tenant info
        if (user.getTenant() != null) {
            resp.setTenantId(user.getTenant().getId());
            resp.setHospitalName(user.getTenant().getHospitalName());
        }

        // FIX #13: company info always populated
        if (user.getCompany() != null) {
            resp.setCompanyId(user.getCompany().getId());
            resp.setCompanyName(user.getCompany().getCompanyName());
        }

        // FIX #2: branchId in response for BRANCH_MANAGER
        resp.setBranchId(branchId);

        log.info("Login success: userId={} userType={} tenantId={} companyId={} branchId={}",
                user.getId(), userType, tenantId, companyId, branchId);

        return resp;
    }

    // ═══════════════════════════════════════════════════════════════
    // ROLE MANAGEMENT
    // ═══════════════════════════════════════════════════════════════

    public List<RoleResponse> getAllRoles() {
        Long tenantId = TenantContext.getTenantId();
        if (TenantContext.isMasterAdmin()) {
            return roleRepository.findAll().stream()
                    .map(this::mapRole).collect(Collectors.toList());
        }
        if (tenantId == null)
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401",
                    "Session expired. Please log in again.");
        return roleRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    public RoleResponse createRole(RoleRequest request) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null && !TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401",
                    "Session expired. Please log in again.");

        String normalized = toSnakeCase(request.getRoleName());
        if ("superadmin".equals(normalized) || "masteradmin".equals(normalized))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "'" + request.getRoleName() + "' is a reserved role name.");

        if (roleRepository.existsByRoleNameAndTenantId(normalized, tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Role '" + request.getRoleName() + "' already exists in your organisation.");

        Role role = new Role();
        role.setRoleName(normalized);
        role.setTenantId(tenantId);
        role.setDescription(request.getDescription());
        role.setStatus(request.getStatus() != null ? request.getStatus() : "Active");
        role.setIsSystemRole(false);
        role.setCreatedDate(request.getCreatedDate() != null
                ? request.getCreatedDate() : LocalDate.now());

        if (request.getPermissions() != null && !request.getPermissions().isEmpty()) {
            List<Permission> perms = permissionRepository.findAllById(
                    request.getPermissions().stream()
                            .map(Long::valueOf).collect(Collectors.toList()));
            Set<RolePermission> rps = perms.stream().map(p -> {
                RolePermission rp = new RolePermission();
                rp.setRole(role); rp.setPermission(p); return rp;
            }).collect(Collectors.toSet());
            role.setRolePermissions(rps);
        }
        return mapRole(roleRepository.save(role));
    }

    public RoleResponse updateRole(Long id, RoleRequest request) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + id + "."));

        // FIX #4: ownership check
        authorizationService.assertRoleOwnership(role);

        if (!TenantContext.isMasterAdmin()
                && Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "System role '" + role.getRoleName() + "' cannot be modified.");

        if (request.getRoleName() != null && !request.getRoleName().isBlank()) {
            String normalized = toSnakeCase(request.getRoleName());
            Long callerTenantId = TenantContext.getTenantId();
            roleRepository.findByRoleNameAndTenantId(normalized, callerTenantId)
                    .ifPresent(existing -> {
                        if (!existing.getId().equals(id))
                            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                                    "Role name '" + request.getRoleName()
                                            + "' is already in use.");
                    });
            role.setRoleName(normalized);
        }
        if (request.getDescription() != null) role.setDescription(request.getDescription());
        if (request.getStatus()      != null) role.setStatus(request.getStatus());
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void softDeleteRole(Long id) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + id + "."));

        authorizationService.assertRoleOwnership(role); // FIX #4

        if (Boolean.TRUE.equals(role.getIsSystemRole()) && !TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "System role '" + role.getRoleName() + "' cannot be deleted.");

        // FIX #19: block deletion if permissions are still assigned
        long permCount = rolePermissionRepository.findByRole_Id(id).size();
        if (permCount > 0)
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Cannot delete role '" + role.getRoleName() + "' — it has "
                            + permCount + " permission(s) assigned. "
                            + "Remove all permissions first via "
                            + "POST /api/auth/roles/" + id + "/permissions with body [].");

        role.setStatus("Inactive");
        roleRepository.save(role);
    }

    public RoleResponse restoreRole(Long id) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + id + "."));
        role.setStatus("Active");
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void updateRoleStatus(Long id, String status) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + id + "."));
        authorizationService.assertRoleOwnership(role); // FIX #4
        role.setStatus(status);
        roleRepository.save(role);
    }

    @Transactional
    public void hardDeleteRole(Long id) {
        authorizationService.requireMasterAdmin();
        roleRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<Role> getRolesForUser(Long userId) {
        List<Role> roles = roleRepository.findRolesByUserId(userId);
        if (roles == null) return Collections.emptyList();
        return roles.stream()
                .filter(r -> "Active".equalsIgnoreCase(r.getStatus()))
                .collect(Collectors.toList());
    }

    // ═══════════════════════════════════════════════════════════════
    // MODULE + PERMISSION MANAGEMENT (unchanged)
    // ═══════════════════════════════════════════════════════════════

    public RfidModule addModule(ModuleWithPermissionsDTO request) {
        String normalized = toSnakeCase(request.getDescription());
        moduleRepository.findByModuleName(normalized).ifPresent(m -> {
            throw new CustomMessageException(HttpStatus.CONFLICT, "MOD-409",
                    "Module '" + request.getDescription() + "' already exists.");
        });
        RfidModule module = new RfidModule();

        module.setModuleName(normalized);

        module.setDescription(request.getDescription());

        RfidModule saved = moduleRepository.save(module);

        createDefaultPermissions(saved);

        return saved;
    }

    private void createDefaultPermissions(RfidModule module) {

        createPermission(module, PermissionType.CREATE);

        createPermission(module, PermissionType.VIEW);

        createPermission(module, PermissionType.EDIT);

        createPermission(module, PermissionType.DELETE);

        createPermission(module, PermissionType.ALLOW_ALL);

    }

    private void createPermission(
            RfidModule module,
            PermissionType type
    ) {

        Permission permission = new Permission();

        permission.setRfidModule(module);

        permission.setPermissionType(type);

        permission.setPermissionName(
                type.name().toLowerCase()
                        + "_"
                        + module.getModuleName()
        );

        permission.setDescription(
                type.name()
                        + " "
                        + module.getDescription()
        );

        permissionRepository.save(permission);

    }

    public List<ModuleWithPermissionsDTO> getAllModulesWithPermissions() {
        return moduleRepository.findAllWithPermissions().stream().map(module -> {
            ModuleWithPermissionsDTO dto = new ModuleWithPermissionsDTO();
            dto.setId(module.getId());
            dto.setModule_name(module.getModuleName());
            dto.setDescription(module.getDescription());
            List<PermissionsDTO> permDtos = module.getPermissions().stream().map(p ->
                    PermissionsDTO.builder().id(p.getId())
                            .permissionName(p.getPermissionName())
                            .description(p.getDescription())
                            .create(p.getPermissionType() == PermissionType.CREATE)
                            .edit(p.getPermissionType() == PermissionType.EDIT)
                            .delete(p.getPermissionType() == PermissionType.DELETE)
                            .view(p.getPermissionType() == PermissionType.VIEW)
                            .allowAll(p.getPermissionType() == PermissionType.ALLOW_ALL)
                            .build()
            ).collect(Collectors.toList());
            dto.setPermissions(permDtos);
            return dto;
        }).collect(Collectors.toList());
    }

    public RfidModule updateModule(Long id, ModuleWithPermissionsDTO request) {
        RfidModule module = moduleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "MOD-404", "Module not found with id=" + id + "."));
        module.setModuleName(toSnakeCase(request.getDescription()));
        module.setDescription(request.getDescription());
        return moduleRepository.save(module);
    }

    public void deleteModule(Long id) {
        RfidModule module = moduleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "MOD-404", "Module not found with id=" + id + "."));
        List<Permission> linked = permissionRepository.findByRfidModule_Id(id);
        if (!linked.isEmpty())
            throw new CustomMessageException(HttpStatus.CONFLICT, "MOD-409",
                    "Cannot delete module '" + module.getDescription() + "' — it has "
                            + linked.size() + " permission(s) linked. "
                            + "Remove all permissions first.");
        moduleRepository.delete(module);
    }

    public List<PermissionsDTO> updateAllModulesPermissions(
            List<ModulePermissionsUpdateDTO> updates) {
        List<PermissionsDTO> response = new ArrayList<>();
        for (ModulePermissionsUpdateDTO moduleUpdate : updates) {
            for (PermissionUpdateDTO permUpdate : moduleUpdate.getPermissions()) {
                Permission permission = permissionRepository.findById(permUpdate.getId())
                        .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                                "PERM-404", "Permission not found with id="
                                + permUpdate.getId() + "."));
                response.add(PermissionsDTO.builder()
                        .id(permission.getId())
                        .permissionName(permission.getPermissionName())
                        .description(permission.getDescription())
                        .create(permUpdate.isCreate()).edit(permUpdate.isEdit())
                        .delete(permUpdate.isDelete()).view(permUpdate.isView())
                        .allowAll(permUpdate.isAllowAll()).build());
            }
        }
        return response;
    }
//  this is the role based asign the permisions so i change module based screen hide implemented below the code
   /* @Transactional(readOnly = true)
    public List<ModulePermissionsResponseDTO> getPermissionsForRole(Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId + "."));
        authorizationService.assertRoleOwnership(role); // FIX #4

        List<RfidModule> modules = moduleRepository.findAllWithPermissions();
        Set<Long> assigned = rolePermissionRepository.findByRole_Id(roleId).stream()
                .map(rp -> rp.getPermission().getId()).collect(Collectors.toSet());

        return modules.stream().map(m -> {
            ModulePermissionsResponseDTO dto = new ModulePermissionsResponseDTO();
            dto.setModuleId(m.getId());
            dto.setModuleName(m.getDescription() != null
                    ? m.getDescription() : m.getModuleName());
            List<RolePermissionAssignmentDTO> perms = m.getPermissions().stream().map(p -> {
                RolePermissionAssignmentDTO rp = new RolePermissionAssignmentDTO();
                rp.setId(p.getId());
                boolean has = assigned.contains(p.getId());
                rp.setCreate(p.getPermissionType() == PermissionType.CREATE && has);
                rp.setEdit(p.getPermissionType() == PermissionType.EDIT && has);
                rp.setDelete(p.getPermissionType() == PermissionType.DELETE && has);
                rp.setView(p.getPermissionType() == PermissionType.VIEW && has);
                rp.setAllowAll(p.getPermissionType() == PermissionType.ALLOW_ALL && has);
                return rp;
            }).collect(Collectors.toList());
            dto.setPermissions(perms);
            return dto;
        }).collect(Collectors.toList());
    }
*/
    // new module based screen hiding concept

    @Transactional(readOnly = true)
    public List<ModulePermissionsResponseDTO> getPermissionsForRole(Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId + "."));
        authorizationService.assertRoleOwnership(role);

        List<RfidModule> modules = moduleRepository.findAllWithPermissions();

        // All permission IDs currently assigned to this role
        Set<Long> assigned = rolePermissionRepository.findByRole_Id(roleId).stream()
                .map(rp -> rp.getPermission().getId())
                .collect(Collectors.toSet());

        return modules.stream().map(m -> {

            // Collapse all DB permission rows for this module into flat flags
            boolean canCreate = false;
            boolean canEdit   = false;
            boolean canDelete = false;
            boolean canView   = false;
            boolean canAll    = false;

            for (Permission p : m.getPermissions()) {
                if (!assigned.contains(p.getId())) continue;
                switch (p.getPermissionType()) {
                    case CREATE    -> canCreate = true;
                    case EDIT      -> canEdit   = true;
                    case DELETE    -> canDelete = true;
                    case VIEW      -> canView   = true;
                    case ALLOW_ALL -> canAll    = true;
                }
            }

            // Build one summary permission object
            RolePermissionAssignmentDTO summary = new RolePermissionAssignmentDTO();
            summary.setId(0L);
            summary.setCreate(canCreate);         // if comment will remove if need uncomment show the response like
            summary.setEdit(canEdit);              //for example module id 4 ;   module name is staff , canview =true , canedit=true , candelete=false ,canallowall=false
            summary.setDelete(canDelete);            // permissionid: 0 some thing repeate canview =true , canedit =true , etc  -- now this not come only truth only return it .
            summary.setView(canView);
            summary.setAllowAll(canAll);


            ModulePermissionsResponseDTO dto = new ModulePermissionsResponseDTO();
            dto.setModuleId(m.getId());
            dto.setModuleName(m.getDescription() != null
                    ? m.getDescription() : m.getModuleName());
            dto.setCanCreate(canCreate);
            dto.setCanEdit(canEdit);
            dto.setCanDelete(canDelete);
            dto.setCanView(canView);
            dto.setCanAll(canAll);
           // dto.setPermissions(List.of(summary));
            return dto;

        }).collect(Collectors.toList());
    }


    /**
     * Save/update permissions for a role.
     * To REMOVE ALL permissions (required before deleting a role),
     * call this with an empty list [].
     */
    /*@Transactional
    public void savePermissionsForRole(Long roleId,
                                       List<ModulePermissionsUpdateDTO> updates) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId + "."));
        authorizationService.assertRoleOwnership(role); // FIX #4

        for (ModulePermissionsUpdateDTO moduleUpdate : updates) {
            List<Permission> modulePermissions =
                    permissionRepository.findByRfidModule_Id(moduleUpdate.getModuleId());
            Map<Long, Permission> permMap = modulePermissions.stream()
                    .collect(Collectors.toMap(Permission::getId, p -> p));

            for (PermissionUpdateDTO pUpdate : moduleUpdate.getPermissions()) {
                Permission perm = permMap.get(pUpdate.getId());
                if (perm == null) continue;
                boolean assign = pUpdate.isCreate() || pUpdate.isEdit()
                        || pUpdate.isDelete() || pUpdate.isView() || pUpdate.isAllowAll();
                Optional<RolePermission> existing = rolePermissionRepository
                        .findByRole_IdAndPermission_Id(roleId, perm.getId());
                if (assign) {
                    if (existing.isEmpty()) {
                        RolePermission rp = new RolePermission();
                        rp.setRole(role); rp.setPermission(perm);
                        rolePermissionRepository.save(rp);
                    }
                } else {
                    existing.ifPresent(rolePermissionRepository::delete);
                }
            }
        }
    }*/


    @Transactional
    public void savePermissionsForRole(Long roleId,
                                       List<ModulePermissionsUpdateDTO> updates) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId + "."));
        authorizationService.assertRoleOwnership(role);

        // BUG-2 fix: the documented contract (delete-role 409 help text,
        // CompanyController/CompanyService/RegionController docs) says
        // "POST .../permissions with body [] clears permissions". An empty
        // (or null) update list previously looped zero times -> a no-op 200,
        // dead-ending the role-delete flow. Now it actually clears the role.
        if (updates == null || updates.isEmpty()) {
            List<RolePermission> existing = rolePermissionRepository.findByRole_Id(roleId);
            if (!existing.isEmpty()) {
                log.info("Clearing all permissions for role id={} ({}) per [] contract",
                        roleId, role.getRoleName());
                rolePermissionRepository.deleteAll(existing);
            }
            return;
        }

        for (ModulePermissionsUpdateDTO moduleUpdate : updates) {

            // Get ALL permission rows for this module from DB
            List<Permission> modulePermissions =
                    permissionRepository.findByRfidModule_Id(moduleUpdate.getModuleId());

            // Read flat flags from request
            boolean wantCreate = moduleUpdate.isCanCreate();
            boolean wantEdit   = moduleUpdate.isCanEdit();
            boolean wantDelete = moduleUpdate.isCanDelete();
            boolean wantView   = moduleUpdate.isCanView();
            boolean wantAll    = moduleUpdate.isCanAll();

            for (Permission perm : modulePermissions) {

                // Decide if this permission type should be assigned
                boolean shouldAssign = switch (perm.getPermissionType()) {
                    case CREATE    -> wantCreate || wantAll;
                    case EDIT      -> wantEdit   || wantAll;
                    case DELETE    -> wantDelete || wantAll;
                    case VIEW      -> wantView   || wantAll;
                    case ALLOW_ALL -> wantAll;
                };

                Optional<RolePermission> existing =
                        rolePermissionRepository
                                .findByRole_IdAndPermission_Id(roleId, perm.getId());

                if (shouldAssign) {
                    // Insert only if not already there
                    if (existing.isEmpty()) {
                        RolePermission rp = new RolePermission();
                        rp.setRole(role);
                        rp.setPermission(perm);
                        rolePermissionRepository.save(rp);
                    }
                } else {
                    // Remove if exists
                    existing.ifPresent(rolePermissionRepository::delete);
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // PREFERENCES
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public User updatePreferences(Long userId, Integer selectedRoleId,
                                  Boolean hideScreen) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "USER-404", "User not found with id=" + userId + "."));
        if (selectedRoleId != null) user.setSelectedRoleId(selectedRoleId);
        Map<String, Object> prefs = user.getPreferences() == null
                ? new HashMap<>() : new HashMap<>(user.getPreferences());
        if (hideScreen != null) prefs.put("hideScreen", hideScreen);
        user.setPreferences(prefs);
        return userRepository.save(user);
    }

    // ═══════════════════════════════════════════════════════════════
    // LEGACY: User registration (kept for backward compat)
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public User registerUser(RegisterRequest request) {
        if (userRepository.existsByUsername(request.getUsername())
                || userRepository.existsByEmail(request.getEmail()))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "User with this username or email already exists.");

        Role role = roleRepository.findById(request.getRoleId())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + request.getRoleId() + "."));

        Staff staff = Staff.builder()
                .firstName(request.getFirstName()).lastName(request.getLastName())
                .mobileNumber(request.getMobileNumber()).email(request.getPersonalEmail())
                .personalEmail(request.getPersonalEmail()).gender(request.getGender())
                .dateOfBirth(request.getDateOfBirth() != null
                        ? java.time.LocalDate.parse(request.getDateOfBirth()) : null)
                .currentArea(request.getCurrentArea())
                .currentCountry(request.getCurrentCountry())
                .currentState(request.getCurrentState())
                .currentCity(request.getCurrentCity())
                .emergencyNumber(request.getEmergencyNumber())
                .guardianName(request.getGuardianName())
                .currentPinCode(request.getCurrentPincode())
                .bloodGroup(request.getBloodGroup())
                .clientCode(request.getClientCode()).workStatus("Available")
                .build();
        staff = staffRepository.save(staff);

        User user = User.builder()
                .username(request.getUsername())
                .fullName(request.getFirstName() + " " + request.getLastName())
                .email(request.getEmail())
                .branch_access(request.getBranch_access())
                .branch_id(request.getBranch_id() != null
                        ? Long.valueOf(request.getBranch_id()) : null)
                .staff(staff)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .userType(User.UserType.USER)
                .build();
        userRepository.save(user);

        UserRole userRole = new UserRole();
        userRole.setUser(user); userRole.setRole(role);
        userRoleRepository.save(userRole);

        staff.setUser(user);
        staffRepository.save(staff);
        return user;
    }

    // ═══════════════════════════════════════════════════════════════
    // CLIENT CREDENTIALS TOKEN
    // ═══════════════════════════════════════════════════════════════

    public String generateToken(String clientId, String clientSecret) {
        Client client = validateClient(clientId, clientSecret);
        return Jwts.builder()
                .setSubject(client.getClientId())
                .setIssuer("https://www.tamsen.in")
                .setAudience("tamsen-api")
                .claim("client_name", client.getClientName())
                .claim("scope", client.getScopes())
                .claim("grant_type", "client_credentials")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(jwtUtil.getSecretKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    private Client validateClient(String clientId, String clientSecret) {
        Client client = clientRepository.findByClientId(clientId.trim())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.UNAUTHORIZED,
                        "CLIENT-401",
                        "Invalid client_id '" + clientId + "'. No registered client found."));
        if (!"ACTIVE".equalsIgnoreCase(client.getStatus()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "CLIENT-403",
                    "Client '" + clientId + "' is inactive.");
        if (!clientSecret.trim().equals(client.getSecretHash().trim()))
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "CLIENT-401",
                    "Invalid client_secret for client '" + clientId + "'.");
        return client;
    }

    // ═══════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ═══════════════════════════════════════════════════════════════

    private Optional<User> findUserByIdentifier(String identifier) {
        Optional<User> user = Optional.empty();
        try { user = userRepository.findByEmailForLogin(identifier); }
        catch (Exception ignored) {}
        if (user.isEmpty()) {
            try { user = userRepository.findByUsernameForLogin(identifier); }
            catch (Exception ignored) {}
        }
        return user;
    }

    private void validateLoginRequest(LoginRequest req) {
        if (req.getUsername() == null || req.getUsername().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                    "Username or email is required.");
        if (req.getPassword() == null || req.getPassword().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                    "Password is required.");
    }

    private Integer determineActiveRoleId(LoginRequest req, User user,
                                          List<Role> assignedRoles) {
        Integer requestedRoleId = req.getRoleId() != null
                ? req.getRoleId() : req.getSelectedRoleId();
        if (requestedRoleId != null) {
            final Integer fid = requestedRoleId;
            if (assignedRoles.stream().anyMatch(r -> r.getId().intValue() == fid))
                return requestedRoleId;
        }
        if (user.getSelectedRoleId() != null) {
            if (assignedRoles.stream()
                    .anyMatch(r -> r.getId().intValue() == user.getSelectedRoleId()))
                return user.getSelectedRoleId();
        }
        if (assignedRoles.size() == 1) return assignedRoles.get(0).getId().intValue();
        return null;
    }

    @SuppressWarnings("unchecked")
    private Boolean parseHideScreen(Map<String, Object> prefs) {
        if (prefs == null || prefs.isEmpty()) return null;
        Object v = prefs.get("hideScreen");
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number)  return ((Number) v).intValue() == 1;
        if (v instanceof String s)
            return "true".equalsIgnoreCase(s) || "1".equals(s) || "yes".equalsIgnoreCase(s);
        return null;
    }

    private RoleResponse mapRole(Role r) {
        return RoleResponse.builder()
                .id(r.getId()).roleName(r.getRoleName())
                .description(r.getDescription()).status(r.getStatus())
                .createdDate(r.getCreatedDate()).tenantId(r.getTenantId())
                .isSystemRole(r.getIsSystemRole()).build();
    }

    private String toSnakeCase(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.trim().replaceAll("\\s+", " ").toLowerCase().replace(" ", "_");
    }

    // this is the module login response added for hide screen purpose to implemented

    private List<UserModuleAccessDTO> buildModuleAccess(Integer roleId) {
        if (roleId == null) return Collections.emptyList();
        List<RolePermission> rolePerms = rolePermissionRepository.findByRole_Id(roleId.longValue());
        Set<Long> assignedPermIds = rolePerms.stream()
                .map(rp -> rp.getPermission().getId())
                .collect(Collectors.toSet());

        return moduleRepository.findAllWithPermissions().stream()
                .map(module -> {
                    boolean canCreate = false, canEdit = false,
                            canDelete = false, canView = false, canAll = false;

                    for (Permission p : module.getPermissions()) {
                        if (!assignedPermIds.contains(p.getId())) continue;
                        switch (p.getPermissionType()) {
                            case CREATE    -> canCreate = true;
                            case EDIT      -> canEdit   = true;
                            case DELETE    -> canDelete = true;
                            case VIEW      -> canView   = true;
                            case ALLOW_ALL -> canAll    = true;
                        }
                    }

                    if (!canCreate && !canEdit && !canDelete && !canView && !canAll)
                        return null; // skip modules with no access

                    return UserModuleAccessDTO.builder()
                            .moduleId(module.getId())
                            .moduleName(module.getModuleName())
                            .description(module.getDescription())
                            .canCreate(canCreate).canEdit(canEdit)
                            .canDelete(canDelete).canView(canView)
                            .canAll(canAll)
                            .build();
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }
}








































/* recent updated code backup ( before the company implementation)
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final UserRepository             userRepository;
    private final RoleRepository             roleRepository;
    private final PermissionRepository       permissionRepository;
    private final UserRoleRepository         userRoleRepository;
    private final StaffRepository            staffRepository;
    private final UserPermissionRepository   userPermissionRepository;
    private final ModuleRepository           moduleRepository;
    private final RolePermissionRepository   rolePermissionRepository;
    private final TenantRepository           tenantRepository;
    private final RefreshTokenRepository     refreshTokenRepository;
    private final PasswordEncoder            passwordEncoder;
    private final JwtUtil                    jwtUtil;
    private final ClientRepository         clientRepository;

    // ════════════════════════════════════════════════════════════════════
    // LOGIN — handles MASTERADMIN, SUPERADMIN, USER
    //
    // Login Flow:
    //   MASTERADMIN : username=tamsen, no clientCode required
    //   SUPERADMIN  : username=superadmin_<tenant>, clientCode required
    //   USER        : username/email + clientCode required
    // ════════════════════════════════════════════════════════════════════

    @Transactional
    public LoginResponse login(LoginRequest req, String userAgent) {

        log.info("Login attempt: identifier='{}' clientCode='{}'", req.getUsername(), req.getClientCode());

        validateLoginRequest(req);

        String identifier = req.getUsername().trim();

        // ── 1. Find user by email or username ─────────────────────────
        Optional<User> optUser = findUserByIdentifier(identifier);

        if (optUser.isEmpty()) {
            log.warn("User not found: '{}'", identifier);
            return null; // caller throws 401
        }

        User user = optUser.get();

        // ── 2. Validate password ───────────────────────────────────────
        if (!passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            log.warn("Wrong password for user: '{}'", identifier);
            return null;
        }

        // ── 3. User must be active ─────────────────────────────────────
        if (!User.Status.ACTIVE.equals(user.getStatus())) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403",
                    "Your account is inactive. Contact your administrator.");
        }

        User.UserType userType = user.getUserType();

        // ── 4. Type-specific validation ───────────────────────────────
        switch (userType) {

            case MASTERADMIN -> {
                // MASTERADMIN: no clientCode required
                log.info("MASTERADMIN login: userId={}", user.getId());
            }

            case SUPERADMIN -> {
                // SUPERADMIN: clientCode REQUIRED and must match their tenant
                if (req.getClientCode() == null || req.getClientCode().isBlank())
                    throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                            "Client Code is required for Super Admin login");

                if (user.getTenant() == null)
                    throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR, "LOGIN-500",
                            "Super Admin has no tenant assigned. Contact Master Admin.");

                String tenantClientCode = user.getTenant().getClientCode();
                if (!req.getClientCode().trim().equals(tenantClientCode)) {
                    log.warn("SUPERADMIN clientCode mismatch: provided='{}' expected='{}'",
                            req.getClientCode(), tenantClientCode);
                    throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "LOGIN-401",
                            "Invalid Client Code for this organization");
                }

                if (!Tenant.Status.ACTIVE.equals(user.getTenant().getStatus()))
                    throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                            "Your organization account is inactive");
            }

            default -> { // USER
                // Regular user: clientCode REQUIRED, must match their staff.clientCode
                if (req.getClientCode() == null || req.getClientCode().isBlank())
                    throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400",
                            "Client Code is required");

                String resolvedClientCode = user.getClientCode();
                if (resolvedClientCode == null ||
                        !req.getClientCode().trim().equalsIgnoreCase(resolvedClientCode)) {
                    log.warn("USER clientCode mismatch: provided='{}' resolved='{}'",
                            req.getClientCode(), resolvedClientCode);
                    throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "LOGIN-401",
                            "Invalid Client Code");
                }

                if (user.getTenant() != null &&
                        !Tenant.Status.ACTIVE.equals(user.getTenant().getStatus()))
                    throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                            "Your organization account is inactive");
            }
        }

        // ── 5. Load roles and permissions ─────────────────────────────
        Hibernate.initialize(user.getUserRoles());
        Optional.ofNullable(user.getUserRoles()).orElse(Collections.emptySet()).forEach(ur -> {
            if (ur.getRole() != null) {
                Hibernate.initialize(ur.getRole().getRolePermissions());
                Optional.ofNullable(ur.getRole().getRolePermissions())
                        .orElse(Collections.emptySet())
                        .forEach(rp -> Hibernate.initialize(rp.getPermission()));
            }
        });

        List<Role> assignedRoles = getRolesForUser(user.getId());

        List<RoleDto> roleDtos = assignedRoles.stream()
                .map(r -> new RoleDto(r.getId(), r.getRoleName()))
                .collect(Collectors.toList());

        Set<String> permissionSet = new LinkedHashSet<>();
        Optional.ofNullable(user.getUserRoles()).orElse(Collections.emptySet()).stream()
                .map(UserRole::getRole).filter(Objects::nonNull)
                .flatMap(r -> Optional.ofNullable(r.getRolePermissions())
                        .orElse(Collections.emptySet()).stream())
                .map(RolePermission::getPermission).filter(Objects::nonNull)
                .map(Permission::getPermissionName).forEach(permissionSet::add);
        List<String> permissions = new ArrayList<>(permissionSet);

        // ── 6. Determine active role ───────────────────────────────────
        Integer activeRoleId = determineActiveRoleId(req, user, assignedRoles);

        if (activeRoleId == null && !assignedRoles.isEmpty()) {
            activeRoleId = assignedRoles.get(0).getId().intValue();
        }

        if (activeRoleId == null && User.UserType.MASTERADMIN.equals(userType)) {
            // MASTERADMIN may not have roles assigned — still allow login
        } else if (activeRoleId == null && !assignedRoles.isEmpty()) {
            // Return role selection prompt
            Map<String, Object> body = new HashMap<>();
            body.put("message",  "Select role");
            body.put("roles",    roleDtos);
            body.put("userId",   user.getId());
            body.put("clientCode", req.getClientCode());
            LoginResponse promptResp = new LoginResponse();
            promptResp.setMessage("Select role");
            promptResp.setRoles(roleDtos);
            promptResp.setClientCode(req.getClientCode());
            return promptResp;
        }

        // ── 7. Generate JWT based on user type ─────────────────────────
        String accessToken;
        Long   tenantId   = user.getTenantId();
        String tenantCode = (user.getTenant() != null) ? user.getTenant().getTenantCode() : null;
        String clientCode = req.getClientCode();

        switch (userType) {
            case MASTERADMIN -> {
                accessToken = jwtUtil.generateMasterAdminToken(user.getId(), user.getUsername());
                clientCode  = "MASTER";
            }
            case SUPERADMIN -> {
                accessToken = jwtUtil.generateSuperAdminToken(
                        user.getId(), user.getUsername(), tenantId, tenantCode,
                        user.getTenant().getClientCode(), activeRoleId, permissions);
                clientCode  = user.getTenant().getClientCode();
            }
            default -> {
                List<String> roleNames = assignedRoles.stream()
                        .map(Role::getRoleName).collect(Collectors.toList());
                accessToken = jwtUtil.generateUserToken(
                        user.getId(), user.getUsername(), roleNames,
                        tenantId, tenantCode, user.getClientCode(), activeRoleId, permissions);
            }
        }

        // ── 8. Refresh token ───────────────────────────────────────────
        String refreshTokenStr = jwtUtil.generateRefreshToken(user.getId(), user.getUsername());
        Date   refreshExpiry   = jwtUtil.getExpiration(refreshTokenStr);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setToken(refreshTokenStr);
        refreshToken.setUser(user);
        refreshToken.setDeviceInfo(userAgent != null ? userAgent : "unknown-device");
        try { refreshToken.setExpiryDate(refreshExpiry.toInstant()); } catch (Exception ignored) {}
        refreshTokenRepository.save(refreshToken);

        // ── 9. Persist selected role ───────────────────────────────────
        if (activeRoleId != null && !Objects.equals(user.getSelectedRoleId(), activeRoleId)) {
            user.setSelectedRoleId(activeRoleId);
            userRepository.save(user);
        }

        // ── 10. Build response ─────────────────────────────────────────
        Boolean hideScreen = parseHideScreen(user.getPreferences());

        LoginResponse resp = new LoginResponse();
        resp.setAccessToken(accessToken);
        resp.setRefreshToken(refreshTokenStr);
        // SET USERNAME HERE
        resp.setUsername(user.getUsername());
        resp.setTokenType("Bearer");
        resp.setMessage("Login Success");
        resp.setClientCode(clientCode);
        resp.setSelectedRoleId(activeRoleId);
        resp.setRoles(roleDtos);
        resp.setPermissions(permissions);
        resp.setHideScreen(hideScreen != null ? hideScreen : false);
        resp.setIsSuperAdmin(User.UserType.SUPERADMIN.equals(userType)
                || User.UserType.MASTERADMIN.equals(userType));
        resp.setUserType(userType.name());

        if (user.getTenant() != null) {
            resp.setTenantId(user.getTenant().getId());
            resp.setHospitalName(user.getTenant().getHospitalName());
        }

        log.info("Login success: userId={} userType={} tenantId={}",
                user.getId(), userType, tenantId);

        return resp;
    }

    // ════════════════════════════════════════════════════════════════════
    // ROLE MANAGEMENT (tenant-scoped)
    // ════════════════════════════════════════════════════════════════════

    public List<RoleResponse> getAllRoles() {
        Long tenantId = TenantContext.getTenantId();
        if (TenantContext.isMasterAdmin()) {
            return roleRepository.findAll().stream().map(this::mapRole).collect(Collectors.toList());
        }
        if (tenantId == null)
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401", "Login required");
        return roleRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    public RoleResponse createRole(RoleRequest request) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null && !TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401", "Login required");

        String normalized = toSnakeCase(request.getRoleName());
        if ("superadmin".equals(normalized) || "masteradmin".equals(normalized))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400", "Reserved role name");

        roleRepository.findByRoleNameAndTenantId(normalized, tenantId).ifPresent(r -> {
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Role already exists in your organization");
        });

        Role role = new Role();
        role.setRoleName(normalized);
        role.setTenantId(tenantId);
        role.setDescription(request.getDescription());
        role.setStatus(request.getStatus() != null ? request.getStatus() : "Active");
        role.setIsSystemRole(false);
        role.setCreatedDate(request.getCreatedDate() != null ? request.getCreatedDate() : LocalDate.now());

        if (request.getPermissions() != null && !request.getPermissions().isEmpty()) {
            List<Permission> perms = permissionRepository.findAllById(
                    request.getPermissions().stream().map(Long::valueOf).collect(Collectors.toList()));
            Set<RolePermission> rps = perms.stream().map(p -> {
                RolePermission rp = new RolePermission(); rp.setRole(role); rp.setPermission(p); return rp;
            }).collect(Collectors.toSet());
            role.setRolePermissions(rps);
        }

        return mapRole(roleRepository.save(role));
    }

    public RoleResponse updateRole(Long id, RoleRequest request) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        Long callerTenantId = TenantContext.getTenantId();

        if (!TenantContext.isMasterAdmin()) {
            if (!callerTenantId.equals(role.getTenantId()))
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                        "Access denied to role from another tenant");
            if (Boolean.TRUE.equals(role.getIsSystemRole()))
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                        "System role cannot be modified");
        }

        if (request.getRoleName() != null && !request.getRoleName().isBlank()) {
            String normalized = toSnakeCase(request.getRoleName());
            roleRepository.findByRoleNameAndTenantId(normalized, callerTenantId).ifPresent(existing -> {
                if (!existing.getId().equals(id))
                    throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409", "Role name already in use");
            });
            role.setRoleName(normalized);
        }
        if (request.getDescription() != null) role.setDescription(request.getDescription());
        if (request.getStatus()      != null) role.setStatus(request.getStatus());
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void softDeleteRole(Long id) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        if (!TenantContext.isMasterAdmin() &&
                !TenantContext.getTenantId().equals(role.getTenantId()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "Access denied");
        if (Boolean.TRUE.equals(role.getIsSystemRole()) && !TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "System role cannot be deleted");
        role.setStatus("Inactive");
        roleRepository.save(role);
    }

    public RoleResponse restoreRole(Long id) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        role.setStatus("Active");
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void updateRoleStatus(Long id, String status) {
        Role role = roleRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        role.setStatus(status);
        roleRepository.save(role);
    }

    @Transactional
    public void hardDeleteRole(Long id) {
        if (!TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "Not authorized");
        roleRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<Role> getRolesForUser(Long userId) {
        List<Role> roles = roleRepository.findRolesByUserId(userId);
        if (roles == null) return Collections.emptyList();
        return roles.stream()
                .filter(r -> "Active".equalsIgnoreCase(r.getStatus()))
                .collect(Collectors.toList());
    }

    public RoleResponse getRoleByName(String roleName) {
        String normalized = toSnakeCase(roleName);
        Role role = roleRepository.findByRoleName(normalized)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        return mapRole(role);
    }

    // ════════════════════════════════════════════════════════════════════
    // MODULE + PERMISSION MANAGEMENT (existing — kept)
    // ════════════════════════════════════════════════════════════════════

    public RfidModule addModule(ModuleWithPermissionsDTO request) {
        String normalized = toSnakeCase(request.getDescription());
        moduleRepository.findByModuleName(normalized).ifPresent(m -> {
            throw new CustomMessageException(HttpStatus.CONFLICT, "MOD-409", "Module already exists");
        });
        RfidModule module = new RfidModule();
        module.setModuleName(normalized);
        module.setDescription(request.getDescription());
        return moduleRepository.save(module);
    }

    public List<ModuleWithPermissionsDTO> getAllModulesWithPermissions() {
        return moduleRepository.findAllWithPermissions().stream().map(module -> {
            ModuleWithPermissionsDTO dto = new ModuleWithPermissionsDTO();
            dto.setId(module.getId());
            dto.setModule_name(module.getModuleName());
            dto.setDescription(module.getDescription());
            List<PermissionsDTO> permDtos = module.getPermissions().stream().map(p ->
                    PermissionsDTO.builder().id(p.getId()).permissionName(p.getPermissionName())
                            .description(p.getDescription())
                            .create(p.getPermissionType() == PermissionType.CREATE)
                            .edit(p.getPermissionType() == PermissionType.EDIT)
                            .delete(p.getPermissionType() == PermissionType.DELETE)
                            .view(p.getPermissionType() == PermissionType.VIEW)
                            .allowAll(p.getPermissionType() == PermissionType.ALLOW_ALL)
                            .build()
            ).collect(Collectors.toList());
            dto.setPermissions(permDtos);
            return dto;
        }).collect(Collectors.toList());
    }

    // =========================
    // ADD THESE METHODS
    // =========================

    public RfidModule updateModule(Long id, ModuleWithPermissionsDTO request) {

        RfidModule module = moduleRepository.findById(id).orElseThrow(() ->
                new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "MOD-404",
                        "Module not found"
                )
        );

        String normalized = toSnakeCase(request.getDescription());

        module.setModuleName(normalized);
        module.setDescription(request.getDescription());

        return moduleRepository.save(module);
    }


    public void deleteModule(Long id) {

        RfidModule module = moduleRepository.findById(id).orElseThrow(() ->
                new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "MOD-404",
                        "Module not found"
                )
        );

        moduleRepository.delete(module);
    }


    public List<PermissionsDTO> updateAllModulesPermissions(
            List<ModulePermissionsUpdateDTO> updates
    ) {

        List<PermissionsDTO> response = new ArrayList<>();

        for (ModulePermissionsUpdateDTO moduleUpdate : updates) {

            for (PermissionUpdateDTO permUpdate : moduleUpdate.getPermissions()) {

                Permission permission = permissionRepository.findById(permUpdate.getId())
                        .orElseThrow(() ->
                                new CustomMessageException(
                                        HttpStatus.NOT_FOUND,
                                        "PERM-404",
                                        "Permission not found"
                                )
                        );

                PermissionsDTO dto = PermissionsDTO.builder()
                        .id(permission.getId())
                        .permissionName(permission.getPermissionName())
                        .description(permission.getDescription())
                        .create(permUpdate.isCreate())
                        .edit(permUpdate.isEdit())
                        .delete(permUpdate.isDelete())
                        .view(permUpdate.isView())
                        .allowAll(permUpdate.isAllowAll())
                        .build();

                response.add(dto);
            }
        }

        return response;
    }

    @Transactional(readOnly = true)
    public List<ModulePermissionsResponseDTO> getPermissionsForRole(Long roleId) {
        List<RfidModule> modules = moduleRepository.findAllWithPermissions();
        Set<Long> assigned = rolePermissionRepository.findByRole_Id(roleId).stream()
                .map(rp -> rp.getPermission().getId()).collect(Collectors.toSet());

        return modules.stream().map(m -> {
            ModulePermissionsResponseDTO dto = new ModulePermissionsResponseDTO();
            dto.setModuleId(m.getId());
            dto.setModuleName(m.getDescription() != null ? m.getDescription() : m.getModuleName());
            List<RolePermissionAssignmentDTO> perms = m.getPermissions().stream().map(p -> {
                RolePermissionAssignmentDTO rp = new RolePermissionAssignmentDTO();
                rp.setId(p.getId());
                boolean has = assigned.contains(p.getId());
                rp.setCreate(p.getPermissionType() == PermissionType.CREATE && has);
                rp.setEdit(p.getPermissionType() == PermissionType.EDIT && has);
                rp.setDelete(p.getPermissionType() == PermissionType.DELETE && has);
                rp.setView(p.getPermissionType() == PermissionType.VIEW && has);
                rp.setAllowAll(p.getPermissionType() == PermissionType.ALLOW_ALL && has);
                return rp;
            }).collect(Collectors.toList());
            dto.setPermissions(perms);
            return dto;
        }).collect(Collectors.toList());
    }

    @Transactional
    public void savePermissionsForRole(Long roleId, List<ModulePermissionsUpdateDTO> updates) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));

        // Tenant isolation check
        if (!TenantContext.isMasterAdmin() && role.getTenantId() != null
                && !role.getTenantId().equals(TenantContext.getTenantId()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "Access denied");

        for (ModulePermissionsUpdateDTO moduleUpdate : updates) {
            List<Permission> modulePermissions = permissionRepository.findByRfidModule_Id(moduleUpdate.getModuleId());
            Map<Long, Permission> permMap = modulePermissions.stream()
                    .collect(Collectors.toMap(Permission::getId, p -> p));

            for (PermissionUpdateDTO pUpdate : moduleUpdate.getPermissions()) {
                Permission perm = permMap.get(pUpdate.getId());
                if (perm == null) continue;
                boolean assign = pUpdate.isCreate() || pUpdate.isEdit() || pUpdate.isDelete()
                        || pUpdate.isView() || pUpdate.isAllowAll();
                Optional<RolePermission> existing = rolePermissionRepository
                        .findByRole_IdAndPermission_Id(roleId, perm.getId());
                if (assign) {
                    if (existing.isEmpty()) {
                        RolePermission rp = new RolePermission();
                        rp.setRole(role); rp.setPermission(perm);
                        rolePermissionRepository.save(rp);
                    }
                } else {
                    existing.ifPresent(rolePermissionRepository::delete);
                }
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // USER REGISTRATION (existing kept)
    // ════════════════════════════════════════════════════════════════════

    @Transactional
    public User registerUser(RegisterRequest request) {
        if (userRepository.existsByUsername(request.getUsername()) ||
                userRepository.existsByEmail(request.getEmail()))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409", "User already exists");

        Role role = roleRepository.findById(request.getRoleId())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));

        Staff staff = Staff.builder()
                .firstName(request.getFirstName()).lastName(request.getLastName())
                .mobileNumber(request.getMobileNumber()).email(request.getPersonalEmail())
                .personalEmail(request.getPersonalEmail()).gender(request.getGender())
                .dateOfBirth(request.getDateOfBirth() != null ? java.time.LocalDate.parse(request.getDateOfBirth()) : null)
                .currentArea(request.getCurrentArea()).currentCountry(request.getCurrentCountry())
                .currentState(request.getCurrentState()).currentCity(request.getCurrentCity())
                .emergencyNumber(request.getEmergencyNumber()).guardianName(request.getGuardianName())
                .currentPinCode(request.getCurrentPincode()).bloodGroup(request.getBloodGroup())
                .clientCode(request.getClientCode()).workStatus("Available")
                .build();
        staff = staffRepository.save(staff);

        User user = User.builder()
                .username(request.getUsername())
                .fullName(request.getFirstName() + " " + request.getLastName())
                .email(request.getEmail())
                .branch_access(request.getBranch_access()).branch_id(request.getBranch_id())
                .staff(staff).passwordHash(passwordEncoder.encode(request.getPassword()))
                .userType(User.UserType.USER).build();
        userRepository.save(user);

        UserRole userRole = new UserRole();
        userRole.setUser(user); userRole.setRole(role);
        userRoleRepository.save(userRole);

        staff.setUser(user);
        staffRepository.save(staff);
        return user;
    }

    // ════════════════════════════════════════════════════════════════════
    // PREFERENCES (existing kept)
    // ════════════════════════════════════════════════════════════════════

    @Transactional
    public User updatePreferences(Long userId, Integer selectedRoleId, Boolean hideScreen) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "USER-404", "User not found"));
        if (selectedRoleId != null) user.setSelectedRoleId(selectedRoleId);
        Map<String, Object> prefs = user.getPreferences() == null ? new HashMap<>() : new HashMap<>(user.getPreferences());
        if (hideScreen != null) prefs.put("hideScreen", hideScreen);
        user.setPreferences(prefs);
        return userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public String resolveClientCodeForUser(User user) {
        String cc = null;
        try { cc = user.getClientCode(); } catch (Exception ignored) {}
        if (cc == null || cc.isBlank()) {
            Optional<Staff> s = staffRepository.findByUserId(user.getId());
            if (s.isPresent()) cc = s.get().getClientCode();
        }
        return cc;
    }

    // ════════════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ════════════════════════════════════════════════════════════════════

    private Optional<User> findUserByIdentifier(String identifier) {
        // Try email first, then username
        Optional<User> user = Optional.empty();
        try { user = userRepository.findByEmailForLogin(identifier); } catch (Exception ignored) {}
        if (user.isEmpty()) {
            try { user = userRepository.findByUsernameForLogin(identifier); } catch (Exception ignored) {}
        }
        return user;
    }

    private void validateLoginRequest(LoginRequest req) {
        if (req.getUsername() == null || req.getUsername().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400", "Username or email is required");
        if (req.getPassword() == null || req.getPassword().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "LOGIN-400", "Password is required");
    }

    private Integer determineActiveRoleId(LoginRequest req, User user, List<Role> assignedRoles) {
        Integer requestedRoleId = req.getRoleId() != null ? req.getRoleId() : req.getSelectedRoleId();
        if (requestedRoleId != null) {
            final Integer finalId = requestedRoleId;
            boolean valid = assignedRoles.stream().anyMatch(r -> r.getId().intValue() == finalId);
            if (valid) return requestedRoleId;
        }
        if (user.getSelectedRoleId() != null) {
            boolean stillAssigned = assignedRoles.stream()
                    .anyMatch(r -> r.getId().intValue() == user.getSelectedRoleId());
            if (stillAssigned) return user.getSelectedRoleId();
        }
        if (assignedRoles.size() == 1) return assignedRoles.get(0).getId().intValue();
        return null;
    }

    @SuppressWarnings("unchecked")
    private Boolean parseHideScreen(Map<String, Object> prefs) {
        if (prefs == null || prefs.isEmpty()) return null;
        Object v = prefs.get("hideScreen");
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number)  return ((Number) v).intValue() == 1;
        if (v instanceof String s) {
            return "true".equalsIgnoreCase(s) || "1".equals(s) || "yes".equalsIgnoreCase(s);
        }
        return null;
    }

    private RoleResponse mapRole(Role r) {
        return RoleResponse.builder()
                .id(r.getId()).roleName(r.getRoleName()).description(r.getDescription())
                .status(r.getStatus()).createdDate(r.getCreatedDate())
                .tenantId(r.getTenantId()).isSystemRole(r.getIsSystemRole()).build();
    }

    private String toSnakeCase(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.trim().replaceAll("\\s+", " ").toLowerCase().replace(" ", "_");
    }




    public String generateToken(String clientId, String clientSecret) {

        Client client = validateClient(clientId, clientSecret);

        return Jwts.builder()
                .setSubject(client.getClientId())
                .setIssuer("https://www.tamsen.in")
                .setAudience("tamsen-api")
                .claim("client_name", client.getClientName())
                .claim("scope", client.getScopes())
                .claim("grant_type", "client_credentials")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(jwtUtil.getSecretKey(), SignatureAlgorithm.HS256)
                .compact();
    }


    private Client validateClient(String clientId, String clientSecret) {

        Client client = clientRepository.findByClientId(clientId.trim())
                .orElseThrow(() -> new RuntimeException("invalid_client"));

        log.info("{}", client);

        if (!"ACTIVE".equalsIgnoreCase(client.getStatus())) {
            throw new RuntimeException("client_inactive");
        }

        // OLD EXISTING CLIENT SUPPORT
        if (!clientSecret.trim().equals(client.getSecretHash().trim())) {
            throw new RuntimeException("invalid_client_password");
        }

        return client;
    }
}

*/

















































































































// dev backup code


/*   public User updateUser(UpdateRequest request) {
        User user = null;
        if (request.getEmail() != null) {
            user = userRepository.findByEmail(request.getEmail()).orElseThrow(
                    () -> new UserDetailsNotFoundException(HttpStatus.NOT_FOUND, "USER-BUS-4040", "User Details not Found")
            );
            Set<Long> rolePermissions = new HashSet<>();
            Set<RolePermission> rolePermissionsobject = user.getUserRoles().getRole().getRolePermissions();

            rolePermissions = rolePermissionsobject.stream().map(e -> e.getPermission().getId()).collect(Collectors.toSet());
            log.info("Existing Permissions {}", rolePermissions);
            Set<Long> selectedPermissions = request.getSelectedpermissionIds();
            log.info("Selected Permissions {}", request.getSelectedpermissionIds());
            rolePermissions.removeAll(selectedPermissions);
            log.info("New Updated Removed Permissions {}", rolePermissions);
            user.getPermissions().clear(); // to remove previous permissions
            // 2️⃣ Add new permissions
            for (Long permissionId : rolePermissions) {
                Permission permission = permissionRepository.findById(permissionId)
                        .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "PERM-404", "Permission not found: " + permissionId));

                UserPermission userPermission = new UserPermission();
                userPermission.setUser(user);
                userPermission.setType(UserPermission.Type.DENY);
                userPermission.setPermission(permission);

                user.getPermissions().add(userPermission);
            }

            // 3️⃣ Save user
            userRepository.save(user);
            //Set<Long> userPermissions=user.getRoles().stream().map(e->e.getRole().getId()).collect(Collectors.toSet());
        }
        return user;
    }
*/
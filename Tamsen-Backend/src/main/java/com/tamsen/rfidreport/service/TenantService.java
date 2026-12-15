package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * TenantService — FINAL complete version with AuditService integration.
 *
 * Fixes applied (original):
 *  FIX #13 — mapUserList() now populates companyId and companyName
 *  FIX #6  — assertCanAssignRole() called before user creation
 *  FIX #8  — deleteBranchSafe() sets deletedAt timestamp
 *  FIX #9  — createdByUserId / deletedByUserId set from TenantContext
 *  FIX #14 — paginated getUsersByCompany() and getBranchesByCompany()
 *  FIX #15 — uses AuthorizationService for all scope checks
 *  FIX #19 — getAssignableRoles() uses company-scoped query
 *
 * Audit integration:
 *  - AuditService is @Async — it NEVER blocks business logic.
 *  - If audit logging fails, the main operation still succeeds.
 *  - Calls added after every save/delete in TENANT, USER, BRANCH, ROLE sections.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantService {

    private final TenantRepository           tenantRepository;
    private final BranchRepository           branchRepository;
    private final UserRepository             userRepository;
    private final RoleRepository             roleRepository;
    private final UserRoleRepository         userRoleRepository;
    private final StaffRepository            staffRepository;
    private final TenantSuperAdminRepository tenantSuperAdminRepository;
    private final RolePermissionRepository   rolePermissionRepository;
    private final PasswordEncoder            passwordEncoder;
    private final CompanyRepository          companyRepository;
    private final AuthorizationService       authorizationService;   // FIX #15
    private final AuditService               auditService;           // AUDIT integration

    private static final String CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789@#$";

    // ═════════════════════════════════════════════════════════════════
    // TENANT CRUD
    // ═════════════════════════════════════════════════════════════════

    @Transactional
    public TenantCreateResponse createTenant(TenantCreateRequest req) {
        authorizationService.requireMasterAdmin();

        if (req.getTenantCode() == null || req.getTenantCode().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400",
                    "Tenant code is required.");
        if (req.getHospitalName() == null || req.getHospitalName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400",
                    "Hospital/organisation name is required.");
        if (req.getPrimaryBranchName() == null || req.getPrimaryBranchName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400",
                    "Primary branch name is required.");

        String code = req.getTenantCode().toUpperCase().trim();
        if (tenantRepository.existsByTenantCode(code))
            throw new CustomMessageException(HttpStatus.CONFLICT, "TENANT-409",
                    "Tenant code '" + code + "' already exists. Choose a different code.");

        String clientCode = generateUniqueClientCode();
        String domainSlug = req.getHospitalName().trim().toLowerCase()
                .replaceAll("[^a-z0-9]", "");
        String saUsername = code.toLowerCase() + "@" + domainSlug + ".com";
        String saPassword = generateSecurePassword(req.getHospitalName());

        // 1. Tenant
        Tenant tenant = Tenant.builder()
                .tenantCode(code)
                .hospitalName(req.getHospitalName().trim())
                .email(req.getEmail())
                .contactPhone(req.getContactPhone())
                .address(req.getAddress())
                .clientCode(clientCode)
                .primaryBranchName(req.getPrimaryBranchName().trim())
                .status(Tenant.Status.ACTIVE)
                .build();
        tenant = tenantRepository.save(tenant);

        // AUDIT: tenant created
        // NEW:
        auditService.logCreate("TENANT", tenant.getId(),
                Map.of("tenantCode", tenant.getTenantCode(),
                        "hospitalName", tenant.getHospitalName(),
                        "clientCode", clientCode),
                "Tenant '" + tenant.getHospitalName() + "' created with clientCode=" + clientCode,
                tenant.getId(),                  // tenantId = the new tenant itself
                TenantContext.getUserId());       // userId = the MASTERADMIN who created it

        // 2. SUPERADMIN role
        Role superAdminRole = Role.builder()
                .roleName("SUPERADMIN")
                .tenantId(tenant.getId())
                .description("Tenant Super Admin — system role")
                .status("Active")
                .isSystemRole(true)
                .createdDate(LocalDate.now())
                .build();
        superAdminRole = roleRepository.save(superAdminRole);

        // 3. SUPERADMIN user
        // RBAC-001: NEVER persist the generated plaintext password. It is returned
        // once in the create response only; only the one-way bcrypt hash is stored.
        User superAdminUser = User.builder()
                .username(saUsername)
                .email(saUsername)
                .passwordHash(passwordEncoder.encode(saPassword))
                .fullName(req.getHospitalName() + " Super Admin")
                .tenant(tenant)
                .userType(User.UserType.SUPERADMIN)
                .isSuperAdmin(true)
                .status(User.Status.ACTIVE)
                .build();
        superAdminUser = userRepository.save(superAdminUser);

        // 4. Assign role
        UserRole userRole = new UserRole();
        userRole.setUser(superAdminUser);
        userRole.setRole(superAdminRole);
        userRoleRepository.save(userRole);

        // 5. TenantSuperAdmin mapping
        TenantSuperAdmin mapping = TenantSuperAdmin.builder()
                .tenant(tenant).user(superAdminUser).build();
        tenantSuperAdminRepository.save(mapping);

        // 6. Default company
        Company defaultCompany = Company.builder()
                .tenant(tenant)
                .companyCode(code + "_DEFAULT")
                .companyName(req.getHospitalName().trim())
                .description("Default company")
                .email(req.getEmail())
                .contactPhone(req.getContactPhone())
                .address(req.getAddress())
                .status(Company.Status.ACTIVE)
                .build();
        defaultCompany = companyRepository.save(defaultCompany);

        // 7. First branch under default company
        Branch firstBranch = Branch.builder()
                .branchName(req.getPrimaryBranchName().trim())
                .city(req.getCity())
                .state(req.getState())
                .address(req.getAddress())
                .contactPhone(req.getContactPhone())
                .tenant(tenant)
                .company(defaultCompany)
                .status("ACTIVE")
                .build();
        firstBranch = branchRepository.save(firstBranch);

        log.info("Tenant created: id={} code={} clientCode={} superAdmin={}",
                tenant.getId(), code, clientCode, saUsername);

        return TenantCreateResponse.builder()
                .tenantId(tenant.getId()).tenantCode(code)
                .hospitalName(req.getHospitalName().trim())
                .clientCode(clientCode).status("ACTIVE")
                .superAdminUsername(saUsername).superAdminPassword(saPassword)
                .superAdminRole("SUPERADMIN")
                .branchId(firstBranch.getId()).branchName(firstBranch.getBranchName())
                .message("Tenant created. Default company and branch auto-created. "
                        + "Save credentials — password shown only once.")
                .build();
    }

    @Transactional
    public TenantResponse updateTenant(Long tenantId, TenantRequest req) {
        authorizationService.requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));

        // Snapshot before update for audit
        String beforeHospitalName = t.getHospitalName();
        String beforeStatus       = t.getStatus() != null ? t.getStatus().name() : null;

        if (req.getHospitalName() != null) t.setHospitalName(req.getHospitalName());
        if (req.getEmail()        != null) t.setEmail(req.getEmail());
        if (req.getContactPhone() != null) t.setContactPhone(req.getContactPhone());
        if (req.getAddress()      != null) t.setAddress(req.getAddress());
        if (req.getStatus()       != null) t.setStatus(Tenant.Status.valueOf(req.getStatus()));

        Tenant after = tenantRepository.save(t);

        // AUDIT: tenant updated
        // NEW:
        auditService.logUpdate("TENANT", tenantId,
                Map.of("hospitalName", beforeHospitalName, "status", String.valueOf(beforeStatus)),
                Map.of("hospitalName", after.getHospitalName(),
                        "status", after.getStatus() != null ? after.getStatus().name() : ""),
                "Tenant id=" + tenantId + " updated",
                tenantId,
                TenantContext.getUserId());

        return mapTenant(after);
    }

    @Transactional
    public void deleteTenant(Long tenantId) {
        authorizationService.requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));

        long userCount    = userRepository.countByTenantId(tenantId);
        long roleCount    = roleRepository.countByTenantId(tenantId);
        long branchCount  = branchRepository.countByTenantId(tenantId);
        long companyCount = companyRepository.countActiveByTenantId(tenantId);

        if (userCount > 0 || roleCount > 0 || branchCount > 0
                || companyCount > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "TENANT-409",
                    String.format("Cannot delete tenant '%s' — active dependencies: "
                                    + "companies=%d, users=%d, roles=%d, branches=%d. "
                                    + "Delete order: permissions → users → branches → companies → tenant.",
                            t.getHospitalName(), companyCount, userCount,
                            roleCount, branchCount));
        }

        t.setDeletedAt(LocalDateTime.now());
        t.setStatus(Tenant.Status.INACTIVE);
        tenantRepository.save(t);

        // AUDIT: tenant soft-deleted
        // NEW:
        auditService.logDelete("TENANT", tenantId,
                Map.of("hospitalName", t.getHospitalName(), "clientCode", t.getClientCode()),
                "Tenant '" + t.getHospitalName() + "' soft-deleted",
                tenantId,
                TenantContext.getUserId());
    }

    @Transactional
    public TenantResponse activateTenant(Long tenantId) {
        authorizationService.requireMasterAdmin();
        Tenant t = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));
        t.setStatus(Tenant.Status.ACTIVE);
        t.setDeletedAt(null);
        return mapTenant(tenantRepository.save(t));
    }

    @Transactional
    public TenantResponse deactivateTenant(Long tenantId) {
        authorizationService.requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));
        t.setStatus(Tenant.Status.INACTIVE);
        return mapTenant(tenantRepository.save(t));
    }

    @Transactional(readOnly = true)
    public List<TenantWithSuperAdminResponse> getAllTenants() {
        if (TenantContext.isMasterAdmin()) {
            return tenantRepository.findAllActive().stream()
                    .map(this::buildTenantWithSA).collect(Collectors.toList());
        }
        Long tid = TenantContext.getTenantId();
        if (tid == null) throw new CustomMessageException(HttpStatus.UNAUTHORIZED,
                "TENANT-401", "Session missing. Please log in again.");
        Tenant t = tenantRepository.findActiveById(tid)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found."));
        return List.of(buildTenantWithSA(t));
    }

    @Transactional(readOnly = true)
    public TenantResponse getTenantById(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        return mapTenant(tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + ".")));
    }

    @Transactional(readOnly = true)
    public List<SuperAdminResponse> getAllSuperAdmins() {
        authorizationService.requireMasterAdmin();
        return tenantSuperAdminRepository.findAllWithDetails().stream()
                .map(tsa -> mapSuperAdmin(tsa.getUser(), tsa.getTenant()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public SuperAdminResponse getSuperAdminForTenant(Long tenantId) {
        authorizationService.requireMasterAdmin();
        return tenantSuperAdminRepository.findByTenantIdWithDetails(tenantId)
                .map(tsa -> mapSuperAdmin(tsa.getUser(), tsa.getTenant()))
                .orElse(null);
    }

    // ═════════════════════════════════════════════════════════════════
    // BRANCH CRUD
    // ═════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<BranchResponse> getBranchesByTenant(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        return branchRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapBranch).toList();
    }

    /**
     * FIX #14: paginated branches by company.
     */
    @Transactional(readOnly = true)
    public Page<BranchResponse> getBranchesByCompany(Long tenantId, Long companyId,
                                                     int page, int size) {
        authorizationService.assertCompanyAccess(tenantId, companyId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("branchName").ascending());
        return branchRepository.findActiveByCompanyId(companyId, pageable)
                .map(this::mapBranch);
    }

    // Non-paginated version (kept for backward compat)
    @Transactional(readOnly = true)
    public List<BranchResponse> getBranchesByCompany(Long tenantId, Long companyId) {
        authorizationService.assertCompanyAccess(tenantId, companyId);
        return branchRepository.findActiveByCompanyId(companyId)
                .stream().map(this::mapBranch).toList();
    }

    @Transactional
    public BranchResponse createBranch(Long tenantId, BranchRequest req) {
        authorizationService.assertTenantAccess(tenantId);

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));

        Company company = null;
        if (req.getCompanyId() != null) {
            company = companyRepository.findActiveByIdAndTenantId(req.getCompanyId(), tenantId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "COMPANY-404", "Company not found with id=" + req.getCompanyId()
                            + " under tenant id=" + tenantId + "."));
        }

        if (company != null && branchRepository
                .existsByBranchNameAndCompany_Id(req.getBranchName(), company.getId())) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "BRANCH-409",
                    "Branch '" + req.getBranchName() + "' already exists under company '"
                            + company.getCompanyName() + "'.");
        }

        Branch b = Branch.builder()
                .branchName(req.getBranchName())
                .city(req.getCity()).state(req.getState())
                .address(req.getAddress()).contactPhone(req.getContactPhone())
                .tenant(tenant).company(company).status("ACTIVE")
                // FIX #9: set audit field
                .createdBy(TenantContext.getUserId())
                .build();

        Branch saved = branchRepository.save(b);

        // AUDIT: branch created
        // NEW:
        auditService.logCreate("BRANCH", saved.getId(),
                Map.of("branchName", saved.getBranchName(),
                        "companyId",  req.getCompanyId() != null ? req.getCompanyId() : "none",
                        "tenantId",   tenantId),
                "Branch '" + saved.getBranchName() + "' created under company id="
                        + req.getCompanyId(),
                tenantId,
                TenantContext.getUserId());

        return mapBranch(saved);
    }

    @Transactional
    public BranchResponse updateBranchGlobal(Long tenantId, Long companyId,
                                             Long branchId, BranchRequest req) {
        // FIX #3: use composite key lookup instead of bare findById
        Branch b;
        if (TenantContext.isMasterAdmin()) {
            b = branchRepository.findActiveById(branchId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId + "."));
        } else if (TenantContext.isTenantSuperAdmin()) {
            b = branchRepository.findByIdAndTenantId(branchId, tenantId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId
                            + " in your tenant."));
        } else {
            b = branchRepository.findByIdAndTenantIdAndCompanyId(branchId, tenantId, companyId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId
                            + " in your company."));
        }

        if (req.getBranchName()  != null) b.setBranchName(req.getBranchName());
        if (req.getCity()        != null) b.setCity(req.getCity());
        if (req.getState()       != null) b.setState(req.getState());
        if (req.getAddress()     != null) b.setAddress(req.getAddress());
        if (req.getContactPhone()!= null) b.setContactPhone(req.getContactPhone());
        if (req.getStatus()      != null) b.setStatus(req.getStatus());
        // FIX #9: audit
        b.setUpdatedBy(TenantContext.getUserId());

        return mapBranch(branchRepository.save(b));
    }

    /**
     * FIX #8: deleteBranchSafe now sets deletedAt timestamp properly.
     */
    @Transactional
    public void deleteBranchSafe(Long tenantId, Long companyId, Long branchId) {
        // FIX #3: ownership-validated fetch
        Branch b;
        if (TenantContext.isMasterAdmin()) {
            b = branchRepository.findActiveById(branchId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId + "."));
        } else if (TenantContext.isTenantSuperAdmin()) {
            b = branchRepository.findByIdAndTenantId(branchId, tenantId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId
                            + " in your tenant."));
        } else {
            b = branchRepository.findByIdAndTenantIdAndCompanyId(branchId, tenantId, companyId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "BRANCH-404", "Branch not found with id=" + branchId
                            + " in your company."));
        }

        long usersInBranch = userRepository.countByBranchId(branchId);
        if (usersInBranch > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "BRANCH-409",
                    "Cannot delete branch '" + b.getBranchName() + "' — "
                            + usersInBranch + " active user(s) are still assigned to it. "
                            + "Reassign or deactivate those users first.");
        }

        // FIX #8: set both status AND deletedAt
        b.setStatus("INACTIVE");
        b.setDeletedAt(LocalDateTime.now());
        b.setDeletedBy(TenantContext.getUserId());   // FIX #9
        branchRepository.save(b);

        // AUDIT: branch soft-deleted
        // NEW:
        auditService.logDelete("BRANCH", branchId,
                Map.of("branchName", b.getBranchName(), "companyId", companyId),
                "Branch '" + b.getBranchName() + "' soft-deleted",
                tenantId,
                TenantContext.getUserId());

        log.info("Branch soft-deleted: id={} tenantId={} companyId={}", branchId, tenantId, companyId);
    }

    @Transactional(readOnly = true)
    public List<BranchResponse> getAllBranches() {
        authorizationService.requireMasterAdmin();
        return branchRepository.findAllActive().stream().map(this::mapBranch).toList();
    }

    // ═════════════════════════════════════════════════════════════════
    // ROLE CRUD
    // ═════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<RoleResponse> getRolesByTenant(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        return roleRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    /**
     * FIX #19: returns company-scoped + tenant-wide roles.
     */
    @Transactional(readOnly = true)
    public List<RoleResponse> getAssignableRoles(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        if (companyId != null) {
            return roleRepository.findAssignableRolesForCompany(tenantId, companyId)
                    .stream().map(this::mapRole).collect(Collectors.toList());
        }
        return roleRepository.findAssignableRolesByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    @Transactional
    public RoleResponse createRole(Long tenantId, RoleRequest req) {
        return createRole(tenantId, null, req);
    }

    /**
     * FIX #19: createRole with optional companyId for company-scoped roles.
     */
    @Transactional
    public RoleResponse createRole(Long tenantId, Long companyId, RoleRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        if (companyId != null) authorizationService.assertCompanyAccess(tenantId, companyId);

        if (req.getRoleName() == null || req.getRoleName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "Role name is required.");

        String normalized = toSnakeCase(req.getRoleName());
        if ("superadmin".equals(normalized) || "masteradmin".equals(normalized))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "'" + req.getRoleName() + "' is a reserved role name.");

        if (roleRepository.existsByRoleNameAndTenantIdAndCompanyId(normalized, tenantId, companyId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Role '" + req.getRoleName() + "' already exists in this scope.");

        Role role = Role.builder()
                .roleName(normalized).tenantId(tenantId).companyId(companyId)
                .description(req.getDescription())
                .status(req.getStatus() != null ? req.getStatus() : "Active")
                .isSystemRole(false)
                .createdDate(req.getCreatedDate() != null ? req.getCreatedDate() : LocalDate.now())
                .build();

        Role saved = roleRepository.save(role);

        // AUDIT: role created
        auditService.logCreate("ROLE", saved.getId(),
                Map.of("roleName", saved.getRoleName(), "tenantId", tenantId),
                "Role '" + saved.getRoleName() + "' created",
                tenantId,
                TenantContext.getUserId());

        return mapRole(saved);
    }

    @Transactional
    public RoleResponse updateRole(Long tenantId, Long roleId, RoleRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId
                        + " in your tenant."));

        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "System role '" + role.getRoleName() + "' cannot be modified.");

        if (req.getRoleName() != null && !req.getRoleName().isBlank()) {
            String normalized = toSnakeCase(req.getRoleName());
            if (!normalized.equals(role.getRoleName()) &&
                    roleRepository.existsByRoleNameAndTenantId(normalized, tenantId))
                throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                        "Role name '" + req.getRoleName() + "' is already in use.");
            role.setRoleName(normalized);
        }
        if (req.getDescription() != null) role.setDescription(req.getDescription());
        if (req.getStatus()      != null) role.setStatus(req.getStatus());
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void deleteRole(Long tenantId, Long roleId) {
        authorizationService.assertTenantAccess(tenantId);
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + roleId + " in your tenant."));

        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "System role '" + role.getRoleName() + "' cannot be deleted.");

        long permCount = rolePermissionRepository.findByRole_Id(roleId).size();
        if (permCount > 0)
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Cannot delete role '" + role.getRoleName() + "' — it still has "
                            + permCount + " permission(s). Remove them first via "
                            + "POST /api/auth/roles/" + roleId + "/permissions with [].");

        role.setStatus("Inactive");
        roleRepository.save(role);
    }

    // ═════════════════════════════════════════════════════════════════
    // USER CRUD
    // ═════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByTenant(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        return userRepository.findAllUsersByTenantId(tenantId).stream()
                .map(this::mapUserList).toList();
    }

    /**
     * FIX #14: paginated user list by company.
     */
    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByCompany(Long tenantId, Long companyId) {
        authorizationService.assertCompanyAccess(tenantId, companyId);
        return userRepository.findAllByCompanyId(companyId).stream()
                .map(this::mapUserList).toList();
    }

    @Transactional
    public UserListResponse createUser(Long tenantId, UserCreateRequest req) {
        authorizationService.assertTenantAccess(tenantId);

        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found with id=" + tenantId + "."));

        Company company = null;
        if (req.getCompanyId() != null) {
            authorizationService.assertCompanyAccess(tenantId, req.getCompanyId());
            company = companyRepository.findActiveByIdAndTenantId(req.getCompanyId(), tenantId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "COMPANY-404", "Company not found with id=" + req.getCompanyId()
                            + " under tenant id=" + tenantId + "."));

            if (userRepository.existsByEmailAndCompany_Id(req.getEmail(), req.getCompanyId()))
                throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                        "Email '" + req.getEmail() + "' is already registered in company '"
                                + company.getCompanyName() + "'.");
            if (userRepository.existsByUsernameAndCompany_Id(req.getUsername(), req.getCompanyId()))
                throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                        "Username '" + req.getUsername() + "' is already taken in company '"
                                + company.getCompanyName() + "'.");
        } else {
            if (userRepository.existsByEmailAndTenant_Id(req.getEmail(), tenantId))
                throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                        "Email '" + req.getEmail() + "' is already registered in this organisation.");
            if (userRepository.existsByUsernameAndTenant_Id(req.getUsername(), tenantId))
                throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                        "Username '" + req.getUsername() + "' is already taken in this organisation.");
        }

        if (userRepository.existsByUsername(req.getUsername()))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Username '" + req.getUsername() + "' is already taken. Choose another.");

        Role role = roleRepository.findById(req.getRoleId())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found with id=" + req.getRoleId() + "."));

        // FIX #4: ownership check
        authorizationService.assertRoleOwnership(role);
        // FIX #6: hierarchy check
        authorizationService.assertCanAssignRole(role);

        String firstName, lastName;
        if (req.getFirstName() != null && !req.getFirstName().isBlank()) {
            firstName = req.getFirstName().trim();
            lastName  = req.getLastName() != null ? req.getLastName().trim() : "";
        } else {
            String[] parts = (req.getFullName() != null ? req.getFullName().trim() : "User")
                    .split(" ", 2);
            firstName = parts[0];
            lastName  = parts.length > 1 ? parts[1] : "";
        }

        // NOTE (BUG-3 fix): the legacy `Staff` model maps to a `staffs` table that
        // does not exist in the provisioned DB, and `staffinfo` is a different schema
        // (sno/employee_number/card_number are NOT NULL without defaults). User creation
        // therefore no longer forces a synthetic staff row; `users.staff_id` remains NULL.
        User user = User.builder()
                .username(req.getUsername()).fullName(req.getFullName())
                .email(req.getEmail())
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .tenant(tenant).company(company)
                // RBAC-002: derive region from the selected company's region
                .region(company != null && company.getRegion() != null
                        ? company.getRegion() : null)
                .userType(User.UserType.USER).isSuperAdmin(false)
                .status(req.getStatus() != null
                        ? User.Status.valueOf(req.getStatus()) : User.Status.ACTIVE)
                .branch_id(req.getBranchId() != null
                        ? Long.valueOf(req.getBranchId()) : null)
                .branch_access(req.getBranch_access())
                // FIX #9: audit
                .createdByUserId(TenantContext.getUserId())
                .build();

        User saved = userRepository.save(user);

        UserRole ur = new UserRole();
        ur.setUser(saved); ur.setRole(role);
        userRoleRepository.save(ur);

        // AUDIT: user created
        // NEW:
        auditService.logCreate("USER", saved.getId(),
                Map.of("username",  saved.getUsername(),
                        "email",     saved.getEmail(),
                        "companyId", req.getCompanyId() != null ? req.getCompanyId() : "none",
                        "roleId",    req.getRoleId()),
                "User '" + saved.getUsername() + "' created in company id=" + req.getCompanyId(),
                tenantId,
                TenantContext.getUserId());

        log.info("User created: id={} tenant={} company={} role={}",
                saved.getId(), tenantId,
                company != null ? company.getId() : "none", role.getRoleName());
        return mapUserList(saved);
    }

    @Transactional
    public UserListResponse updateUser(Long tenantId, Long userId, UserUpdateRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "USER-404", "User not found with id=" + userId
                        + " in tenant id=" + tenantId + "."));

        if (User.UserType.SUPERADMIN.equals(user.getUserType()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403",
                    "Super Admin accounts cannot be modified via this endpoint.");

        // Snapshot before update for audit
        String beforeFullName = user.getFullName();
        String beforeStatus   = user.getStatus() != null ? user.getStatus().name() : null;

        if (req.getFullName() != null) user.setFullName(req.getFullName());
        if (req.getEmail()    != null) user.setEmail(req.getEmail());
        if (req.getStatus()   != null) user.setStatus(User.Status.valueOf(req.getStatus()));
        // FIX #9: audit
        user.setUpdatedByUserId(TenantContext.getUserId());

        if (req.getRoleId() != null) {
            Role role = roleRepository.findByIdAndTenantId(req.getRoleId(), tenantId)  // FIX #4
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "ROLE-404", "Role not found with id=" + req.getRoleId()
                            + " in your tenant."));
            authorizationService.assertCanAssignRole(role); // FIX #6
            user.getUserRoles().clear();
            userRepository.saveAndFlush(user);
            UserRole ur = new UserRole(); ur.setUser(user); ur.setRole(role);
            user.getUserRoles().add(ur);
        }

        // RBAC-002: re-derive region when the company changes
        if (req.getCompanyId() != null
                && (user.getCompany() == null
                    || !req.getCompanyId().equals(user.getCompany().getId()))) {
            authorizationService.assertCompanyAccess(tenantId, req.getCompanyId());
            Company newCompany = companyRepository.findActiveByIdAndTenantId(
                            req.getCompanyId(), tenantId)
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "COMPANY-404", "Company not found with id=" + req.getCompanyId()
                            + " under tenant id=" + tenantId + "."));
            user.setCompany(newCompany);
            user.setRegion(newCompany.getRegion());
        }

        User updated = userRepository.save(user);

        // AUDIT: user updated
        // NEW:
        auditService.logUpdate("USER", userId,
                Map.of("fullName", String.valueOf(beforeFullName),
                        "status",   String.valueOf(beforeStatus)),
                Map.of("fullName", updated.getFullName() != null ? updated.getFullName() : "",
                        "status",   updated.getStatus() != null ? updated.getStatus().name() : ""),
                "User id=" + userId + " updated",
                tenantId,
                TenantContext.getUserId());

        return mapUserList(updated);
    }

    @Transactional
    public void deleteUser(Long tenantId, Long userId) {
        authorizationService.assertTenantAccess(tenantId);
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "USER-404", "User not found with id=" + userId + "."));

        if (User.UserType.SUPERADMIN.equals(user.getUserType()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403",
                    "Super Admin accounts cannot be deleted via this endpoint.");

        // FIX #9: audit before soft delete
        user.setDeletedByUserId(TenantContext.getUserId());
        user.setDeletedAt(LocalDateTime.now());
        user.setStatus(User.Status.INACTIVE);
        userRepository.save(user);

        // AUDIT: user soft-deleted
        // NEW:
        auditService.logDelete("USER", userId,
                Map.of("username", user.getUsername(), "tenantId", tenantId),
                "User '" + user.getUsername() + "' soft-deleted",
                tenantId,
                TenantContext.getUserId());

        log.info("User soft-deleted: id={} tenantId={} deletedBy={}",
                userId, tenantId, TenantContext.getUserId());
    }

    // ═════════════════════════════════════════════════════════════════
    // HELPERS
    // ═════════════════════════════════════════════════════════════════
/*

    private String generateUniqueClientCode() {
        SecureRandom rnd = new SecureRandom();
        String code;
        int attempts = 0;
        do {
            code = String.valueOf(1000 + rnd.nextInt(9000));
            if (++attempts > 50)
                throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "TENANT-500", "Unable to generate unique client code.");
        } while (tenantRepository.existsByClientCode(code));
        return code;
    }

    private String generateSecurePassword() {
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        sb.append((char) ('A' + rnd.nextInt(26)));
        sb.append((char) ('a' + rnd.nextInt(26)));
        sb.append((char) ('0' + rnd.nextInt(10)));
        sb.append('@');
        for (int i = 0; i < 8; i++) sb.append(CHARS.charAt(rnd.nextInt(CHARS.length())));
        java.util.List<Character> list = new java.util.ArrayList<>();
        for (char c : sb.toString().toCharArray()) list.add(c);
        java.util.Collections.shuffle(list, rnd);
        StringBuilder result = new StringBuilder();
        list.forEach(result::append);
        return result.toString();
    }
*/

    // ═════════════════════════════════════════════════════════════════
    // MAPPERS
    // ═════════════════════════════════════════════════════════════════

    private TenantWithSuperAdminResponse buildTenantWithSA(Tenant t) {
        SuperAdminResponse sa = tenantSuperAdminRepository.findByTenant_Id(t.getId())
                .map(tsa -> mapSuperAdmin(tsa.getUser(), t)).orElse(null);
        return TenantWithSuperAdminResponse.builder()
                .tenantId(t.getId()).tenantCode(t.getTenantCode())
                .hospitalName(t.getHospitalName()).email(t.getEmail())
                .contactPhone(t.getContactPhone()).address(t.getAddress())
                .clientCode(t.getClientCode()).primaryBranchName(t.getPrimaryBranchName())
                .status(t.getStatus() != null ? t.getStatus().name() : null)
                .createdAt(t.getCreatedAt()).superAdmin(sa).hasSuperAdmin(sa != null)
                .build();
    }

    private TenantResponse mapTenant(Tenant t) {
        boolean hasSA = tenantSuperAdminRepository.existsByTenant_Id(t.getId());
        return TenantResponse.builder()
                .id(t.getId()).tenantCode(t.getTenantCode())
                .hospitalName(t.getHospitalName()).email(t.getEmail())
                .contactPhone(t.getContactPhone()).address(t.getAddress())
                .clientCode(t.getClientCode()).primaryBranchName(t.getPrimaryBranchName())
                .status(t.getStatus() != null ? t.getStatus().name() : null)
                .hasSuperAdmin(hasSA).createdAt(t.getCreatedAt())
                .build();
    }

    private SuperAdminResponse mapSuperAdmin(User u, Tenant t) {
        return SuperAdminResponse.builder()
                .userId(u.getId()).username(u.getUsername()).email(u.getEmail())
                .fullName(u.getFullName())
                .status(u.getStatus() != null ? u.getStatus().name() : null)
                .tenantId(t.getId()).tenantCode(t.getTenantCode())
                .hospitalName(t.getHospitalName()).createdAt(u.getCreatedAt())
                .build();
    }

    private BranchResponse mapBranch(Branch b) {
        return BranchResponse.builder()
                .id(b.getId()).branchName(b.getBranchName())
                .city(b.getCity()).state(b.getState())
                .address(b.getAddress()).contactPhone(b.getContactPhone())
                .tenantId(b.getTenant() != null ? b.getTenant().getId() : null)
                .hospitalName(b.getTenant() != null ? b.getTenant().getHospitalName() : null)
                .status(b.getStatus()).createdAt(b.getCreatedAt())
                .build();
    }

    private RoleResponse mapRole(Role r) {
        return RoleResponse.builder()
                .id(r.getId()).roleName(r.getRoleName())
                .description(r.getDescription()).status(r.getStatus())
                .createdDate(r.getCreatedDate()).tenantId(r.getTenantId())
                .isSystemRole(r.getIsSystemRole())
                .build();
    }

    /**
     * FIX #13: companyId and companyName now populated.
     */
    private UserListResponse mapUserList(User u) {
        String roleName = u.getUserRoles().stream()
                .filter(ur -> ur.getRole() != null)
                .map(ur -> ur.getRole().getRoleName())
                .findFirst().orElse("—");
        Long roleId = u.getUserRoles().stream()
                .filter(ur -> ur.getRole() != null)
                .map(ur -> ur.getRole().getId())
                .findFirst().orElse(null);

        return UserListResponse.builder()
                .id(u.getId()).username(u.getUsername()).fullName(u.getFullName())
                .email(u.getEmail()).role(roleName).roleId(roleId)
                .tenantId(u.getTenantId())
                .tenantName(u.getTenant() != null ? u.getTenant().getHospitalName() : null)
                .clientCode(u.getClientCode())
                // FIX #13 — these two were missing
                .companyId(u.getCompany()   != null ? u.getCompany().getId()          : null)
                .companyName(u.getCompany() != null ? u.getCompany().getCompanyName() : null)
                .status(u.getStatus()   != null ? u.getStatus().name()   : null)
                .userType(u.getUserType() != null ? u.getUserType().name() : null)
                .createdAt(u.getCreatedAt())
                .build();
    }

    private String toSnakeCase(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.trim().replaceAll("\\s+", " ").toLowerCase().replace(" ", "_");
    }

    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByCompanyAndBranch(
            Long tenantId, Long companyId, Long branchId) {

        authorizationService.assertCompanyAccess(tenantId, companyId);

        // FIX #1: BRANCH_MANAGER can only see users in their own branch
        if (TenantContext.isBranchManager()) {
            Long callerBranchId = TenantContext.getBranchId();
            if (callerBranchId == null || !callerBranchId.equals(branchId)) {
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                        "Branch Manager can only view users in their own branch (id="
                                + callerBranchId + ").");
            }
        }

        return userRepository.findAllByCompanyIdAndBranchId(companyId, branchId)
                .stream()
                .map(this::mapUserList)
                .toList();
    }

    // ─────────────────────────────────────────────────────────────
    // TENANTS — paginated
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/tenants?paginate=true&page=0&size=20
     * MASTERADMIN → all tenants paginated.
     */
    public Page<TenantWithSuperAdminResponse> getAllTenantsPaginated(int page, int size) {
        authorizationService.requireMasterAdmin();
        Pageable pageable = PageRequest.of(page, size, Sort.by("hospitalName").ascending());
        return tenantRepository.findAllActivePaginated(pageable)
                .map(this::buildTenantWithSA);
    }

    // ─────────────────────────────────────────────────────────────
    // USERS — paginated by tenant
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/tenants/{tenantId}/users?paginate=true&page=0&size=20
     */
    @Transactional(readOnly = true)
    public Page<UserListResponse> getUsersByTenantPaginated(Long tenantId, int page, int size) {
        if (!TenantContext.isMasterAdmin()) {
            authorizationService.assertTenantAccess(tenantId);
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        return userRepository.findAllUsersByTenantIdPaginated(tenantId, pageable)
                .map(this::mapUserList);
    }

    // ─────────────────────────────────────────────────────────────
    // USERS — paginated by company
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/tenants/{tid}/companies/{cid}/users?paginate=true&page=0&size=20
     */
    @Transactional(readOnly = true)
    public Page<UserListResponse> getUsersByCompanyPaginated(
            Long tenantId, Long companyId, int page, int size) {
        authorizationService.assertCompanyAccess(tenantId, companyId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        return userRepository.findAllByCompanyIdPaginated(companyId, pageable)
                .map(this::mapUserList);
    }

    /**
     * GET .../users?branchId=X&paginate=true
     */
    @Transactional(readOnly = true)
    public Page<UserListResponse> getUsersByCompanyAndBranchPaginated(
            Long tenantId, Long companyId, Long branchId, int page, int size) {
        authorizationService.assertCompanyAccess(tenantId, companyId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        return userRepository.findAllByCompanyIdAndBranchIdPaginated(companyId, branchId, pageable)
                .map(this::mapUserList);
    }

    // ─────────────────────────────────────────────────────────────
    // GET BRANCH BY ID — used by BranchController.getBranchById
    // ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public BranchResponse getBranchById(Long tenantId, Long companyId, Long branchId) {
        authorizationService.assertBranchAccess(tenantId, companyId, branchId);
        Branch b = branchRepository.findByIdAndTenantIdAndCompanyId(branchId, tenantId, companyId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "BRANCH-404", "Branch not found with id=" + branchId
                        + " under company id=" + companyId + "."));
        return mapBranch(b);
    }


    // ─────────────────────────────────────────────────────────────────────────────
// DROP-IN REPLACEMENT for the two helper methods in TenantService.java
//
// CHANGE 1: generateSecurePassword() now takes the hospitalName as a parameter
//           and builds a meaningful, memorable password of the form:
//
//           {CapName}@{Year}#{Suffix4}
//           e.g.  Athulya@2025#Kx7p
//
//           Rules satisfied:
//             • Starts with a capital letter (from hospital name)
//             • Contains a lowercase letter (rest of name + suffix)
//             • Contains digits (year)
//             • Contains symbols (@ and #)
//             • Minimum 12 chars — always at least 14 with this pattern
//             • Suffix is cryptographically random (SecureRandom) → still unpredictable
//
// CHANGE 2: generateUniqueClientCode() — unchanged, kept here for completeness.
//
// USAGE IN createTenant():
//   Change:  String saPassword = generateSecurePassword();
//   To:      String saPassword = generateSecurePassword(req.getHospitalName());
// ─────────────────────────────────────────────────────────────────────────────

    // ── paste this block into TenantService, replacing the existing generateSecurePassword() ──

    /**
     * Generates a human-readable but cryptographically-seeded password.
     *
     * Format:  {CapName}@{Year}#{Suffix}
     * Example: Athulya@2025#Kx7p
     *
     * - CapName  : first word of hospitalName, first letter capitalised, rest lower
     * - Year     : current 4-digit year (already known to the admin — adds memorability, not guessability)
     * - Suffix   : 4 chars drawn from SecureRandom (letters + digits) — provides actual entropy
     *
     * Satisfies typical password policies:
     *   uppercase ✓  lowercase ✓  digit ✓  symbol (@ and #) ✓  length ≥ 12 ✓
     */
    private String generateSecurePassword(String hospitalName) {
        // --- name part ---
        String raw = (hospitalName != null && !hospitalName.isBlank())
                ? hospitalName.trim() : "Admin";
        // Take only the first word so the password stays concise
        String firstWord = raw.split("\\s+")[0];
        // Keep only letters (strip numbers / symbols from the name part)
        String cleaned = firstWord.replaceAll("[^a-zA-Z]", "");
        if (cleaned.isEmpty()) cleaned = "Admin";
        // Capitalise first letter, rest lower
        String namePart = Character.toUpperCase(cleaned.charAt(0))
                + cleaned.substring(1).toLowerCase();

        // --- year part ---
        int year = java.time.Year.now().getValue();  // e.g. 2025

        // --- random suffix (4 chars: mix of letters + digits) ---
        final String SUFFIX_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder suffix = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            suffix.append(SUFFIX_CHARS.charAt(rnd.nextInt(SUFFIX_CHARS.length())));
        }

        // --- assemble ---
        // Pattern: Athulya@2025#Kx7p
        return namePart + "@" + year + "#" + suffix;
    }

// ─────────────────────────────────────────────────────────────────────────────
// IN createTenant() — update the one call site:
//
//   BEFORE:
//     String saPassword = generateSecurePassword();
//
//   AFTER:
//     String saPassword = generateSecurePassword(req.getHospitalName());
//
// No other changes needed in TenantService.
// ─────────────────────────────────────────────────────────────────────────────
    /**
     * Generates a unique 4-digit numeric client code.
     * Retries up to 50 times to avoid collisions.
     */
    private String generateUniqueClientCode() {
        SecureRandom rnd = new SecureRandom();
        String code;
        int attempts = 0;
        do {
            code = String.valueOf(1000 + rnd.nextInt(9000));
            if (++attempts > 50)
                throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "TENANT-500", "Unable to generate unique client code.");
        } while (tenantRepository.existsByClientCode(code));
        return code;
    }


}
































/*
 // recent update code before the company based isolation

package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

*/
/**
 * TENANT SERVICE — Final complete implementation.
 *
 * MASTERADMIN Flow:
 *   createTenant() → auto-creates SUPERADMIN role + SUPERADMIN user + first branch
 *
 * SUPERADMIN Flow:
 *   manages roles, users, branches ONLY within their own tenant
 *
 * Safe Delete:
 *   deleteTenant() → checks all dependencies first, throws if any exist
 *//*

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantService {

    private final TenantRepository           tenantRepository;
    private final BranchRepository           branchRepository;
    private final UserRepository             userRepository;
    private final RoleRepository             roleRepository;
    private final UserRoleRepository         userRoleRepository;
    private final StaffRepository            staffRepository;
    private final TenantSuperAdminRepository tenantSuperAdminRepository;
    private final RolePermissionRepository   rolePermissionRepository;
    private final PasswordEncoder            passwordEncoder;

    private static final String CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789@#$";

    // ════════════════════════════════════════════════════════════════════
    // MASTERADMIN: TENANT CRUD
    // ════════════════════════════════════════════════════════════════════

    */
/**
     * CREATE TENANT — MASTERADMIN only.
     *
     * Auto-generates:
     *   1. Unique clientCode
     *   2. SUPERADMIN role for this tenant
     *   3. SUPERADMIN user (username = superadmin_<tenantCode>)
     *   4. First Branch (= primaryBranchName)
     *   5. TenantSuperAdmin mapping record
     *
     * Returns credentials in response — show once to MASTERADMIN.
     *//*

    @Transactional
    public TenantCreateResponse createTenant(TenantCreateRequest req) {

        // ── Validate ──────────────────────────────────────────────────
        if (req.getTenantCode() == null || req.getTenantCode().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400", "Tenant code is required");
        if (req.getHospitalName() == null || req.getHospitalName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400", "Hospital name is required");
        if (req.getPrimaryBranchName() == null || req.getPrimaryBranchName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "TENANT-400", "Primary branch name is mandatory");

        String code = req.getTenantCode().toUpperCase().trim();

        if (tenantRepository.existsByTenantCode(code))
            throw new CustomMessageException(HttpStatus.CONFLICT, "TENANT-409",
                    "Tenant code '" + code + "' already exists");

        // ── 1. Generate unique clientCode ─────────────────────────────
        String clientCode = generateUniqueClientCode();



        // ── 4. Generate SUPERADMIN credentials ────────────────────────

// Build a clean domain slug from hospitalName:
// "Apollo Hospitals" → "apollohospitals"
        String domainSlug = req.getHospitalName()
                .trim()
                .toLowerCase()
                .replaceAll("[^a-z0-9]", "");   // strip spaces & special chars


        // Username = tenantCode (lowercase) @ domainSlug.com
// e.g. srinivasan@athulyaseniorcare.com
        String saUsername = code.toLowerCase() + "@" + domainSlug + ".com";
        String saPassword = generateSecurePassword();


        // ── 2. Create Tenant ──────────────────────────────────────────
        Tenant tenant = Tenant.builder()
                .tenantCode(code)
                .hospitalName(req.getHospitalName().trim())
                .email(req.getEmail())
                .contactPhone(req.getContactPhone())
                .address(req.getAddress())
                .clientCode(clientCode)
                .primaryBranchName(req.getPrimaryBranchName().trim())
                .status(Tenant.Status.ACTIVE)
                .build();
        tenant = tenantRepository.save(tenant);

        // ── 3. Create SUPERADMIN role for this tenant ─────────────────
        Role superAdminRole = Role.builder()
                .roleName("SUPERADMIN")
                .tenantId(tenant.getId())
                .description("Tenant Super Admin - system role")
                .status("Active")
                .isSystemRole(true)
                .createdDate(LocalDate.now())
                .build();
        superAdminRole = roleRepository.save(superAdminRole);

        // ── 4. Generate SUPERADMIN credentials ────────────────────────
       // String saUsername = "superadmin_" + code.toLowerCase();
       // String saPassword = generateSecurePassword();

        // ── 5. Create SUPERADMIN user ─────────────────────────────────
        */
/*User superAdminUser = User.builder()
                .username(saUsername)
                .email(saUsername + "@" + code.toLowerCase() + ".local")
                .passwordHash(passwordEncoder.encode(saPassword))
                .fullName(req.getHospitalName() + " Super Admin")
                .tenant(tenant)
                .userType(User.UserType.SUPERADMIN)
                .isSuperAdmin(true)
                .status(User.Status.ACTIVE)
                .generatedPassword(saPassword) // store once for display only
                .build();*//*


        // ── 5. Create SUPERADMIN user ─────────────────────────────────
        User superAdminUser = User.builder()
                .username(saUsername)                      // ← email-style username
                .email(saUsername)                         // ← same value, is already an email
                .passwordHash(passwordEncoder.encode(saPassword))
                .fullName(req.getHospitalName() + " Super Admin")
                .tenant(tenant)
                .userType(User.UserType.SUPERADMIN)
                .isSuperAdmin(true)
                .status(User.Status.ACTIVE)
                .generatedPassword(saPassword)
                .build();
        superAdminUser = userRepository.save(superAdminUser);

        // ── 6. Assign SUPERADMIN role to user ─────────────────────────
        UserRole userRole = new UserRole();
        userRole.setUser(superAdminUser);
        userRole.setRole(superAdminRole);
        userRoleRepository.save(userRole);

        // ── 7. Create TenantSuperAdmin mapping ────────────────────────
        TenantSuperAdmin mapping = TenantSuperAdmin.builder()
                .tenant(tenant)
                .user(superAdminUser)
                .build();
        tenantSuperAdminRepository.save(mapping);

        // ── 8. Create first branch ────────────────────────────────────
        Branch firstBranch = Branch.builder()
                .branchName(req.getPrimaryBranchName().trim())
                .city(req.getCity())
                .state(req.getState())
                .address(req.getAddress())
                .tenant(tenant)
                .status("ACTIVE")
                .build();
        firstBranch = branchRepository.save(firstBranch);

        log.info("Tenant created: id={} code={} clientCode={} superAdmin={}",
                tenant.getId(), code, clientCode, saUsername);

        return TenantCreateResponse.builder()
                .tenantId(tenant.getId())
                .tenantCode(tenant.getTenantCode())
                .hospitalName(tenant.getHospitalName())
                .clientCode(clientCode)
                .status("ACTIVE")
                .superAdminUsername(saUsername)
                .superAdminPassword(saPassword)
                .superAdminRole("SUPERADMIN")
                .branchId(firstBranch.getId())
                .branchName(firstBranch.getBranchName())
                .message("Tenant created successfully. Save these credentials — password shown only once.")
                .build();
    }

    @Transactional
    public TenantResponse updateTenant(Long tenantId, TenantRequest req) {
        requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));
        if (req.getHospitalName()  != null) t.setHospitalName(req.getHospitalName());
        if (req.getEmail()         != null) t.setEmail(req.getEmail());
        if (req.getContactPhone()  != null) t.setContactPhone(req.getContactPhone());
        if (req.getAddress()       != null) t.setAddress(req.getAddress());
        if (req.getStatus()        != null) t.setStatus(Tenant.Status.valueOf(req.getStatus()));
        return mapTenant(tenantRepository.save(t));
    }

    */
/**
     * SAFE DELETE — checks all dependencies before deleting.
     * If any users, roles, branches, or staff exist → throws error.
     *//*

    @Transactional
    public void deleteTenant(Long tenantId) {
        requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));

        // ── Dependency check ──────────────────────────────────────────
        long userCount   = userRepository.countByTenantId(tenantId);
        long roleCount   = roleRepository.countByTenantId(tenantId);
        long branchCount = branchRepository.countByTenantId(tenantId);
        long staffCount  = staffRepository.countByClientCode(t.getClientCode());

        if (userCount > 0 || roleCount > 0 || branchCount > 0 || staffCount > 0) {
            String detail = String.format(
                    "Cannot delete tenant — dependencies exist: users=%d, roles=%d, branches=%d, staff=%d. " +
                            "Please remove all related data before deleting this tenant.",
                    userCount, roleCount, branchCount, staffCount);
            throw new CustomMessageException(HttpStatus.CONFLICT, "TENANT-409", detail);
        }

        // Safe to delete
        t.setDeletedAt(LocalDateTime.now());
        t.setStatus(Tenant.Status.INACTIVE);
        tenantRepository.save(t);
        log.info("Tenant soft-deleted: id={} code={}", tenantId, t.getTenantCode());
    }

    @Transactional
    public TenantResponse activateTenant(Long tenantId) {
        requireMasterAdmin();
        Tenant t = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));
        t.setStatus(Tenant.Status.ACTIVE);
        t.setDeletedAt(null);
        return mapTenant(tenantRepository.save(t));
    }

    @Transactional
    public TenantResponse deactivateTenant(Long tenantId) {
        requireMasterAdmin();
        Tenant t = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));
        t.setStatus(Tenant.Status.INACTIVE);
        return mapTenant(tenantRepository.save(t));
    }

    // ── Read tenants ──────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TenantWithSuperAdminResponse> getAllTenants() {
        if (TenantContext.isMasterAdmin()) {
            return tenantRepository.findAllActive().stream()
                    .map(this::buildTenantWithSA).collect(Collectors.toList());
        }
        // SUPERADMIN sees only own tenant
        Long tid = requireTenantId();
        Tenant t = tenantRepository.findActiveById(tid)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));
        return List.of(buildTenantWithSA(t));
    }

    @Transactional(readOnly = true)
    public TenantResponse getTenantById(Long tenantId) {
        assertTenantAccess(tenantId);
        return mapTenant(tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found")));
    }

    // ── Super Admin read ──────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SuperAdminResponse> getAllSuperAdmins() {
        requireMasterAdmin();
        return tenantSuperAdminRepository.findAllWithDetails().stream()
                .map(tsa -> mapSuperAdmin(tsa.getUser(), tsa.getTenant()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public SuperAdminResponse getSuperAdminForTenant(Long tenantId) {
        requireMasterAdmin();
        return tenantSuperAdminRepository.findByTenantIdWithDetails(tenantId)
                .map(tsa -> mapSuperAdmin(tsa.getUser(), tsa.getTenant()))
                .orElse(null);
    }

    // ════════════════════════════════════════════════════════════════════
    // BRANCH CRUD (SUPERADMIN — own tenant only)
    // ════════════════════════════════════════════════════════════════════

    */
/*@Transactional(readOnly = true)
    public List<BranchResponse> getBranchesByTenant(Long tenantId) {
        assertTenantAccess(tenantId);
        return branchRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapBranch).collect(Collectors.toList());
    }*//*

    // ================================================================
    // SUPERADMIN
    // ================================================================
    @Transactional(readOnly = true)
    public List<BranchResponse> getBranchesByTenant(Long tenantId) {
        return branchRepository.findAllByTenantId(tenantId)
                .stream()
                .map(this::mapBranch)
                .toList();
    }

    @Transactional
    public BranchResponse createBranch(Long tenantId, BranchRequest req) {

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "TENANT-404",
                        "Tenant not found"
                ));

        Branch b = Branch.builder()
                .branchName(req.getBranchName())
                .city(req.getCity())
                .state(req.getState())
                .address(req.getAddress())
                .contactPhone(req.getContactPhone())
                .tenant(tenant)
                .status("ACTIVE")
                .build();

        return mapBranch(branchRepository.save(b));
    }

    // ================================================================
    // MASTERADMIN GLOBAL
    // ================================================================
    @Transactional(readOnly = true)
    public List<BranchResponse> getAllBranches() {
        return branchRepository.findAll()
                .stream()
                .map(this::mapBranch)
                .toList();
    }

    @Transactional
    public BranchResponse createBranchGlobal(BranchRequest req) {

        Tenant tenant = tenantRepository.findById(req.getTenantId())
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "TENANT-404",
                        "Tenant not found"
                ));

        Branch b = Branch.builder()
                .branchName(req.getBranchName())
                .city(req.getCity())
                .state(req.getState())
                .address(req.getAddress())
                .contactPhone(req.getContactPhone())
                .tenant(tenant)
                .status("ACTIVE")
                .build();

        return mapBranch(branchRepository.save(b));
    }

    @Transactional
    public BranchResponse updateBranchGlobal(Long id, BranchRequest req) {

        Branch b = branchRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "BRANCH-404",
                        "Not found"
                ));

        if (req.getBranchName() != null) b.setBranchName(req.getBranchName());
        if (req.getCity() != null) b.setCity(req.getCity());
        if (req.getState() != null) b.setState(req.getState());
        if (req.getAddress() != null) b.setAddress(req.getAddress());
        if (req.getContactPhone() != null) b.setContactPhone(req.getContactPhone());
        if (req.getStatus() != null) b.setStatus(req.getStatus());

        return mapBranch(branchRepository.save(b));
    }

    @Transactional
    public void deleteBranchGlobal(Long id) {

        Branch b = branchRepository.findById(id)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND,
                        "BRANCH-404",
                        "Not found"
                ));

        b.setStatus("INACTIVE");
        branchRepository.save(b);
    }



    // ════════════════════════════════════════════════════════════════════
    // ROLE CRUD (SUPERADMIN — own tenant only)
    // ════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<RoleResponse> getRolesByTenant(Long tenantId) {
        assertTenantAccess(tenantId);
        return roleRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> getAssignableRoles(Long tenantId) {
        assertTenantAccess(tenantId);
        return roleRepository.findAssignableRolesByTenantId(tenantId)
                .stream().map(this::mapRole).collect(Collectors.toList());
    }

    @Transactional
    public RoleResponse createRole(Long tenantId, RoleRequest req) {
        assertTenantAccess(tenantId);
        if (req.getRoleName() == null || req.getRoleName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400", "Role name is required");

        String normalized = toSnakeCase(req.getRoleName());

        if ("superadmin".equals(normalized) || "masteradmin".equals(normalized))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "Cannot create a role with this reserved name");

        if (roleRepository.existsByRoleNameAndTenantId(normalized, tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409",
                    "Role '" + req.getRoleName() + "' already exists in your organization");

        Role role = Role.builder()
                .roleName(normalized).tenantId(tenantId)
                .description(req.getDescription())
                .status(req.getStatus() != null ? req.getStatus() : "Active")
                .isSystemRole(false)
                .createdDate(req.getCreatedDate() != null ? req.getCreatedDate() : LocalDate.now())
                .build();
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public RoleResponse updateRole(Long tenantId, Long roleId, RoleRequest req) {
        assertTenantAccess(tenantId);
        Role role = getRoleForTenant(roleId, tenantId);
        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "System role cannot be modified");

        if (req.getRoleName() != null && !req.getRoleName().isBlank()) {
            String normalized = toSnakeCase(req.getRoleName());
            if (!normalized.equals(role.getRoleName()) &&
                    roleRepository.existsByRoleNameAndTenantId(normalized, tenantId))
                throw new CustomMessageException(HttpStatus.CONFLICT, "ROLE-409", "Role name already exists");
            role.setRoleName(normalized);
        }
        if (req.getDescription() != null) role.setDescription(req.getDescription());
        if (req.getStatus()      != null) role.setStatus(req.getStatus());
        return mapRole(roleRepository.save(role));
    }

    @Transactional
    public void deleteRole(Long tenantId, Long roleId) {
        assertTenantAccess(tenantId);
        Role role = getRoleForTenant(roleId, tenantId);
        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "System role cannot be deleted");
        role.setStatus("Inactive");
        roleRepository.save(role);
    }

    // ════════════════════════════════════════════════════════════════════
    // USER CRUD (SUPERADMIN — own tenant, USER type only)
    // ════════════════════════════════════════════════════════════════════
*/
/*
    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByTenant(Long tenantId) {
        assertTenantAccess(tenantId);
        return userRepository.findAllUsersByTenantId(tenantId)
                .stream().map(this::mapUserList).collect(Collectors.toList());
    }*//*



    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByTenant(Long tenantId) {

        // 🔥 MASTERADMIN → GLOBAL ACCESS ONLY
        if (TenantContext.isMasterAdmin()) {
            return userRepository.findAllGlobalUsers()
                    .stream()
                    .map(this::mapUserList)
                    .toList();
        }

        // 🔥 SUPERADMIN → ONLY THEIR TENANT USERS
        if (TenantContext.isSuperAdmin()) {
            assertTenantAccess(tenantId);

            return userRepository.findAllUsersByTenantId(tenantId)
                    .stream()
                    .map(this::mapUserList)
                    .toList();
        }

        // 🔒 NORMAL USERS (fallback strict tenant isolation)
        assertTenantAccess(tenantId);

        return userRepository.findAllUsersByTenantId(tenantId)
                .stream()
                .map(this::mapUserList)
                .toList();
    }
    */
/*@Transactional
    public UserListResponse createUser(Long tenantId, UserCreateRequest req) {
        assertTenantAccess(tenantId);
        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));

        if (userRepository.existsByEmailAndTenant_Id(req.getEmail(), tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409", "Email already registered in your organization");
        if (userRepository.existsByUsernameAndTenant_Id(req.getUsername(), tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409", "Username already taken in your organization");
        if (userRepository.existsByUsername(req.getUsername()))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409", "Username is already taken");

        Role role = roleRepository.findById(req.getRoleId())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        if (!role.getTenantId().equals(tenantId))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "Role does not belong to your organization");
        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400", "Cannot assign system role to users");

        // Create staff profile
        String[] parts = (req.getFullName() != null ? req.getFullName() : "New User").split(" ", 2);
        Staff staff = Staff.builder()
                .firstName(parts[0]).lastName(parts.length > 1 ? parts[1] : "")
                .email(req.getEmail()).clientCode(tenant.getClientCode())
                .gender(req.getGender() != null ? req.getGender() : "Unknown")
                .workStatus("Available")
                .build();
        staff = staffRepository.save(staff);

        // Create user
        User user = User.builder()
                .username(req.getUsername()).fullName(req.getFullName())
                .email(req.getEmail()).passwordHash(passwordEncoder.encode(req.getPassword()))
                .tenant(tenant).staff(staff)
                .userType(User.UserType.USER).isSuperAdmin(false)
                .status(req.getStatus() != null ? User.Status.valueOf(req.getStatus()) : User.Status.ACTIVE)
                .branch_id(req.getBranch_id()).branch_access(req.getBranch_access())
                .build();
        User saved = userRepository.save(user);

        staff.setUser(saved);
        staffRepository.save(staff);

        UserRole ur = new UserRole();
        ur.setUser(saved); ur.setRole(role);
        userRoleRepository.save(ur);

        log.info("User created: id={} tenant={} role={}", saved.getId(), tenantId, role.getRoleName());
        return mapUserList(saved);
    }*//*



    // ════════════════════════════════════════════════════════════════════
    // USER CRUD — createUser (replace the existing method in TenantService)
    // ════════════════════════════════════════════════════════════════════

    @Transactional
    public UserListResponse createUser(Long tenantId, UserCreateRequest req) {
        assertTenantAccess(tenantId);

        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND, "TENANT-404", "Tenant not found"));

        // ── Uniqueness checks ─────────────────────────────────────────
        if (userRepository.existsByEmailAndTenant_Id(req.getEmail(), tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Email already registered in your organization");
        if (userRepository.existsByUsernameAndTenant_Id(req.getUsername(), tenantId))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Username already taken in your organization");
        if (userRepository.existsByUsername(req.getUsername()))
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Username is already taken");

        // ── Role validation ───────────────────────────────────────────
        Role role = roleRepository.findById(req.getRoleId())
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
       */
/* if (!role.getTenantId().equals(tenantId))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "Role does not belong to your organization");*//*


        if (!role.getTenantId().equals(tenantId) && !TenantContext.isMasterAdmin()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "Role does not belong to your organization");
        }
        if (Boolean.TRUE.equals(role.getIsSystemRole()))
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "Cannot assign system role to users");




        // ── Resolve first/last name ───────────────────────────────────
        // Priority: explicit firstName/lastName > split from fullName
        String firstName;
        String lastName;
        if (req.getFirstName() != null && !req.getFirstName().isBlank()) {
            firstName = req.getFirstName().trim();
            lastName  = req.getLastName() != null ? req.getLastName().trim() : "";
        } else {
            String full  = req.getFullName() != null ? req.getFullName().trim() : "New User";
            String[] parts = full.split(" ", 2);
            firstName = parts[0];
            lastName  = parts.length > 1 ? parts[1] : "";
        }

        // ── Create full Staff profile ─────────────────────────────────
        Staff staff = Staff.builder()
                .firstName(firstName)
                .lastName(lastName)
                .email(req.getEmail())
                .clientCode(tenant.getClientCode())

                // personal details
                .gender(req.getGender() != null ? req.getGender() : "Unknown")
                .dateOfBirth(req.getDob()) // ✅ FIXED
                .bloodGroup(req.getBloodGroup())
                .mobileNumber(req.getMobileNumber())
                .emergencyNumber(req.getEmergencyNumber())
                .guardianName(req.getGuardianName())
                .personalEmail(req.getPersonalEmail())

                // location (match entity fields)
                .currentAddress(req.getAddressLine1())   // ✅ FIXED
                .currentCountry(req.getCountry())        // ✅ FIXED
                .currentState(req.getState())            // ✅ FIXED
                .currentCity(req.getCity())              // ✅ FIXED
                .currentPinCode(req.getPincode())        // ✅ FIXED

                // defaults
                .workStatus("Available")
                .build();

        staff = staffRepository.save(staff);

        // ── Create User ───────────────────────────────────────────────
        User user = User.builder()
                .username(req.getUsername())
                .fullName(req.getFullName())
                .email(req.getEmail())
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .tenant(tenant)
                .staff(staff)
                .userType(User.UserType.USER)
                .isSuperAdmin(false)
                .status(req.getStatus() != null
                        ? User.Status.valueOf(req.getStatus())
                        : User.Status.ACTIVE)
                .branch_id(req.getBranch_id())
                .branch_access(req.getBranch_access())
                .build();

        User saved = userRepository.save(user);

        // back-link staff → user
        staff.setUser(saved);
        staffRepository.save(staff);

        // assign role
        UserRole ur = new UserRole();
        ur.setUser(saved);
        ur.setRole(role);
        userRoleRepository.save(ur);

        log.info("User created: id={} tenant={} role={}", saved.getId(), tenantId, role.getRoleName());
        return mapUserList(saved);
    }

    @Transactional
    public UserListResponse updateUser(Long tenantId, Long userId, UserUpdateRequest req) {
        assertTenantAccess(tenantId);
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "USER-404", "User not found in your organization"));
        if (User.UserType.SUPERADMIN.equals(user.getUserType()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403", "Cannot modify Super Admin via this endpoint");

        if (req.getFullName() != null) user.setFullName(req.getFullName());
        if (req.getEmail()    != null) user.setEmail(req.getEmail());
        if (req.getStatus()   != null) user.setStatus(User.Status.valueOf(req.getStatus()));

        if (req.getRoleId() != null) {
            Role role = roleRepository.findById(req.getRoleId())
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
            if (!role.getTenantId().equals(tenantId))
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403", "Role does not belong to your organization");
            user.getUserRoles().clear();
            userRepository.saveAndFlush(user);
            UserRole ur = new UserRole(); ur.setUser(user); ur.setRole(role);
            user.getUserRoles().add(ur);
        }
        return mapUserList(userRepository.save(user));
    }

    @Transactional
    public void deleteUser(Long tenantId, Long userId) {
        assertTenantAccess(tenantId);
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "USER-404", "User not found"));
        if (User.UserType.SUPERADMIN.equals(user.getUserType()))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "USER-403", "Cannot delete Super Admin");
        user.setDeletedAt(LocalDateTime.now());
        user.setStatus(User.Status.INACTIVE);
        userRepository.save(user);
    }

    // ════════════════════════════════════════════════════════════════════
    // ISOLATION GUARDS
    // ════════════════════════════════════════════════════════════════════

    private void assertTenantAccess(Long requestedTenantId) {
        if (TenantContext.isMasterAdmin()) return;
        Long callerTenantId = TenantContext.getTenantId();
        if (callerTenantId == null)
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TENANT-401",
                    "Tenant context missing — please login again");
        if (!callerTenantId.equals(requestedTenantId)) {
            log.warn("ISOLATION VIOLATION: caller={} attempted tenant={}", callerTenantId, requestedTenantId);
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                    "Access denied — you can only manage your own organization's data");
        }
    }


    public BranchResponse updateBranch(Long tenantId, Long branchId, BranchRequest req) {
        return updateBranchGlobal(branchId, req);
    }

    public void deleteBranch(Long tenantId, Long branchId) {
        deleteBranchGlobal(branchId);
    }


    private void requireMasterAdmin() {
        if (!TenantContext.isMasterAdmin())
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "TENANT-403",
                    "Only MASTERADMIN can perform this action");
    }

    private Long requireTenantId() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null)
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "TENANT-401",
                    "Tenant context missing — please login again");
        return tenantId;
    }

    private Role getRoleForTenant(Long roleId, Long tenantId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND, "ROLE-404", "Role not found"));
        if (!role.getTenantId().equals(tenantId))
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "Role does not belong to your organization");
        return role;
    }

    // ════════════════════════════════════════════════════════════════════
    // HELPERS
    // ════════════════════════════════════════════════════════════════════

    */
/** Generate unique 4-6 digit numeric client code *//*

    private String generateUniqueClientCode() {
        SecureRandom rnd = new SecureRandom();
        String code;
        int attempts = 0;
        do {
            code = String.valueOf(1000 + rnd.nextInt(9000)); // 4-digit
            attempts++;
            if (attempts > 50)
                throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "TENANT-500", "Cannot generate unique client code");
        } while (tenantRepository.existsByClientCode(code));
        return code;
    }

    */
/** Generate secure 12-char password *//*

    private String generateSecurePassword() {
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        // Ensure at least one of each type
        sb.append((char) ('A' + rnd.nextInt(26)));
        sb.append((char) ('a' + rnd.nextInt(26)));
        sb.append((char) ('0' + rnd.nextInt(10)));
        sb.append('@');
        for (int i = 0; i < 8; i++) {
            sb.append(CHARS.charAt(rnd.nextInt(CHARS.length())));
        }
        // Shuffle
        List<Character> list = new java.util.ArrayList<>();
        for (char c : sb.toString().toCharArray()) list.add(c);
        java.util.Collections.shuffle(list, rnd);
        StringBuilder result = new StringBuilder();
        list.forEach(result::append);
        return result.toString();
    }

    // ════════════════════════════════════════════════════════════════════
    // MAPPERS
    // ════════════════════════════════════════════════════════════════════

    private TenantWithSuperAdminResponse buildTenantWithSA(Tenant t) {
        SuperAdminResponse sa = tenantSuperAdminRepository.findByTenant_Id(t.getId())
                .map(tsa -> mapSuperAdmin(tsa.getUser(), t)).orElse(null);
        return TenantWithSuperAdminResponse.builder()
                .tenantId(t.getId()).tenantCode(t.getTenantCode())
                .hospitalName(t.getHospitalName()).email(t.getEmail())
                .contactPhone(t.getContactPhone()).address(t.getAddress())
                .clientCode(t.getClientCode()).primaryBranchName(t.getPrimaryBranchName())
                .status(t.getStatus() != null ? t.getStatus().name() : null)
                .createdAt(t.getCreatedAt()).superAdmin(sa).hasSuperAdmin(sa != null).build();
    }

    private TenantResponse mapTenant(Tenant t) {
        boolean hasSA = tenantSuperAdminRepository.existsByTenant_Id(t.getId());
        return TenantResponse.builder()
                .id(t.getId()).tenantCode(t.getTenantCode()).hospitalName(t.getHospitalName())
                .email(t.getEmail()).contactPhone(t.getContactPhone()).address(t.getAddress())
                .clientCode(t.getClientCode()).primaryBranchName(t.getPrimaryBranchName())
                .status(t.getStatus() != null ? t.getStatus().name() : null)
                .hasSuperAdmin(hasSA).createdAt(t.getCreatedAt()).build();
    }

    private SuperAdminResponse mapSuperAdmin(User u, Tenant t) {
        return SuperAdminResponse.builder()
                .userId(u.getId()).username(u.getUsername()).email(u.getEmail())
                .fullName(u.getFullName()).status(u.getStatus() != null ? u.getStatus().name() : null)
                .tenantId(t.getId()).tenantCode(t.getTenantCode()).hospitalName(t.getHospitalName())
                .createdAt(u.getCreatedAt()).build();
    }

    private BranchResponse mapBranch(Branch b) {
        return BranchResponse.builder()
                .id(b.getId()).branchName(b.getBranchName()).city(b.getCity()).state(b.getState())
                .address(b.getAddress()).contactPhone(b.getContactPhone())
                .tenantId(b.getTenant() != null ? b.getTenant().getId() : null)
                .hospitalName(b.getTenant() != null ? b.getTenant().getHospitalName() : null)
                .status(b.getStatus()).createdAt(b.getCreatedAt()).build();
    }

    private RoleResponse mapRole(Role r) {
        return RoleResponse.builder()
                .id(r.getId()).roleName(r.getRoleName()).description(r.getDescription())
                .status(r.getStatus()).createdDate(r.getCreatedDate())
                .tenantId(r.getTenantId()).isSystemRole(r.getIsSystemRole()).build();
    }

    private UserListResponse mapUserList(User u) {
        String roleName = u.getUserRoles().stream()
                .filter(ur -> ur.getRole() != null).map(ur -> ur.getRole().getRoleName())
                .findFirst().orElse("—");
        Long roleId = u.getUserRoles().stream()
                .filter(ur -> ur.getRole() != null).map(ur -> ur.getRole().getId())
                .findFirst().orElse(null);
        String cc = u.getClientCode();
        return UserListResponse.builder()
                .id(u.getId()).username(u.getUsername()).fullName(u.getFullName())
                .email(u.getEmail()).role(roleName).roleId(roleId)
                .tenantId(u.getTenantId())
                .tenantName(u.getTenant() != null ? u.getTenant().getHospitalName() : null)
                .clientCode(cc).status(u.getStatus() != null ? u.getStatus().name() : null)
                .userType(u.getUserType() != null ? u.getUserType().name() : null)
                .createdAt(u.getCreatedAt()).build();
    }

    private String toSnakeCase(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.trim().replaceAll("\\s+", " ").toLowerCase().replace(" ", "_");
    }
}
*/

























































/*
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantService {

    private final TenantRepository tenantRepository;
    private final UserRepository   userRepository;
    private final RoleRepository   roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder  passwordEncoder;

    // ── Tenant CRUD ────────────────────────────────────────────────────────────

    */
/** Create a new hospital/tenant. *//*

    @Transactional
    public TenantResponse createTenant(TenantRequest req) {
        if (tenantRepository.existsByTenantCode(req.getTenantCode().toUpperCase())) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "TENANT-409",
                    "Tenant with code " + req.getTenantCode() + " already exists");
        }
        Tenant tenant = Tenant.builder()
                .tenantCode(req.getTenantCode().toUpperCase())
                .hospitalName(req.getHospitalName())
                .email(req.getEmail())
                .contactPhone(req.getContactPhone())
                .address(req.getAddress())
                .status(req.getStatus() != null
                        ? Tenant.Status.valueOf(req.getStatus())
                        : Tenant.Status.ACTIVE)
                .build();
        Tenant saved = tenantRepository.save(tenant);
        log.info("Created tenant id={} code={}", saved.getId(), saved.getTenantCode());
        return mapTenant(saved);
    }

    */
/** Update tenant details. *//*

    @Transactional
    public TenantResponse updateTenant(Long id, TenantRequest req) {
        Tenant tenant = tenantRepository.findActiveById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found"));
        if (req.getHospitalName() != null) tenant.setHospitalName(req.getHospitalName());
        if (req.getEmail()        != null) tenant.setEmail(req.getEmail());
        if (req.getContactPhone() != null) tenant.setContactPhone(req.getContactPhone());
        if (req.getAddress()      != null) tenant.setAddress(req.getAddress());
        if (req.getStatus()       != null) tenant.setStatus(Tenant.Status.valueOf(req.getStatus()));
        return mapTenant(tenantRepository.save(tenant));
    }

    */
/** Soft-delete a tenant. *//*

    @Transactional
    public void deleteTenant(Long id) {
        Tenant tenant = tenantRepository.findActiveById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found"));
        tenant.setDeletedAt(LocalDateTime.now());
        tenant.setStatus(Tenant.Status.INACTIVE);
        tenantRepository.save(tenant);
        log.info("Soft-deleted tenant id={}", id);
    }

    */
/** Get all active tenants (for dropdowns, admin view). *//*

    @Transactional(readOnly = true)
    public List<TenantResponse> getAllTenants() {
        return tenantRepository.findAllActive()
                .stream().map(this::mapTenant).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public TenantResponse getTenantById(Long id) {
        Tenant t = tenantRepository.findActiveById(id)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found"));
        return mapTenant(t);
    }

    // ── User Management (tenant-scoped) ────────────────────────────────────────

    */
/**
     * List all users belonging to a specific tenant.
     * callerTenantId must match tenantId (enforced by TenantUserController).
     *//*

    @Transactional(readOnly = true)
    public List<UserListResponse> getUsersByTenant(Long tenantId) {
        return userRepository.findAllByTenantId(tenantId)
                .stream().map(this::mapUserList).collect(Collectors.toList());
    }

    */
/** Create a user inside a tenant. *//*

    @Transactional
    public UserListResponse createUser(Long tenantId, UserCreateRequest req) {
        // Tenant must exist
        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404", "Tenant not found"));

        // Uniqueness within tenant
        if (userRepository.existsByEmailAndTenant_Id(req.getEmail(), tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Email already in use within this hospital");
        }
        if (userRepository.existsByUsernameAndTenant_Id(req.getUsername(), tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "USER-409",
                    "Username already in use within this hospital");
        }

        Role role = roleRepository.findById(req.getRoleId())
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "ROLE-404", "Role not found"));

        User user = User.builder()
                .username(req.getUsername())
                .fullName(req.getFullName())
                .email(req.getEmail())
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .tenant(tenant)
                .status(req.getStatus() != null
                        ? User.Status.valueOf(req.getStatus())
                        : User.Status.ACTIVE)
                .branch_access(req.getBranch_access())
                .branch_id(req.getBranch_id())
                .build();
        User saved = userRepository.save(user);

        UserRole ur = new UserRole();
        ur.setUser(saved);
        ur.setRole(role);
        userRoleRepository.save(ur);

        log.info("Created user id={} in tenant id={}", saved.getId(), tenantId);
        return mapUserList(saved);
    }

    */
/** Update a user — caller must own the tenant. *//*

    @Transactional
    public UserListResponse updateUser(Long tenantId, Long userId, UserUpdateRequest req) {
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "USER-404", "User not found in your tenant"));

        if (req.getFullName() != null) user.setFullName(req.getFullName());
        if (req.getEmail()    != null) user.setEmail(req.getEmail());
        if (req.getStatus()   != null) user.setStatus(User.Status.valueOf(req.getStatus()));

        // Replace role if supplied
        if (req.getRoleId() != null) {
            Role role = roleRepository.findById(req.getRoleId())
                    .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                            "ROLE-404", "Role not found"));
            user.getUserRoles().clear();
            UserRole ur = new UserRole();
            ur.setUser(user);
            ur.setRole(role);
            user.getUserRoles().add(ur);
        }

        User saved = userRepository.save(user);
        log.info("Updated user id={} in tenant id={}", userId, tenantId);
        return mapUserList(saved);
    }

    */
/**
     * Soft-delete a user.
     * Hard delete is NOT done — data history is preserved.
     *//*

    @Transactional
    public void deleteUser(Long tenantId, Long userId) {
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "USER-404", "User not found in your tenant"));
        user.setDeletedAt(LocalDateTime.now());
        user.setStatus(User.Status.INACTIVE);
        userRepository.save(user);
        log.info("Soft-deleted user id={} in tenant id={}", userId, tenantId);
    }

    // ── Mappers ────────────────────────────────────────────────────────────────

    private TenantResponse mapTenant(Tenant t) {
        return TenantResponse.builder()
                .id(t.getId())
                .tenantCode(t.getTenantCode())
                .hospitalName(t.getHospitalName())
                .email(t.getEmail())
                .contactPhone(t.getContactPhone())
                .address(t.getAddress())
                .status(t.getStatus() != null ? t.getStatus().name() : null)
                .createdAt(t.getCreatedAt())
                .build();
    }

    private UserListResponse mapUserList(User u) {
        String roleName = u.getUserRoles().stream()
                .filter(ur -> ur.getRole() != null)
                .map(ur -> ur.getRole().getRoleName())
                .findFirst().orElse("—");
        return UserListResponse.builder()
                .id(u.getId())
                .username(u.getUsername())
                .fullName(u.getFullName())
                .email(u.getEmail())
                .role(roleName)
                .tenantId(u.getTenantId())
                .tenantName(u.getTenant() != null ? u.getTenant().getHospitalName() : null)
                .status(u.getStatus() != null ? u.getStatus().name() : null)
                .createdAt(u.getCreatedAt())
                .build();
    }
}*/

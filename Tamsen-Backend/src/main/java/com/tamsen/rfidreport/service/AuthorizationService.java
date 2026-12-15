package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.Role;
import com.tamsen.rfidreport.repository.BranchRepository;
import com.tamsen.rfidreport.repository.CompanyRepository;
import com.tamsen.rfidreport.repository.RoleRepository;
import com.tamsen.rfidreport.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * AuthorizationService — FINAL new file.
 *
 * Fixes applied:
 *  FIX #6  — role hierarchy validation (prevent COMPANY_ADMIN assigning elevated roles)
 *  FIX #15 — centralized authorization logic (no more duplication across services)
 *  FIX #20 — single source of truth for all scope checks
 *
 * Usage: Inject this into any service that needs scope validation.
 * All services (TenantService, CompanyService, BranchService) call this
 * instead of duplicating assertTenantAccess / assertCompanyAccess logic.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationService {

    private final TenantRepository  tenantRepository;
    private final CompanyRepository companyRepository;
    private final BranchRepository  branchRepository;
    private final RoleRepository    roleRepository;

    // ─────────────────────────────────────────────────────────────────
    // FIX #15 + #20: Centralized scope checks
    // ─────────────────────────────────────────────────────────────────

    /**
     * Validates the caller has access to the requested tenant.
     * MASTERADMIN — always allowed.
     * SUPERADMIN   — only their own tenant.
     * COMPANY_ADMIN / BRANCH_MANAGER / USER — only their own tenant.
     */
    public void assertTenantAccess(Long requestedTenantId) {
        if (TenantContext.isMasterAdmin() && TenantContext.isGlobalScope()) return;

        Long callerTenantId = TenantContext.getTenantId();
        if (callerTenantId == null) {
            throw new CustomMessageException(HttpStatus.UNAUTHORIZED, "AUTH-401",
                    "Session expired or tenant context missing. Please log in again.");
        }
        if (!callerTenantId.equals(requestedTenantId)) {
            log.warn("TENANT ISOLATION VIOLATION: caller_tenant={} tried to access tenant={}",
                    callerTenantId, requestedTenantId);
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Access denied — your account belongs to tenant id=" + callerTenantId
                            + ". You cannot access tenant id=" + requestedTenantId + ".");
        }
    }

    /**
     * Validates the caller has access to the requested company.
     * MASTERADMIN  — always allowed.
     * SUPERADMIN   — any company within their tenant.
     * COMPANY_ADMIN — only their own company.
     * BRANCH_MANAGER/USER — only their own company.
     */
    public void assertCompanyAccess(Long requestedTenantId, Long requestedCompanyId) {
        assertTenantAccess(requestedTenantId);

        // A valid caller tenant does not establish ownership of the company ID
        // supplied in the URL. Check the pair before privileged-role bypasses.
        if (requestedCompanyId == null || companyRepository.findActiveByIdAndTenantId(
                requestedCompanyId, requestedTenantId).isEmpty()) {
            throw new CustomMessageException(HttpStatus.NOT_FOUND, "COMPANY-404",
                    "Company not found in the requested tenant.");
        }

        if (TenantContext.isMasterAdmin() || TenantContext.isTenantSuperAdmin()) return;

        Long callerCompanyId = TenantContext.getCompanyId();
        if (callerCompanyId == null) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Company context missing from your session. Please log in again.");
        }
        if (!callerCompanyId.equals(requestedCompanyId)) {
            log.warn("COMPANY ISOLATION VIOLATION: caller_company={} tried to access company={}",
                    callerCompanyId, requestedCompanyId);
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Access denied — you are only authorized to access your company (id="
                            + callerCompanyId + "). Attempt to access company id="
                            + requestedCompanyId + " was blocked.");
        }
    }

    /**
     * Validates the caller has access to the requested branch.
     * MASTERADMIN  — always allowed.
     * SUPERADMIN   — any branch within their tenant.
     * COMPANY_ADMIN — any branch within their company.
     * BRANCH_MANAGER/USER — only their own branch.
     */
    public void assertBranchAccess(Long requestedTenantId, Long requestedCompanyId,
                                   Long requestedBranchId) {
        assertCompanyAccess(requestedTenantId, requestedCompanyId);

        if (TenantContext.isMasterAdmin()
                || TenantContext.isTenantSuperAdmin()
                || TenantContext.isCompanyAdmin()) return;

        // FIX #1: BRANCH_MANAGER can only access their own branch
        if (TenantContext.isBranchManager()) {
            Long callerBranchId = TenantContext.getBranchId();
            if (callerBranchId == null || !callerBranchId.equals(requestedBranchId)) {
                log.warn("BRANCH ISOLATION VIOLATION: caller_branch={} tried to access branch={}",
                        callerBranchId, requestedBranchId);
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                        "Access denied — you are only authorized to access your branch (id="
                                + callerBranchId + "). Attempt to access branch id="
                                + requestedBranchId + " was blocked.");
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // FIX #6: Role hierarchy validation
    // ─────────────────────────────────────────────────────────────────

    /**
     * Validates the caller is allowed to assign the given role.
     *
     * Hierarchy rules:
     *  MASTERADMIN  → can assign any role
     *  SUPERADMIN   → can assign any non-MASTERADMIN role
     *  COMPANY_ADMIN → can only assign roles at or below COMPANY_ADMIN level
     *  BRANCH_MANAGER/USER → cannot assign any role
     */
    public void assertCanAssignRole(Role roleToAssign) {
        String callerType = TenantContext.getUserType();

        if ("MASTERADMIN".equals(callerType)) return; // master can do anything

        String roleName = roleToAssign.getRoleName().toUpperCase();

        // Nobody except MASTERADMIN can assign MASTERADMIN role
        if (roleName.contains("MASTERADMIN")) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Only MASTERADMIN can assign the MASTERADMIN role.");
        }

        // Only MASTERADMIN can assign SUPERADMIN role
        if (roleName.contains("SUPERADMIN")) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Only MASTERADMIN can assign the SUPERADMIN role. "
                            + "Super Admin accounts are created automatically when a tenant is created.");
        }

        // COMPANY_ADMIN cannot assign COMPANY_ADMIN or higher roles to others
        if ("COMPANY_ADMIN".equals(callerType) && roleName.contains("COMPANY_ADMIN")) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "COMPANY_ADMIN cannot assign the COMPANY_ADMIN role to other users. "
                            + "Only SUPERADMIN or higher can create another Company Admin.");
        }

        // BRANCH_MANAGER and USER cannot assign any roles
        if ("BRANCH_MANAGER".equals(callerType) || "USER".equals(callerType)) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Your role (" + callerType + ") does not have permission to assign roles to users.");
        }

        // Validate system roles cannot be assigned to normal users
        if (Boolean.TRUE.equals(roleToAssign.getIsSystemRole())) {
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "ROLE-400",
                    "System role '" + roleToAssign.getRoleName()
                            + "' cannot be assigned to regular users. "
                            + "System roles are reserved for auto-generated accounts.");
        }
    }

    /**
     * Validates that the role being accessed belongs to the caller's tenant (and optionally company).
     * FIX #4: prevents cross-tenant role usage.
     */
    public void assertRoleOwnership(Role role) {
        if (TenantContext.isMasterAdmin() && TenantContext.isGlobalScope()) return;

        Long callerTenantId = TenantContext.getTenantId();
        if (role.getTenantId() == null) {
            // Global system role — always accessible
            return;
        }
        if (!role.getTenantId().equals(callerTenantId)) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                    "Role '" + role.getRoleName() + "' (id=" + role.getId()
                            + ") belongs to a different tenant. "
                            + "You can only use roles within your own organisation.");
        }

        // If role is company-scoped and caller is company-level, enforce company match
        if (role.getCompanyId() != null && TenantContext.isCompanyAdmin()) {
            Long callerCompanyId = TenantContext.getCompanyId();
            if (!role.getCompanyId().equals(callerCompanyId)) {
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "ROLE-403",
                        "Role '" + role.getRoleName() + "' belongs to a different company. "
                                + "You can only use roles scoped to your company (id="
                                + callerCompanyId + ").");
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // Convenience: require specific role level
    // ─────────────────────────────────────────────────────────────────

    public void requireMasterAdmin() {
        if (!TenantContext.isMasterAdmin()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Only MASTERADMIN can perform this action. "
                            + "Your current role (" + TenantContext.getUserType()
                            + ") does not have permission.");
        }
    }

    public void requireSuperAdminOrAbove() {
        if (!TenantContext.isMasterAdmin() && !TenantContext.isTenantSuperAdmin()) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Only SUPERADMIN or MASTERADMIN can perform this action.");
        }
    }

    public void requireCompanyAdminOrAbove() {
        String ut = TenantContext.getUserType();
        if (!"MASTERADMIN".equals(ut) && !"SUPERADMIN".equals(ut) && !"COMPANY_ADMIN".equals(ut)) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                    "Only COMPANY_ADMIN or higher can perform this action.");
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // RBAC-008: Granular module-permission enforcement
    // ─────────────────────────────────────────────────────────────────

    /**
     * Builds a permission name from a module and an action, e.g. ("administration","VIEW")
     * → "view_administration". Handles existing admin-stack permission names.
     */
    public static String permissionName(String module, String action) {
        return action.toLowerCase() + "_" + module.toLowerCase();
    }

    /**
     * RBAC-008 — Evaluates whether the caller may perform {@code action} on {@code module}.
     *
     * Rules:
     *  - MASTERADMIN and SUPERADMIN bypass granular checks (system-level access).
     *  - COMPANY_ADMIN / BRANCH_MANAGER / USER must hold the matching permission name
     *    (e.g. "view_administration"), or the module-wide "allow_all_&lt;module&gt;" permission.
     *
     * The {@code module} is a stable identifier matching the admin permission family
     * (e.g. "administration", "main", "reports"). Non-admin modules that are not part of
     * the permission catalog are traditionally gated by user type, so this remains
     * permissive for legacy callers that resolve their own access.
     */
    public void assertModulePermission(String module, String action) {
        if (TenantContext.isMasterAdmin() || TenantContext.isTenantSuperAdmin()) return;

        String required = permissionName(module, action);
        String allowAll = "allow_all_" + module.toLowerCase();
        if (TenantContext.hasPermission(required) || TenantContext.hasPermission(allowAll)) return;

        log.warn("PERMISSION DENIED: userType={} userId={} required={} (or {})",
                TenantContext.getUserType(), TenantContext.getUserId(), required, allowAll);
        throw new CustomMessageException(HttpStatus.FORBIDDEN, "AUTH-403",
                "Access denied — you do not have the required permission '" + required
                        + "' for module '" + module + "'.");
    }
}

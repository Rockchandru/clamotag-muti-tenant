package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.repository.*;
import com.tamsen.rfidreport.service.AuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SearchService — handles all search queries across entities.
 *
 * All queries are scoped by tenant/company from TenantContext.
 * MASTERADMIN searches globally.
 * SUPERADMIN searches within their tenant.
 * COMPANY_ADMIN searches within their company.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SearchService {

    private final UserRepository       userRepository;
    private final CompanyRepository    companyRepository;
    private final BranchRepository     branchRepository;
    private final RoleRepository       roleRepository;
    private final RegionRepository     regionRepository;
    private final TenantRepository     tenantRepository;
    private final AuthorizationService authorizationService;
    private final TenantService        tenantService;
    private final CompanyService       companyService;

    // ─────────────────────────────────────────────────────────────
    // USERS
    // ─────────────────────────────────────────────────────────────

    /**
     * Search users by name, email, or username.
     * Scoped to caller's tenant/company automatically.
     */
    @Transactional(readOnly = true)
    public Page<UserListResponse> searchUsers(
            String keyword, Long tenantId, Long companyId,
            String status, int page, int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        String kw = "%" + (keyword == null ? "" : keyword.toLowerCase().trim()) + "%";

        if (TenantContext.isMasterAdmin()) {
            return userRepository
                    .searchGlobal(kw, status, pageable)
                    .map(this::mapUser);
        }

        Long tid = TenantContext.getTenantId();
        Long cid = TenantContext.isCompanyAdmin()
                ? TenantContext.getCompanyId()
                : companyId;

        if (cid != null) {
            authorizationService.assertCompanyAccess(tid, cid);
            return userRepository
                    .searchByCompany(kw, tid, cid, status, pageable)
                    .map(this::mapUser);
        }

        authorizationService.assertTenantAccess(tid);
        return userRepository
                .searchByTenant(kw, tid, status, pageable)
                .map(this::mapUser);
    }

    // ─────────────────────────────────────────────────────────────
    // COMPANIES
    // ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<CompanyResponse> searchCompanies(
            String keyword, Long tenantId,
            String status, int page, int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("companyName").ascending());
        String kw = "%" + (keyword == null ? "" : keyword.toLowerCase().trim()) + "%";

        if (TenantContext.isMasterAdmin()) {
            return companyRepository
                    .searchGlobal(kw, status, pageable)
                    .map(companyService::mapCompany);
        }

        Long tid = TenantContext.getTenantId();
        authorizationService.assertTenantAccess(tid);
        return companyRepository
                .searchByTenant(kw, tid, status, pageable)
                .map(companyService::mapCompany);
    }

    // ─────────────────────────────────────────────────────────────
    // BRANCHES
    // ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<BranchResponse> searchBranches(
            String keyword, Long tenantId, Long companyId,
            String status, int page, int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("branchName").ascending());
        String kw = "%" + (keyword == null ? "" : keyword.toLowerCase().trim()) + "%";
        Long tid = TenantContext.isMasterAdmin() ? tenantId : TenantContext.getTenantId();

        if (companyId != null && tid != null) {
            authorizationService.assertCompanyAccess(tid, companyId);
            return branchRepository
                    .searchByCompany(kw, companyId, status, pageable)
                    .map(this::mapBranch);
        }

        if (tid != null) {
            authorizationService.assertTenantAccess(tid);
            return branchRepository
                    .searchByTenant(kw, tid, status, pageable)
                    .map(this::mapBranch);
        }

        // MASTERADMIN global search
        return branchRepository
                .searchGlobal(kw, status, pageable)
                .map(this::mapBranch);
    }

    // ─────────────────────────────────────────────────────────────
    // ROLES
    // ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<RoleResponse> searchRoles(
            String keyword, Long tenantId,
            String status, int page, int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("roleName").ascending());
        String kw = "%" + (keyword == null ? "" : keyword.toLowerCase().trim()) + "%";

        if (TenantContext.isMasterAdmin()) {
            return roleRepository
                    .searchGlobal(kw, status, pageable)
                    .map(this::mapRole);
        }

        Long tid = TenantContext.getTenantId();
        authorizationService.assertTenantAccess(tid);
        return roleRepository
                .searchByTenant(kw, tid, status, pageable)
                .map(this::mapRole);
    }

    // ─────────────────────────────────────────────────────────────
    // REGIONS
    // ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<RegionResponse> searchRegions(
            String keyword, Long tenantId,
            String status, int page, int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("regionName").ascending());
        String kw = "%" + (keyword == null ? "" : keyword.toLowerCase().trim()) + "%";

        if (TenantContext.isMasterAdmin()) {
            return regionRepository
                    .searchGlobal(kw, status, pageable)
                    .map(this::mapRegion);
        }

        Long tid = TenantContext.getTenantId();
        authorizationService.assertTenantAccess(tid);
        return regionRepository
                .searchByTenant(kw, tid, status, pageable)
                .map(this::mapRegion);
    }

    // ─────────────────────────────────────────────────────────────
    // PRIVATE MAPPERS
    // ─────────────────────────────────────────────────────────────

    private UserListResponse mapUser(com.tamsen.rfidreport.model.User u) {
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
                .companyId(u.getCompany() != null ? u.getCompany().getId() : null)
                .companyName(u.getCompany() != null ? u.getCompany().getCompanyName() : null)
                .status(u.getStatus() != null ? u.getStatus().name() : null)
                .userType(u.getUserType() != null ? u.getUserType().name() : null)
                .createdAt(u.getCreatedAt())
                .build();
    }

    private BranchResponse mapBranch(com.tamsen.rfidreport.model.Branch b) {
        return BranchResponse.builder()
                .id(b.getId()).branchName(b.getBranchName())
                .city(b.getCity()).state(b.getState())
                .address(b.getAddress()).contactPhone(b.getContactPhone())
                .tenantId(b.getTenant() != null ? b.getTenant().getId() : null)
                .hospitalName(b.getTenant() != null ? b.getTenant().getHospitalName() : null)
                .status(b.getStatus()).createdAt(b.getCreatedAt())
                .build();
    }

    private RoleResponse mapRole(com.tamsen.rfidreport.model.Role r) {
        return RoleResponse.builder()
                .id(r.getId()).roleName(r.getRoleName())
                .description(r.getDescription()).status(r.getStatus())
                .createdDate(r.getCreatedDate()).tenantId(r.getTenantId())
                .isSystemRole(r.getIsSystemRole())
                .build();
    }

    private RegionResponse mapRegion(com.tamsen.rfidreport.model.Region r) {
        return RegionResponse.builder()
                .id(r.getId()).regionCode(r.getRegionCode()).regionName(r.getRegionName())
                .description(r.getDescription())
                .status(r.getStatus() != null ? r.getStatus().name() : null)
                .tenantId(r.getTenant() != null ? r.getTenant().getId() : null)
                .hospitalName(r.getTenant() != null ? r.getTenant().getHospitalName() : null)
                .createdAt(r.getCreatedAt())
                .build();
    }
}
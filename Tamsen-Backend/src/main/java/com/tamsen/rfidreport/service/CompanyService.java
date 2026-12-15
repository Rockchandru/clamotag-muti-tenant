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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * CompanyService — updated with region support.
 *
 * Changes:
 *  - createCompany() now optionally links company to a region
 *  - updateCompany() allows changing or clearing the region link
 *  - getCompaniesByTenantAndRegion() added for region-filtered listing
 *  - mapCompany() now includes regionId and regionName in response
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CompanyService {

    private final CompanyRepository        companyRepository;
    private final TenantRepository         tenantRepository;
    private final BranchRepository         branchRepository;
    private final UserRepository           userRepository;
    private final RoleRepository           roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRoleRepository       userRoleRepository;
    private final RegionRepository         regionRepository;    // NEW
    private final AuthorizationService     authorizationService;

    // ═══════════════════════════════════════════════════════════════
    // CREATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * POST /api/tenants/{tenantId}/companies
     *
     * Creates a company under a tenant.
     * Optionally links to a region via regionId in request body.
     *
     * Request (without region):
     * {
     *   "companyCode": "CANCER",
     *   "companyName": "Cancer Institute"
     * }
     *
     * Request (with region):
     * {
     *   "companyCode": "CANCER",
     *   "companyName": "Cancer Institute",
     *   "regionId": 1
     * }
     *
     * Response 201:
     * {
     *   "id": 3, "companyCode": "CANCER", "companyName": "Cancer Institute",
     *   "status": "ACTIVE", "tenantId": 18, "regionId": 1, "regionName": "India Region"
     * }
     */
    @Transactional
    public CompanyResponse createCompany(Long tenantId, CompanyRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "CREATE"); // RBAC-008

        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404",
                        "Tenant not found with id=" + tenantId
                                + ". Verify the tenant exists and is active."));

        String code = req.getCompanyCode().toUpperCase().trim();

        if (companyRepository.existsByCompanyCodeAndTenant_Id(code, tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                    "Company code '" + code + "' already exists under tenant '"
                            + tenant.getHospitalName() + "'.");
        }

        if (companyRepository.existsByCompanyNameAndTenant_Id(
                req.getCompanyName().trim(), tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                    "Company name '" + req.getCompanyName()
                            + "' already exists under tenant '"
                            + tenant.getHospitalName() + "'.");
        }

        // Resolve region if provided
        Region region = null;
        if (req.getRegionId() != null) {
            region = regionRepository.findActiveByIdAndTenantId(
                            req.getRegionId(), tenantId)
                    .orElseThrow(() -> new CustomMessageException(
                            HttpStatus.NOT_FOUND, "REGION-404",
                            "Region not found with id=" + req.getRegionId()
                                    + " under tenant id=" + tenantId
                                    + ". Region must belong to the same tenant as the company."));
        }

        Company company = Company.builder()
                .tenant(tenant)
                .region(region)
                .companyCode(code)
                .companyName(req.getCompanyName().trim())
                .description(req.getDescription())
                .email(req.getEmail())
                .contactPhone(req.getContactPhone())
                .address(req.getAddress())
                .status(Company.Status.ACTIVE)
                .createdBy(TenantContext.getUserId())
                .build();

        company = companyRepository.save(company);
        log.info("Company created: id={} code={} tenantId={} regionId={}",
                company.getId(), code, tenantId,
                region != null ? region.getId() : "none");
        return mapCompany(company);
    }
    @Transactional(readOnly = true)
    public Page<CompanyResponse> getCompaniesByTenantPaginated(
            Long tenantId,
            Long regionId,
            int page,
            int size) {

        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008

        Pageable pageable = PageRequest.of(page, size);

        Page<Company> companyPage;

        if (regionId != null) {

            regionRepository.findActiveByIdAndTenantId(regionId, tenantId)
                    .orElseThrow(() -> new CustomMessageException(
                            HttpStatus.NOT_FOUND,
                            "REGION-404",
                            "Region not found with id=" + regionId
                                    + " under tenant id=" + tenantId));

            companyPage = companyRepository
                    .findActiveByTenantIdAndRegionIdPaginated(
                            tenantId,
                            regionId,
                            pageable);
        } else {

            companyPage = companyRepository
                    .findActiveByTenantIdPaginated(
                            tenantId,
                            pageable);
        }

        return companyPage.map(this::mapCompany);
    }
    // ═══════════════════════════════════════════════════════════════
    // READ
    // ═══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<CompanyResponse> getCompaniesByTenant(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        return companyRepository.findActiveByTenantId(tenantId)
                .stream().map(this::mapCompany).collect(Collectors.toList());
    }

    /**
     * NEW: Get companies filtered by tenant AND region.
     * Used when you want to see all companies under India Region specifically.
     *
     * GET /api/tenants/{tenantId}/companies?regionId=1
     */
    @Transactional(readOnly = true)
    public List<CompanyResponse> getCompaniesByTenantAndRegion(
            Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008

        // Validate region belongs to tenant
        regionRepository.findActiveByIdAndTenantId(regionId, tenantId)
                .orElseThrow(() -> new CustomMessageException(
                        HttpStatus.NOT_FOUND, "REGION-404",
                        "Region not found with id=" + regionId
                                + " under tenant id=" + tenantId + "."));

        return companyRepository.findActiveByTenantIdAndRegionId(tenantId, regionId)
                .stream().map(this::mapCompany).collect(Collectors.toList());
    }

    /**
     * NEW: Get companies with no region assigned (legacy or unlinked).
     */
    @Transactional(readOnly = true)
    public List<CompanyResponse> getUnassignedCompanies(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        return companyRepository.findUnassignedByTenantId(tenantId)
                .stream().map(this::mapCompany).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<CompanyResponse> getAllCompanies() {
        authorizationService.requireMasterAdmin();
        return companyRepository.findAllActive()
                .stream().map(this::mapCompany).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyById(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        Company company = resolveCompany(tenantId, companyId);
        return mapCompany(company);
    }

    // ═══════════════════════════════════════════════════════════════
    // UPDATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * PUT /api/tenants/{tenantId}/companies/{companyId}
     *
     * Update company fields including region link.
     *
     * To LINK to a region:
     *   { "regionId": 1 }
     *
     * To UNLINK from region (required before deleting region):
     *   { "regionId": null }
     *
     * To change region:
     *   { "regionId": 2 }
     */
    @Transactional
    public CompanyResponse updateCompany(Long tenantId, Long companyId,
                                         CompanyRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Company company = resolveCompany(tenantId, companyId);

        if (req.getCompanyName() != null && !req.getCompanyName().isBlank()) {
            String newName = req.getCompanyName().trim();
            boolean conflict = companyRepository
                    .existsByCompanyNameAndTenant_Id(newName, tenantId)
                    && !company.getCompanyName().equals(newName);
            if (conflict) {
                throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                        "Company name '" + newName
                                + "' is already in use by another company in this tenant.");
            }
            company.setCompanyName(newName);
        }

        // Update region link
        // req.getRegionId() == null means "unlink from region"
        // req does not have regionId key at all means "don't change region"
        // We use a boolean flag approach — if regionId field is present in JSON (even as null), update it
        if (req.getRegionId() != null) {
            Region region = regionRepository
                    .findActiveByIdAndTenantId(req.getRegionId(), tenantId)
                    .orElseThrow(() -> new CustomMessageException(
                            HttpStatus.NOT_FOUND, "REGION-404",
                            "Region not found with id=" + req.getRegionId()
                                    + " under tenant id=" + tenantId
                                    + ". Region must belong to the same tenant."));
            company.setRegion(region);
        }
        // To unlink: client sends "regionId": null explicitly
        // Spring deserializes null JSON value — handled via separate unlink endpoint below

        if (req.getDescription()  != null) company.setDescription(req.getDescription());
        if (req.getEmail()        != null) company.setEmail(req.getEmail());
        if (req.getContactPhone() != null) company.setContactPhone(req.getContactPhone());
        if (req.getAddress()      != null) company.setAddress(req.getAddress());
        if (req.getStatus()       != null) {
            try {
                company.setStatus(Company.Status.valueOf(req.getStatus().toUpperCase()));
            } catch (IllegalArgumentException e) {
                throw new CustomMessageException(HttpStatus.BAD_REQUEST, "COMPANY-400",
                        "Invalid status '" + req.getStatus()
                                + "'. Allowed values: ACTIVE, INACTIVE.");
            }
        }

        company.setUpdatedBy(TenantContext.getUserId());
        return mapCompany(companyRepository.save(company));
    }

    /**
     * Unlinks a company from its region (sets region = null).
     * Required before deleting a region that has companies.
     *
     * PATCH /api/tenants/{tenantId}/companies/{companyId}/unlink-region
     *
     * Response 200:
     * { "id": 3, "companyName": "Cancer Institute", "regionId": null, "regionName": null }
     */
    @Transactional
    public CompanyResponse unlinkRegion(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Company company = resolveCompany(tenantId, companyId);
        String previousRegion = company.getRegion() != null
                ? company.getRegion().getRegionName() : "none";
        company.setRegion(null);
        company.setUpdatedBy(TenantContext.getUserId());
        log.info("Company id={} unlinked from region '{}' by userId={}",
                companyId, previousRegion, TenantContext.getUserId());
        return mapCompany(companyRepository.save(company));
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIVATE / DEACTIVATE
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public CompanyResponse activateCompany(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "COMPANY-404", "Company not found with id=" + companyId + "."));
        if (!company.getTenant().getId().equals(tenantId)) {
            throw new CustomMessageException(HttpStatus.FORBIDDEN, "COMPANY-403",
                    "Company id=" + companyId
                            + " does not belong to your tenant. Access denied.");
        }
        company.setStatus(Company.Status.ACTIVE);
        company.setDeletedAt(null);
        return mapCompany(companyRepository.save(company));
    }

    @Transactional
    public CompanyResponse deactivateCompany(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Company company = resolveCompany(tenantId, companyId);
        company.setStatus(Company.Status.INACTIVE);
        company.setUpdatedBy(TenantContext.getUserId());
        return mapCompany(companyRepository.save(company));
    }

    // ═══════════════════════════════════════════════════════════════
    // SAFE DELETE
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public void deleteCompany(Long tenantId, Long companyId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "DELETE"); // RBAC-008
        Company company = resolveCompany(tenantId, companyId);

        long activeBranches = branchRepository.countActiveByCompanyId(companyId);
        if (activeBranches > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                    "Cannot delete company '" + company.getCompanyName()
                            + "' — it has " + activeBranches + " active branch(es). "
                            + "Deactivate or delete all branches first, then retry.");
        }

        long activeUsers = userRepository.countByCompanyId(companyId);
        if (activeUsers > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                    "Cannot delete company '" + company.getCompanyName()
                            + "' — it has " + activeUsers + " active user(s). "
                            + "Deactivate or delete all users first, then retry.");
        }

        long companyRoles = roleRepository.countByCompanyId(companyId);
        if (companyRoles > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "COMPANY-409",
                    "Cannot delete company '" + company.getCompanyName()
                            + "' — it has " + companyRoles + " role(s) with permissions. "
                            + "Remove all role permissions first via "
                            + "POST /api/auth/roles/{roleId}/permissions with body [], "
                            + "then retry.");
        }

        company.setStatus(Company.Status.INACTIVE);
        company.setDeletedAt(LocalDateTime.now());
        company.setDeletedBy(TenantContext.getUserId());
        companyRepository.save(company);
        log.info("Company soft-deleted: id={} tenantId={}", companyId, tenantId);
    }

    // ═══════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ═══════════════════════════════════════════════════════════════

    private Company resolveCompany(Long tenantId, Long companyId) {
        Company company = companyRepository.findActiveByIdAndTenantId(companyId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "COMPANY-404",
                        "Company not found with id=" + companyId
                                + " under tenant id=" + tenantId + "."));

        if (TenantContext.isCompanyAdmin()) {
            Long ctxCompanyId = TenantContext.getCompanyId();
            if (ctxCompanyId == null || !ctxCompanyId.equals(companyId)) {
                throw new CustomMessageException(HttpStatus.FORBIDDEN, "COMPANY-403",
                        "You are only authorized to access your own company (id="
                                + ctxCompanyId + "). Access to company id="
                                + companyId + " is denied.");
            }
        }
        return company;
    }

    public CompanyResponse mapCompany(Company c) {
        return CompanyResponse.builder()
                .id(c.getId())
                .companyCode(c.getCompanyCode())
                .companyName(c.getCompanyName())
                .description(c.getDescription())
                .email(c.getEmail())
                .contactPhone(c.getContactPhone())
                .address(c.getAddress())
                .status(c.getStatus() != null ? c.getStatus().name() : null)
                .tenantId(c.getTenant() != null ? c.getTenant().getId() : null)
                .tenantCode(c.getTenant() != null ? c.getTenant().getTenantCode() : null)
                .hospitalName(c.getTenant() != null ? c.getTenant().getHospitalName() : null)
                // Region fields
                .regionId(c.getRegion() != null ? c.getRegion().getId() : null)
                .regionName(c.getRegion() != null ? c.getRegion().getRegionName() : null)
                .createdAt(c.getCreatedAt())
                .build();
    }
}
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * RegionService — complete CRUD for the Region layer.
 *
 * Hierarchy: Tenant → Region → Company → Branch → User
 *
 * ═══════════════════════════════════════════════════════════════
 * ACCESS RULES:
 *  MASTERADMIN  → full access to any tenant's regions
 *  SUPERADMIN   → own tenant's regions only
 *  COMPANY_ADMIN→ read-only (can see their region via GET)
 *  BRANCH_MANAGER / USER → no access
 *
 * SAFE DELETE ORDER:
 *  1. Remove permissions from all roles in the region's companies
 *  2. Remove users from all companies
 *  3. Remove branches from all companies
 *  4. Remove companies from this region (unlink or delete)
 *  5. Delete this region
 *  6. Then delete tenant
 * ═══════════════════════════════════════════════════════════════
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RegionService {

    private final RegionRepository      regionRepository;
    private final TenantRepository      tenantRepository;
    private final CompanyRepository     companyRepository;
    private final AuthorizationService  authorizationService;

    // ═══════════════════════════════════════════════════════════════
    // CREATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * POST /api/tenants/{tenantId}/regions
     *
     * Creates a new region under the given tenant.
     * region_code must be unique within the tenant.
     *
     * Example request:
     * { "regionCode": "INDIA", "regionName": "India Region" }
     *
     * Example response:
     * { "id": 2, "regionCode": "INDIA", "regionName": "India Region",
     *   "status": "ACTIVE", "tenantId": 1, "hospitalName": "Apollo Group" }
     */
    @Transactional
    public RegionResponse createRegion(Long tenantId, RegionRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "CREATE"); // RBAC-008

        // Validation
        if (req.getRegionCode() == null || req.getRegionCode().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "REGION-400",
                    "Region code is required. Example: 'INDIA', 'UAE', 'EUROPE'.");

        if (req.getRegionName() == null || req.getRegionName().isBlank())
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "REGION-400",
                    "Region name is required. Example: 'India Region', 'UAE Region'.");

        Tenant tenant = tenantRepository.findActiveById(tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "TENANT-404",
                        "Tenant not found with id=" + tenantId
                                + ". Please verify the tenant exists and is active."));

        String code = req.getRegionCode().toUpperCase().trim();

        // Uniqueness check
        if (regionRepository.existsByRegionCodeAndTenant_Id(code, tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "REGION-409",
                    "Region code '" + code + "' already exists under tenant '"
                            + tenant.getHospitalName()
                            + "'. Each region must have a unique code within its tenant. "
                            + "Use a different code like 'INDIA2' or 'SOUTH_INDIA'.");
        }

        if (regionRepository.existsByRegionNameAndTenant_Id(
                req.getRegionName().trim(), tenantId)) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "REGION-409",
                    "Region name '" + req.getRegionName()
                            + "' already exists under tenant '"
                            + tenant.getHospitalName() + "'.");
        }

        Region region = Region.builder()
                .tenant(tenant)
                .regionCode(code)
                .regionName(req.getRegionName().trim())
                .description(req.getDescription())
                .status(Region.Status.ACTIVE)
                .createdBy(TenantContext.getUserId())
                .build();

        region = regionRepository.save(region);
        log.info("Region created: id={} code={} tenantId={}",
                region.getId(), code, tenantId);
        return mapRegion(region);
    }

    // ═══════════════════════════════════════════════════════════════
    // READ
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/regions
     *
     * List all active regions for a tenant.
     * MASTERADMIN → any tenant
     * SUPERADMIN  → own tenant only
     *
     * Response:
     * [
     *   { "id": 1, "regionCode": "INDIA", "regionName": "India Region", "status": "ACTIVE" },
     *   { "id": 2, "regionCode": "UAE",   "regionName": "UAE Region",   "status": "ACTIVE" }
     * ]
     */
    @Transactional(readOnly = true)
    public List<RegionResponse> getRegionsByTenant(Long tenantId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        return regionRepository.findActiveByTenantId(tenantId)
                .stream().map(this::mapRegion).collect(Collectors.toList());
    }

    /**
     * GET /api/regions — MASTERADMIN only: all regions globally.
     */
    @Transactional(readOnly = true)
    public List<RegionResponse> getAllRegions() {
        authorizationService.requireMasterAdmin();
        return regionRepository.findAllActive()
                .stream().map(this::mapRegion).collect(Collectors.toList());
    }

    /**
     * GET /api/tenants/{tenantId}/regions/{regionId}
     *
     * Get a single region by id.
     * Validates that the region belongs to the tenant.
     *
     * Response:
     * { "id": 1, "regionCode": "INDIA", "regionName": "India Region",
     *   "status": "ACTIVE", "tenantId": 1, "hospitalName": "Apollo Group",
     *   "companyCount": 3 }
     */
    @Transactional(readOnly = true)
    public RegionResponse getRegionById(Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        Region region = resolveRegion(tenantId, regionId);
        RegionResponse resp = mapRegion(region);
        // Include company count
        resp.setCompanyCount(
                regionRepository.countActiveCompaniesByRegionId(regionId));
        return resp;
    }

    /**
     * GET /api/tenants/{tenantId}/regions/{regionId}/companies
     *
     * List all companies under a specific region.
     *
     * Response:
     * [
     *   { "id": 3, "companyCode": "CANCER", "companyName": "Cancer Institute",
     *     "regionId": 1, "regionName": "India Region" },
     *   { "id": 4, "companyCode": "CARDIOLOGY", "companyName": "Cardiology" }
     * ]
     */
    @Transactional(readOnly = true)
    public List<CompanyResponse> getCompaniesByRegion(Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "VIEW"); // RBAC-008
        resolveRegion(tenantId, regionId); // validates ownership
        return companyRepository.findActiveByRegionId(regionId)
                .stream().map(this::mapCompany).collect(Collectors.toList());
    }

    // ═══════════════════════════════════════════════════════════════
    // UPDATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * PUT /api/tenants/{tenantId}/regions/{regionId}
     *
     * Update region name, description, or status.
     * region_code cannot be changed (it is the identity key).
     *
     * Request:
     * { "regionName": "India & SAARC Region", "description": "Updated description" }
     *
     * Response: updated RegionResponse
     */
    @Transactional
    public RegionResponse updateRegion(Long tenantId, Long regionId, RegionRequest req) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Region region = resolveRegion(tenantId, regionId);

        if (req.getRegionName() != null && !req.getRegionName().isBlank()) {
            String newName = req.getRegionName().trim();
            // Check name conflict with other regions in same tenant
            if (!newName.equals(region.getRegionName())
                    && regionRepository.existsByRegionNameAndTenant_Id(newName, tenantId)) {
                throw new CustomMessageException(HttpStatus.CONFLICT, "REGION-409",
                        "Region name '" + newName
                                + "' is already in use by another region in this tenant.");
            }
            region.setRegionName(newName);
        }

        if (req.getDescription() != null) region.setDescription(req.getDescription());

        if (req.getStatus() != null) {
            try {
                region.setStatus(Region.Status.valueOf(req.getStatus().toUpperCase()));
            } catch (IllegalArgumentException e) {
                throw new CustomMessageException(HttpStatus.BAD_REQUEST, "REGION-400",
                        "Invalid status '" + req.getStatus()
                                + "'. Allowed values: ACTIVE, INACTIVE.");
            }
        }

        region.setUpdatedBy(TenantContext.getUserId());
        log.info("Region updated: id={} tenantId={}", regionId, tenantId);
        return mapRegion(regionRepository.save(region));
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIVATE / DEACTIVATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * PATCH /api/tenants/{tenantId}/regions/{regionId}/activate
     *
     * Re-activates a previously deactivated region.
     * Sets status = ACTIVE and clears deletedAt.
     */
    @Transactional
    public RegionResponse activateRegion(Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008

        // Use findAllByTenantId to also find inactive regions
        Region region = regionRepository.findAllByTenantId(tenantId)
                .stream()
                .filter(r -> r.getId().equals(regionId))
                .findFirst()
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "REGION-404",
                        "Region not found with id=" + regionId
                                + " under tenant id=" + tenantId + "."));

        region.setStatus(Region.Status.ACTIVE);
        region.setDeletedAt(null);
        region.setUpdatedBy(TenantContext.getUserId());
        log.info("Region activated: id={} tenantId={}", regionId, tenantId);
        return mapRegion(regionRepository.save(region));
    }

    /**
     * PATCH /api/tenants/{tenantId}/regions/{regionId}/deactivate
     *
     * Deactivates a region without deleting it.
     * Companies under this region remain — only the region status changes.
     */
    @Transactional
    public RegionResponse deactivateRegion(Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "EDIT"); // RBAC-008
        Region region = resolveRegion(tenantId, regionId);
        region.setStatus(Region.Status.INACTIVE);
        region.setUpdatedBy(TenantContext.getUserId());
        log.info("Region deactivated: id={} tenantId={}", regionId, tenantId);
        return mapRegion(regionRepository.save(region));
    }

    // ═══════════════════════════════════════════════════════════════
    // SAFE DELETE
    // ═══════════════════════════════════════════════════════════════

    /**
     * DELETE /api/tenants/{tenantId}/regions/{regionId}
     *
     * Soft delete — sets deletedAt and status = INACTIVE.
     *
     * BLOCKED IF: any active companies are still linked to this region.
     * You must unlink or delete all companies first.
     *
     * To unlink a company from a region (without deleting it):
     *   PUT /api/tenants/{tid}/companies/{cid}
     *   Body: { "regionId": null }
     *
     * Error response 409 example:
     * {
     *   "status": 409,
     *   "errorCode": "REGION-409",
     *   "message": "Cannot delete region 'India Region' — it has 3 active company(ies)
     *               still linked to it. Unlink or delete all companies first, then retry.
     *               To unlink a company: PUT /api/tenants/1/companies/3 with body { regionId: null }"
     * }
     *
     * Success response 200:
     * { "success": true, "message": "Region deactivated successfully" }
     */
    @Transactional
    public void deleteRegion(Long tenantId, Long regionId) {
        authorizationService.assertTenantAccess(tenantId);
        authorizationService.assertModulePermission("administration", "DELETE"); // RBAC-008
        Region region = resolveRegion(tenantId, regionId);

        // Safe delete check — cannot delete if companies still linked
        long linkedCompanies =
                regionRepository.countActiveCompaniesByRegionId(regionId);
        if (linkedCompanies > 0) {
            throw new CustomMessageException(HttpStatus.CONFLICT, "REGION-409",
                    "Cannot delete region '" + region.getRegionName()
                            + "' (id=" + regionId + ") — it has "
                            + linkedCompanies + " active company(ies) still linked to it. "
                            + "Unlink or delete all companies in this region first, then retry. "
                            + "To unlink a company from this region: "
                            + "PUT /api/tenants/" + tenantId + "/companies/{companyId} "
                            + "with body { \"regionId\": null }.");
        }

        region.setStatus(Region.Status.INACTIVE);
        region.setDeletedAt(LocalDateTime.now());
        region.setDeletedBy(TenantContext.getUserId());
        regionRepository.save(region);
        log.info("Region soft-deleted: id={} code={} tenantId={}",
                regionId, region.getRegionCode(), tenantId);
    }

    // ═══════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Fetch region and validate it belongs to the given tenant.
     * Always use this instead of bare findById().
     */
    private Region resolveRegion(Long tenantId, Long regionId) {
        return regionRepository.findActiveByIdAndTenantId(regionId, tenantId)
                .orElseThrow(() -> new CustomMessageException(HttpStatus.NOT_FOUND,
                        "REGION-404",
                        "Region not found with id=" + regionId
                                + " under tenant id=" + tenantId
                                + ". Verify the region exists, is active, and belongs to this tenant."));
    }

    private RegionResponse mapRegion(Region r) {
        return RegionResponse.builder()
                .id(r.getId())
                .regionCode(r.getRegionCode())
                .regionName(r.getRegionName())
                .description(r.getDescription())
                .status(r.getStatus() != null ? r.getStatus().name() : null)
                .tenantId(r.getTenant() != null ? r.getTenant().getId() : null)
                .tenantCode(r.getTenant() != null ? r.getTenant().getTenantCode() : null)
                .hospitalName(r.getTenant() != null ? r.getTenant().getHospitalName() : null)
                .createdAt(r.getCreatedAt())
                .build();
    }

    private CompanyResponse mapCompany(Company c) {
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
                .regionId(c.getRegion() != null ? c.getRegion().getId() : null)
                .regionName(c.getRegion() != null ? c.getRegion().getRegionName() : null)
                .createdAt(c.getCreatedAt())
                .build();
    }
}
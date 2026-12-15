package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.RegionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * RegionController — REST API for Region management.
 *
 * Base URL: /api/tenants/{tenantId}/regions
 *
 * Full hierarchy: Tenant → Region → Company → Branch → User
 *
 * ═══════════════════════════════════════════════════════════════
 * ENDPOINT SUMMARY:
 *
 *  POST   /api/tenants/{tenantId}/regions
 *  GET    /api/tenants/{tenantId}/regions
 *  GET    /api/tenants/{tenantId}/regions/{regionId}
 *  GET    /api/tenants/{tenantId}/regions/{regionId}/companies
 *  PUT    /api/tenants/{tenantId}/regions/{regionId}
 *  PATCH  /api/tenants/{tenantId}/regions/{regionId}/activate
 *  PATCH  /api/tenants/{tenantId}/regions/{regionId}/deactivate
 *  DELETE /api/tenants/{tenantId}/regions/{regionId}
 *
 * ═══════════════════════════════════════════════════════════════
 * ACCESS RULES:
 *  MASTERADMIN  → all endpoints
 *  SUPERADMIN   → all endpoints for own tenant
 *  COMPANY_ADMIN → GET only (read their region info)
 *  BRANCH_MANAGER/USER → no access
 *
 * ═══════════════════════════════════════════════════════════════
 * SAFE DELETE ORDER (if you want to fully remove a region):
 *  1. POST /api/auth/roles/{roleId}/permissions  body: []
 *  2. DELETE .../companies/{cid}/users/{uid}
 *  3. DELETE .../companies/{cid}/branches/{bid}
 *  4. DELETE .../companies/{cid}
 *  5. DELETE .../regions/{regionId}   ← this endpoint
 *  6. DELETE /api/tenants/{tid}
 * ═══════════════════════════════════════════════════════════════
 */
@RestController
@RequestMapping("/api/tenants/{tenantId}/regions")
@RequiredArgsConstructor
@Slf4j
public class RegionController {

    private final RegionService regionService;

    // ═══════════════════════════════════════════════════════════════
    // CREATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * POST /api/tenants/{tenantId}/regions
     *
     * Creates a new region under the given tenant.
     * Access: MASTERADMIN, SUPERADMIN
     *
     * Request body:
     * {
     *   "regionCode": "INDIA",
     *   "regionName": "India Region",
     *   "description": "All India operations"
     * }
     *
     * Response 201:
     * {
     *   "success": true,
     *   "message": "Region created successfully",
     *   "data": {
     *     "id": 1,
     *     "regionCode": "INDIA",
     *     "regionName": "India Region",
     *     "description": "All India operations",
     *     "status": "ACTIVE",
     *     "tenantId": 18,
     *     "tenantCode": "APOLLO",
     *     "hospitalName": "Apollo Group",
     *     "createdAt": "2026-05-21T10:00:00"
     *   }
     * }
     *
     * Response 409 — duplicate code:
     * {
     *   "status": 409,
     *   "errorCode": "REGION-409",
     *   "message": "Region code 'INDIA' already exists under tenant 'Apollo Group'."
     * }
     */
    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<RegionResponse>> createRegion(
            @PathVariable Long tenantId,
            @Valid @RequestBody RegionRequest req) {

        log.info("Creating region under tenantId={} code={}",
                tenantId, req.getRegionCode());
        RegionResponse region = regionService.createRegion(tenantId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Region created successfully", region));
    }

    // ═══════════════════════════════════════════════════════════════
    // READ — LIST
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/regions
     *
     * List all active regions for a tenant.
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
     *
     * Response 200:
     * {
     *   "success": true,
     *   "message": "Regions fetched",
     *   "data": [
     *     { "id": 1, "regionCode": "INDIA", "regionName": "India Region", "status": "ACTIVE" },
     *     { "id": 2, "regionCode": "UAE",   "regionName": "UAE Region",   "status": "ACTIVE" }
     *   ]
     * }
     */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<List<RegionResponse>>> getRegions(
            @PathVariable Long tenantId) {

        List<RegionResponse> regions = regionService.getRegionsByTenant(tenantId);
        return ResponseEntity.ok(ApiResponse.ok("Regions fetched", regions));
    }

    // ═══════════════════════════════════════════════════════════════
    // READ — SINGLE
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/regions/{regionId}
     *
     * Get a single region with company count.
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
     *
     * Response 200:
     * {
     *   "success": true,
     *   "data": {
     *     "id": 1,
     *     "regionCode": "INDIA",
     *     "regionName": "India Region",
     *     "status": "ACTIVE",
     *     "tenantId": 18,
     *     "hospitalName": "Apollo Group",
     *     "companyCount": 3,
     *     "createdAt": "2026-05-21T10:00:00"
     *   }
     * }
     *
     * Response 404:
     * {
     *   "status": 404,
     *   "errorCode": "REGION-404",
     *   "message": "Region not found with id=99 under tenant id=18."
     * }
     */
    @GetMapping("/{regionId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<RegionResponse>> getRegionById(
            @PathVariable Long tenantId,
            @PathVariable Long regionId) {

        RegionResponse region = regionService.getRegionById(tenantId, regionId);
        return ResponseEntity.ok(ApiResponse.ok("Region fetched", region));
    }

    // ═══════════════════════════════════════════════════════════════
    // READ — COMPANIES UNDER REGION
    // ═══════════════════════════════════════════════════════════════

    /**
     * GET /api/tenants/{tenantId}/regions/{regionId}/companies
     *
     * List all companies under a specific region.
     * Access: MASTERADMIN, SUPERADMIN, COMPANY_ADMIN
     *
     * Response 200:
     * {
     *   "success": true,
     *   "message": "Companies in region fetched",
     *   "data": [
     *     {
     *       "id": 3,
     *       "companyCode": "CANCER",
     *       "companyName": "Cancer Institute",
     *       "regionId": 1,
     *       "regionName": "India Region",
     *       "status": "ACTIVE"
     *     },
     *     {
     *       "id": 4,
     *       "companyCode": "CARDIO",
     *       "companyName": "Cardiology",
     *       "regionId": 1,
     *       "regionName": "India Region",
     *       "status": "ACTIVE"
     *     }
     *   ]
     * }
     */
    @GetMapping("/{regionId}/companies")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> getCompaniesByRegion(
            @PathVariable Long tenantId,
            @PathVariable Long regionId) {

        List<CompanyResponse> companies =
                regionService.getCompaniesByRegion(tenantId, regionId);
        return ResponseEntity.ok(
                ApiResponse.ok("Companies in region fetched", companies));
    }

    // ═══════════════════════════════════════════════════════════════
    // UPDATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * PUT /api/tenants/{tenantId}/regions/{regionId}
     *
     * Update region name, description, or status.
     * Note: regionCode cannot be changed after creation.
     * Access: MASTERADMIN, SUPERADMIN
     *
     * Request body (all fields optional):
     * {
     *   "regionName": "India & SAARC Region",
     *   "description": "Updated to include SAARC countries",
     *   "status": "ACTIVE"
     * }
     *
     * Response 200:
     * {
     *   "success": true,
     *   "message": "Region updated",
     *   "data": { ... updated region ... }
     * }
     */
    @PutMapping("/{regionId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<RegionResponse>> updateRegion(
            @PathVariable Long tenantId,
            @PathVariable Long regionId,
            @RequestBody RegionRequest req) {

        RegionResponse region = regionService.updateRegion(tenantId, regionId, req);
        return ResponseEntity.ok(ApiResponse.ok("Region updated", region));
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIVATE / DEACTIVATE
    // ═══════════════════════════════════════════════════════════════

    /**
     * PATCH /api/tenants/{tenantId}/regions/{regionId}/activate
     *
     * Re-activates a deactivated region.
     * Access: MASTERADMIN, SUPERADMIN
     *
     * Response 200:
     * { "success": true, "message": "Region activated", "data": { ... } }
     */
    @PatchMapping("/{regionId}/activate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<RegionResponse>> activateRegion(
            @PathVariable Long tenantId,
            @PathVariable Long regionId) {

        RegionResponse region = regionService.activateRegion(tenantId, regionId);
        return ResponseEntity.ok(ApiResponse.ok("Region activated", region));
    }

    /**
     * PATCH /api/tenants/{tenantId}/regions/{regionId}/deactivate
     *
     * Deactivates a region without soft-deleting it.
     * Companies under this region remain — only region status changes.
     * Access: MASTERADMIN, SUPERADMIN
     *
     * Response 200:
     * { "success": true, "message": "Region deactivated", "data": { ... } }
     */
    @PatchMapping("/{regionId}/deactivate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<RegionResponse>> deactivateRegion(
            @PathVariable Long tenantId,
            @PathVariable Long regionId) {

        RegionResponse region = regionService.deactivateRegion(tenantId, regionId);
        return ResponseEntity.ok(ApiResponse.ok("Region deactivated", region));
    }

    // ═══════════════════════════════════════════════════════════════
    // SAFE DELETE
    // ═══════════════════════════════════════════════════════════════

    /**
     * DELETE /api/tenants/{tenantId}/regions/{regionId}
     *
     * Soft delete — sets deletedAt + status = INACTIVE.
     * Access: MASTERADMIN, SUPERADMIN
     *
     * BLOCKED WITH 409 IF any active companies are still linked to this region.
     * Must unlink or delete all companies in the region first.
     *
     * To UNLINK a company from region (keep company, just remove region link):
     *   PUT /api/tenants/{tenantId}/companies/{companyId}
     *   Body: { "regionId": null }
     *
     * To DELETE a company from region (hard remove):
     *   Follow: permissions → users → branches → company → then call this
     *
     * Response 409:
     * {
     *   "status": 409,
     *   "errorCode": "REGION-409",
     *   "message": "Cannot delete region 'India Region' — it has 3 active company(ies)
     *               linked to it. Unlink or delete all companies first, then retry."
     * }
     *
     * Response 200:
     * { "success": true, "message": "Region deactivated successfully" }
     */
    @DeleteMapping("/{regionId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> deleteRegion(
            @PathVariable Long tenantId,
            @PathVariable Long regionId) {

        regionService.deleteRegion(tenantId, regionId);
        return ResponseEntity.ok(
                ApiResponse.ok("Region deactivated successfully", null));
    }
}
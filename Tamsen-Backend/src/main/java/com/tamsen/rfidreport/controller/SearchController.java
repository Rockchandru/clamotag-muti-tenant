package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.service.SearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * SearchController — unified search endpoints for all entities.
 *
 * Base URL: /api/search
 *
 * All endpoints:
 *   - Are secured (no public access)
 *   - Auto-scope to caller's tenant/company from JWT
 *   - Support pagination via page/size params
 *   - Support optional status filter
 *
 * Frontend usage:
 *   GET /api/search/users?keyword=jagan&page=0&size=20
 *   GET /api/search/companies?keyword=hair&status=ACTIVE
 *   GET /api/search/branches?keyword=chennai&companyId=17
 *   GET /api/search/roles?keyword=doctor
 *   GET /api/search/regions?keyword=india
 */
@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
@Slf4j
public class SearchController {

    private final SearchService searchService;

    // ─────────────────────────────────────────────────────────────
    // USERS
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/search/users
     *
     * Search users by fullName, email, or username.
     * Auto-scoped: MASTERADMIN=global, SUPERADMIN=tenant, COMPANY_ADMIN=company.
     *
     * Query params:
     *   keyword   — search term (partial match on name/email/username)
     *   companyId — optional, filter within a specific company
     *   status    — optional: ACTIVE | INACTIVE
     *   page      — default 0
     *   size      — default 20
     *
     * Response 200:
     * { "data": {
     *   "content": [{ "id": 62, "fullName": "jagan", "companyId": 17, "role": "docter" }],
     *   "totalElements": 1, "totalPages": 1, "size": 20, "number": 0
     * }}
     */
    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<Page<UserListResponse>>> searchUsers(
            @RequestParam(required = false)       String keyword,
            @RequestParam(required = false)       Long   tenantId,
            @RequestParam(required = false)       Long   companyId,
            @RequestParam(required = false)       String status,
            @RequestParam(defaultValue = "0")     int    page,
            @RequestParam(defaultValue = "20")    int    size) {

        log.debug("SEARCH users keyword='{}' companyId={} status={}", keyword, companyId, status);
        Page<UserListResponse> result =
                searchService.searchUsers(keyword, tenantId, companyId, status, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Users search result", result));
    }

    // ─────────────────────────────────────────────────────────────
    // COMPANIES
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/search/companies
     *
     * Search companies by companyName or companyCode.
     * Auto-scoped: MASTERADMIN=global, SUPERADMIN=tenant.
     *
     * Query params:
     *   keyword — search term
     *   status  — optional: ACTIVE | INACTIVE
     *   page, size
     *
     * Response 200:
     * { "data": { "content": [
     *   { "id": 17, "companyName": "hair growth hospital",
     *     "companyCode": "CHANDRU", "regionName": "indian region" }
     * ]}}
     */
    @GetMapping("/companies")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Page<CompanyResponse>>> searchCompanies(
            @RequestParam(required = false)       String keyword,
            @RequestParam(required = false)       Long   tenantId,
            @RequestParam(required = false)       String status,
            @RequestParam(defaultValue = "0")     int    page,
            @RequestParam(defaultValue = "20")    int    size) {

        log.debug("SEARCH companies keyword='{}' status={}", keyword, status);
        Page<CompanyResponse> result =
                searchService.searchCompanies(keyword, tenantId, status, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Companies search result", result));
    }

    // ─────────────────────────────────────────────────────────────
    // BRANCHES
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/search/branches
     *
     * Search branches by branchName or city.
     * Auto-scoped to tenant. Optional companyId narrows further.
     *
     * Query params:
     *   keyword   — search term
     *   companyId — optional, narrow to one company
     *   status    — optional: ACTIVE | INACTIVE
     *   page, size
     *
     * Response 200:
     * { "data": { "content": [
     *   { "id": 21, "branchName": "Chennai Main", "city": "Chennai", "status": "ACTIVE" }
     * ]}}
     */
    @GetMapping("/branches")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN',"
            + "'COMPANY_ADMIN','BRANCH_MANAGER')")
    public ResponseEntity<ApiResponse<Page<BranchResponse>>> searchBranches(
            @RequestParam(required = false)       String keyword,
            @RequestParam(required = false)       Long   tenantId,
            @RequestParam(required = false)       Long   companyId,
            @RequestParam(required = false)       String status,
            @RequestParam(defaultValue = "0")     int    page,
            @RequestParam(defaultValue = "20")    int    size) {

        log.debug("SEARCH branches keyword='{}' companyId={} status={}", keyword, companyId, status);
        Page<BranchResponse> result =
                searchService.searchBranches(keyword, tenantId, companyId, status, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Branches search result", result));
    }

    // ─────────────────────────────────────────────────────────────
    // ROLES
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/search/roles
     *
     * Search roles by roleName within current tenant.
     *
     * Query params:
     *   keyword — search term
     *   status  — optional: Active | Inactive
     *   page, size
     *
     * Response 200:
     * { "data": { "content": [
     *   { "id": 30, "roleName": "docter", "tenantId": 18, "status": "Active" }
     * ]}}
     */
    @GetMapping("/roles")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Page<RoleResponse>>> searchRoles(
            @RequestParam(required = false)       String keyword,
            @RequestParam(required = false)       Long   tenantId,
            @RequestParam(required = false)       String status,
            @RequestParam(defaultValue = "0")     int    page,
            @RequestParam(defaultValue = "20")    int    size) {

        log.debug("SEARCH roles keyword='{}' status={}", keyword, status);
        Page<RoleResponse> result =
                searchService.searchRoles(keyword, tenantId, status, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Roles search result", result));
    }

    // ─────────────────────────────────────────────────────────────
    // REGIONS
    // ─────────────────────────────────────────────────────────────

    /**
     * GET /api/search/regions
     *
     * Search regions by regionName or regionCode.
     *
     * Query params:
     *   keyword — search term
     *   status  — optional: ACTIVE | INACTIVE
     *   page, size
     *
     * Response 200:
     * { "data": { "content": [
     *   { "id": 6, "regionCode": "INDIA", "regionName": "indian region", "status": "ACTIVE" }
     * ]}}
     */
    @GetMapping("/regions")
    @PreAuthorize("hasAnyRole('MASTERADMIN','SUPERADMIN','SUPER_ADMIN','COMPANY_ADMIN')")
    public ResponseEntity<ApiResponse<Page<RegionResponse>>> searchRegions(
            @RequestParam(required = false)       String keyword,
            @RequestParam(required = false)       Long   tenantId,
            @RequestParam(required = false)       String status,
            @RequestParam(defaultValue = "0")     int    page,
            @RequestParam(defaultValue = "20")    int    size) {

        log.debug("SEARCH regions keyword='{}' status={}", keyword, status);
        Page<RegionResponse> result =
                searchService.searchRegions(keyword, tenantId, status, page, size);
        return ResponseEntity.ok(ApiResponse.ok("Regions search result", result));
    }
}
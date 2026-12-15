package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.service.PerformanceService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * PerformanceController — clientCode resolved exactly like tower-report / employee-report.
 *
 * FIX: frontend sends clientCode="" or omits it entirely → was passed as null
 *      → DB query fetched ALL clients (full table scan, 23 s, OOM).
 *
 * Resolution order (identical to existing getTowerReport / getEmployeeReport):
 *   1. Request param ?clientCode=  (non-blank)
 *   2. authentication.getDetails() → String or Map("clientCode")
 *   3. request.getAttribute("clientCode")   ← set by JwtAuthFilter
 *   4. request.getHeader("X-Client-Code")
 *   5. jwtUtil.getClientCode(Bearer token)
 *   6. null → PerformanceService guard returns empty (never full-table scan)
 *
 * No endpoint URLs, params, defaults, validation, or response shapes changed.
 */
@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);

    @Autowired private PerformanceService performanceService;
    @Autowired private JwtUtil jwtUtil;

    // =========================================================================
    //  1. TOP PERFORMING STAFF
    // =========================================================================

    @GetMapping("/top")
    public ResponseEntity<?> getTopPerformingStaff(
            Authentication authentication,
            HttpServletRequest request,

            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            String resolvedClient = resolveClientCode(clientCode, authentication, request);
            if (resolvedClient == null && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Missing client code in token"));
            }

            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            // PHASE-1 SCOPE SAFETY GUARD: MASTERADMIN with no selected client =
            // GLOBAL scope (TenantContext.isGlobalScope() / resolvedClient == null).
            // Without a client filter the raw Main scan covers ALL tenants (55-75 s).
            // Per the approved design we return an EMPTY paginated response (200)
            // instead — it preserves the PagedResponse contract and the frontend
            // renders its normal empty state. Service layer has the same guard.
            if (resolvedClient == null && TenantContext.isGlobalScope()) {
                log.warn("GLOBAL scope (MASTERADMIN, no selected client) → returning empty TOP response "
                        + "(from={} to={} loc={}) to prevent unscoped Main scan", f, t, location);
                return ResponseEntity.ok(
                            emptyPagedResponse(f, t, location, page, pageSize));
            }

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getTopPerformingStaff(
                            f, t, blankToNull(location), resolvedClient, page, pageSize);

            log.info("TOP completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, resolvedClient, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("TOP failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute top performers"));
        }
    }

    // =========================================================================
    //  2. LOW PERFORMING STAFF
    // =========================================================================

    @GetMapping("/low")
    public ResponseEntity<?> getLowPerformingStaff(
            Authentication authentication,
            HttpServletRequest request,

            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            String resolvedClient = resolveClientCode(clientCode, authentication, request);
            if (resolvedClient == null && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Missing client code in token"));
            }

            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            // PHASE-1 SCOPE SAFETY GUARD — see getTopPerformingStaff for rationale.
            if (resolvedClient == null && TenantContext.isGlobalScope()) {
                log.warn("GLOBAL scope (MASTERADMIN, no selected client) → returning empty LOW response "
                        + "(from={} to={} loc={}) to prevent unscoped Main scan", f, t, location);
                return ResponseEntity.ok(
                        emptyPagedResponse(f, t, location, page, pageSize));
            }

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getLowPerformingStaff(
                            f, t, blankToNull(location), resolvedClient, page, pageSize);

            log.info("LOW completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, resolvedClient, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("LOW failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute low performers"));
        }
    }

    // =========================================================================
    //  3. ROLE COMPLIANCE
    // =========================================================================

    @GetMapping("/compliance")
    public ResponseEntity<?> getRoleCompliance(
            Authentication authentication,
            HttpServletRequest request,

            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            String resolvedClient = resolveClientCode(clientCode, authentication, request);
            if (resolvedClient == null && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Missing client code in token"));
            }

            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            // PHASE-1 SCOPE SAFETY GUARD — see getTopPerformingStaff for rationale.
            if (resolvedClient == null && TenantContext.isGlobalScope()) {
                log.warn("GLOBAL scope (MASTERADMIN, no selected client) → returning empty COMPLIANCE response "
                        + "(from={} to={} loc={}) to prevent unscoped Main scan", f, t, location);
                return ResponseEntity.ok(
                        emptyPagedResponse(f, t, location, page, pageSize));
            }

            PagedResponse<RoleComplianceDTO> result =
                    performanceService.getRoleCompliance(
                            f, t, blankToNull(location), resolvedClient, page, pageSize);

            log.info("COMPLIANCE completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, resolvedClient, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("COMPLIANCE failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute role compliance"));
        }
    }

    // =========================================================================
    //  PRIVATE HELPERS
    // =========================================================================

    /**
     * Resolves clientCode using the EXACT same fallback chain as
     * getTowerReport() and getEmployeeReport() in the existing codebase.
     *
     * Priority:
     *   1. ?clientCode= request param (non-blank)
     *   2. authentication.getDetails() → String
     *   3. authentication.getDetails() → Map → "clientCode" or "client_code"
     *   4. request.getAttribute("clientCode")   ← JwtAuthFilter sets this
     *   5. request.getHeader("X-Client-Code")
     *   6. Authorization: Bearer → jwtUtil.getClientCode(token)
     *   7. null (caller should return 401)
     */
    private String resolveClientCode(String requestParam,
                                     Authentication authentication,
                                     HttpServletRequest request) {
        // 1. Explicit request param wins (supports super-admin override)
        if (request.getAttribute("clientCode") == null
                && requestParam != null && !requestParam.isBlank()) {
            return requestParam.trim();
        }

        // 2 & 3. Authentication details (same as tower-report)
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String s && !s.isBlank()) {
                return s;
            } else if (details instanceof Map<?, ?> map) {
                Object cc = map.get("clientCode");
                if (cc == null) cc = map.get("client_code");
                if (cc != null && !cc.toString().isBlank()) return cc.toString();
            }
        }

        // 4. Request attribute set by JwtAuthFilter
        Object attr = request.getAttribute("clientCode");
        if (attr != null) {
            return attr.toString().isBlank() ? null : attr.toString();
        }

        // 5. Custom header from frontend
        String header = request.getHeader("X-Client-Code");
        if (header != null && !header.isBlank()) {
            return header.trim();
        }

        // 6. Parse JWT token directly (last resort)
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                String cc = jwtUtil.getClientCode(authHeader.substring(7));
                if (cc != null && !cc.isBlank()) return cc.trim();
            } catch (Exception ignored) { /* leave null */ }
        }

        // 7. Could not resolve — caller returns 401
        log.warn("resolveClientCode: could not resolve clientCode from any source");
        return null;
    }

    /**
     * Builds an empty paginated response (HTTP 200, zero rows) used when a
     * MASTERADMIN request has no selected client (GLOBAL scope). The shape
     * exactly matches what PerformanceService returns for a scoped empty
     * result, so the frontend renders its normal "no data" state.
     */
    private <T> PagedResponse<T> emptyPagedResponse(
            LocalDate from, LocalDate to,
            String location, int page, int pageSize) {

        if (page <= 0) page = 1;
        if (pageSize < 0) pageSize = 0;

        return new PagedResponse<T>(
                from.toString(), to.toString(),
                location == null ? "ALL" : location.toUpperCase(),
                page, pageSize, 0L,
                new PagedResponse.OverallSummary(),
                List.of());
    }

    private LocalDate resolveFrom(LocalDate from) {
        return from != null ? from : LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(30);
    }

    private LocalDate resolveTo(LocalDate to) {
        return to != null ? to : LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to))
            throw new IllegalArgumentException("'from' must not be after 'to'");
        if (from.isBefore(LocalDate.now().minusYears(2)))
            throw new IllegalArgumentException("Date range cannot exceed 2 years in the past");
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}






















/*
package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.service.PerformanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

*/
/**
 * PerformanceController  (final optimized version)
 * =================================================
 * CHANGES (no endpoint logic changed):
 *
 *  - Timing log added to every endpoint.
 *    Confirms memo is working:
 *      MEMO MISS request → "TOP completed in 900ms"
 *      MEMO HIT  request → "TOP completed in 12ms"
 *
 * All URLs, params, defaults, validation, and response
 * shapes are IDENTICAL to the original.
 *//*

@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);

    @Autowired
    private PerformanceService performanceService;

    // =========================================================================
    //  1. TOP PERFORMING STAFF
    // =========================================================================

    */
/**
     * GET /api/performance/top
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - "Out Source" designation employees are excluded.
     *  - Only employees with performanceScore >= 40 appear.
     *  - Sorted highest score first.
     *
     * Example:
     *   GET /api/performance/top?from=2026-04-01&to=2026-04-30&location=KSV&page=1&pageSize=10
     *//*

    @GetMapping("/top")
    public ResponseEntity<?> getTopPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getTopPerformingStaff(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            log.info("TOP completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, clientCode, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("TOP failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute top performers"));
        }
    }

    // =========================================================================
    //  2. LOW PERFORMING STAFF
    // =========================================================================

    */
/**
     * GET /api/performance/low
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional  (omit to get all locations)
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - Only employees with performanceScore < 40 appear.
     *  - Sorted lowest score first (worst performers first).
     *
     * Example:
     *   GET /api/performance/low?from=2026-04-01&to=2026-04-30&page=1&pageSize=10
     *//*

    @GetMapping("/low")
    public ResponseEntity<?> getLowPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getLowPerformingStaff(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            log.info("LOW completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, clientCode, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("LOW failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute low performers"));
        }
    }

    // =========================================================================
    //  3. ROLE COMPLIANCE
    // =========================================================================

    */
/**
     * GET /api/performance/compliance
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - Groups by designation, sorted by employee count DESC.
     *  - Compliant = performanceScore >= 50%.
     *  - avgPerformanceScore always rounded (no scientific notation).
     *
     * Example:
     *   GET /api/performance/compliance?from=2026-04-01&to=2026-04-30&page=1&pageSize=10
     *//*

    @GetMapping("/compliance")
    public ResponseEntity<?> getRoleCompliance(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        long start = System.currentTimeMillis();
        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            PagedResponse<RoleComplianceDTO> result =
                    performanceService.getRoleCompliance(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            log.info("COMPLIANCE completed in {}ms (from={} to={} loc={} client={} page={} size={})",
                    System.currentTimeMillis() - start, f, t, location, clientCode, page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("COMPLIANCE failed after {}ms: {}", System.currentTimeMillis() - start, ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute role compliance"));
        }
    }

    // =========================================================================
    //  PRIVATE HELPERS  (unchanged)
    // =========================================================================

    private LocalDate resolveFrom(LocalDate from) {
        return from != null ? from : LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(30);
    }

    private LocalDate resolveTo(LocalDate to) {
        return to != null ? to : LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to))
            throw new IllegalArgumentException("'from' must not be after 'to'");
        if (from.isBefore(LocalDate.now().minusYears(2)))
            throw new IllegalArgumentException("Date range cannot exceed 2 years in the past");
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

*/









































//  old code backup implementation

/*package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.service.PerformanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/**
 * PerformanceController  (full rewrite)
 * =======================================
 * Changes in this version:
 *  1. All 3 endpoints are paginated (page / pageSize query params).
 *  2. Default pageSize = 10 on all endpoints.
 *  3. Response now wraps data in PagedResponse with:
 *       page, pageSize, totalRecords, totalPages,
 *       hasPrevious, hasNext, summary{...}, data[...]
 *  4. Top API skips Out Source employees (handled in service).
 *  5. Low API: location optional → shows all locations when omitted.
 *  6. Scores are always rounded → no scientific notation.
 *
 * Endpoints:
 *   GET /api/performance/top         → Top Performing Staff
 *   GET /api/performance/low         → Low Performing Staff
 *   GET /api/performance/compliance  → Role-Based Compliance
 */
/*
@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);

    @Autowired
    private PerformanceService performanceService;

    // =========================================================================
    //  1. TOP PERFORMING STAFF
    // =========================================================================

    /**
     * GET /api/performance/top
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - "Out Source" designation employees are excluded from this list.
     *  - Results sorted highest score → lowest.
     *
     * Example:
     *   GET /api/performance/top?from=2026-05-01&to=2026-05-03&location=KSV&clientCode=1001&page=1&pageSize=10
     */
  /*  @GetMapping("/top")
    public ResponseEntity<?> getTopPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            log.info("TOP request → from={} to={} location={} clientCode={} page={} pageSize={}",
                    f, t, location, clientCode, page, pageSize);

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getTopPerformingStaff(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("TOP error: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute top performers"));
        }
    }

    // =========================================================================
    //  2. LOW PERFORMING STAFF
    // =========================================================================

    /**
     * GET /api/performance/low
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional  (omit to get all locations)
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - Results sorted lowest score → highest (worst performers first).
     *  - All designations included (including Out Source).
     *  - Employees with 0 punches appear at the top.
     *
     * Example:
     *   GET /api/performance/low?from=2026-05-01&to=2026-05-03&page=2&pageSize=10
     */
 /*   @GetMapping("/low")
    public ResponseEntity<?> getLowPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            log.info("LOW request → from={} to={} location={} clientCode={} page={} pageSize={}",
                    f, t, location, clientCode, page, pageSize);

            PagedResponse<StaffPerformanceDTO> result =
                    performanceService.getLowPerformingStaff(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("LOW error: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute low performers"));
        }
    }

    // =========================================================================
    //  3. STAFF ROLE-BASED COMPLIANCE
    // =========================================================================

    /**
     * GET /api/performance/compliance
     *
     * Query params:
     *   from       yyyy-MM-dd  (default: 30 days ago)
     *   to         yyyy-MM-dd  (default: today)
     *   location   optional
     *   clientCode optional
     *   page       int  (default: 1)
     *   pageSize   int  (default: 10; use 0 to return all)
     *
     * Notes:
     *  - Groups by designation, sorted by compliancePercent DESC.
     *  - compliancePercent = (compliantEmployees / totalEmployees) × 100
     *  - Compliant = performanceScore >= 50%
     *  - avgPerformanceScore is rounded (no scientific notation).
     *
     * Example:
     *   GET /api/performance/compliance?from=2026-05-01&to=2026-05-03&location=MVL&page=1&pageSize=10
     */
  /*  @GetMapping("/compliance")
    public ResponseEntity<?> getRoleCompliance(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,

            @RequestParam(value = "page",     defaultValue = "1")  int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {

        try {
            LocalDate f = resolveFrom(from);
            LocalDate t = resolveTo(to);
            validateRange(f, t);
            page     = Math.max(1, page);
            pageSize = Math.max(0, pageSize);

            log.info("COMPLIANCE request → from={} to={} location={} clientCode={} page={} pageSize={}",
                    f, t, location, clientCode, page, pageSize);

            PagedResponse<RoleComplianceDTO> result =
                    performanceService.getRoleCompliance(
                            f, t, blankToNull(location), blankToNull(clientCode),
                            page, pageSize);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("COMPLIANCE error: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute role compliance"));
        }
    }

    // =========================================================================
    //  PRIVATE HELPERS
    // =========================================================================

    private LocalDate resolveFrom(LocalDate from) {
        return from != null ? from : LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(30);
    }

    private LocalDate resolveTo(LocalDate to) {
        return to != null ? to : LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to))
            throw new IllegalArgumentException("'from' must not be after 'to'");
        if (from.isBefore(LocalDate.now().minusYears(2)))
            throw new IllegalArgumentException("Date range cannot exceed 2 years in the past");
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

==========================================================














































   */

/*

import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.service.PerformanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

*/
/**
 * PerformanceController
 * ======================
 * Exposes three analytics endpoints:
 *
 *  GET /api/performance/top          → Top Performing Staff
 *  GET /api/performance/low          → Low Performing Staff
 *  GET /api/performance/compliance   → Staff Role-Based Compliance
 *
 * All business logic is delegated to PerformanceService.
 *//*

@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);

    @Autowired
    private PerformanceService performanceService;

    // =========================================================================
    //  1. TOP PERFORMING STAFF
    // =========================================================================

    */
/**
     * GET /api/performance/top
     *
     * Query params:
     *  from        yyyy-MM-dd  (default: 30 days ago)
     *  to          yyyy-MM-dd  (default: today)
     *  location    optional
     *  clientCode  optional
     *  limit       int         (default: 10; 0 = return all)
     *
     * Response: JSON array of StaffPerformanceDTO sorted by performanceScore DESC.
     *
     * Example:
     *  GET /api/performance/top?from=2026-04-01&to=2026-04-30&location=KSV&limit=5
     *//*

    @GetMapping("/top")
    public ResponseEntity<?> getTopPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "limit", defaultValue = "10")   int limit) {

        try {
            LocalDate effectiveFrom = resolveFrom(from);
            LocalDate effectiveTo   = resolveTo(to);

            validateDateRange(effectiveFrom, effectiveTo);

            log.info("Top-performer request: from={} to={} location={} clientCode={} limit={}",
                    effectiveFrom, effectiveTo, location, clientCode, limit);

            List<StaffPerformanceDTO> result =
                    performanceService.getTopPerformingStaff(
                            effectiveFrom, effectiveTo,
                            blankToNull(location), blankToNull(clientCode),
                            limit);

            return ResponseEntity.ok(
                    wrapResponse("topPerformingStaff", result, effectiveFrom, effectiveTo, location));

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("Error in getTopPerformingStaff: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute top performers"));
        }
    }

    // =========================================================================
    //  2. LOW PERFORMING STAFF
    // =========================================================================

    */
/**
     * GET /api/performance/low
     *
     * Same params as /top but result is sorted by performanceScore ASC (worst first).
     *
     * Example:
     *  GET /api/performance/low?from=2026-04-01&to=2026-04-30&location=MVL&limit=5
     *//*

    @GetMapping("/low")
    public ResponseEntity<?> getLowPerformingStaff(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "limit", defaultValue = "10")   int limit) {

        try {
            LocalDate effectiveFrom = resolveFrom(from);
            LocalDate effectiveTo   = resolveTo(to);

            validateDateRange(effectiveFrom, effectiveTo);

            log.info("Low-performer request: from={} to={} location={} clientCode={} limit={}",
                    effectiveFrom, effectiveTo, location, clientCode, limit);

            List<StaffPerformanceDTO> result =
                    performanceService.getLowPerformingStaff(
                            effectiveFrom, effectiveTo,
                            blankToNull(location), blankToNull(clientCode),
                            limit);

            return ResponseEntity.ok(
                    wrapResponse("lowPerformingStaff", result, effectiveFrom, effectiveTo, location));

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("Error in getLowPerformingStaff: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute low performers"));
        }
    }

    // =========================================================================
    //  3. STAFF ROLE-BASED COMPLIANCE
    // =========================================================================

    */
/**
     * GET /api/performance/compliance
     *
     * Query params:
     *  from        yyyy-MM-dd  (default: 30 days ago)
     *  to          yyyy-MM-dd  (default: today)
     *  location    optional
     *  clientCode  optional
     *
     * Response: JSON array of RoleComplianceDTO grouped by designation,
     *           sorted by compliancePercent DESC.
     *
     * compliancePercent = (compliantEmployees / totalEmployees) * 100
     * An employee is "compliant" when their performanceScore >= 50 %.
     *
     * Example:
     *  GET /api/performance/compliance?from=2026-04-01&to=2026-04-30&location=KSV
     *//*

    @GetMapping("/compliance")
    public ResponseEntity<?> getRoleCompliance(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(value = "location",   required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode) {

        try {
            LocalDate effectiveFrom = resolveFrom(from);
            LocalDate effectiveTo   = resolveTo(to);

            validateDateRange(effectiveFrom, effectiveTo);

            log.info("Compliance request: from={} to={} location={} clientCode={}",
                    effectiveFrom, effectiveTo, location, clientCode);

            List<RoleComplianceDTO> result =
                    performanceService.getRoleCompliance(
                            effectiveFrom, effectiveTo,
                            blankToNull(location), blankToNull(clientCode));

            return ResponseEntity.ok(
                    wrapResponse("roleCompliance", result, effectiveFrom, effectiveTo, location));

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("Error in getRoleCompliance: {}", ex.getMessage(), ex);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to compute role compliance"));
        }
    }

    // =========================================================================
    //  PRIVATE HELPERS
    // =========================================================================

    */
/** Default: 30 days ago (IST). *//*

    private LocalDate resolveFrom(LocalDate from) {
        return from != null ? from : LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(30);
    }

    */
/** Default: today (IST). *//*

    private LocalDate resolveTo(LocalDate to) {
        return to != null ? to : LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    */
/** Guard: from must be <= to and within a reasonable range (max 1 year). *//*

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("'from' date must not be after 'to' date");
        }
        if (from.isBefore(LocalDate.now().minusYears(2))) {
            throw new IllegalArgumentException("Date range cannot exceed 2 years in the past");
        }
    }

    */
/** Convert blank/whitespace-only strings to null so service can skip filter. *//*

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    */
/**
     * Wrap the data payload with metadata so the API consumer always gets context.
     *
     * Shape:
     * {
     *   "from"     : "2026-04-01",
     *   "to"       : "2026-04-30",
     *   "location" : "KSV",
     *   "count"    : 5,
     *   "<key>"    : [ ... ]
     * }
     *//*

    private Map<String, Object> wrapResponse(String key, List<?> data,
                                             LocalDate from, LocalDate to,
                                             String location) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("from",     from.toString());
        envelope.put("to",       to.toString());
        envelope.put("location", location == null ? "ALL" : location.toUpperCase());
        envelope.put("count",    data.size());
        envelope.put(key,        data);
        return envelope;
    }
}*/

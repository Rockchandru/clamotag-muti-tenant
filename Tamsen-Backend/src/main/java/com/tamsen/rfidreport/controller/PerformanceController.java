package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.config.DashboardAccess;
import com.tamsen.rfidreport.config.TenantScope;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.service.MasterDashboardPerformanceService;
import com.tamsen.rfidreport.service.PerformanceService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/**
 * Dashboard performance reads. The existing authenticated tenant scope is authoritative.
 * Only global Master Admin requests use the separate bounded daily-rollup aggregation.
 */
@RestController
@RequestMapping("/api/performance")
public class PerformanceController {
    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);
    @Autowired private PerformanceService performanceService;
    @Autowired private MasterDashboardPerformanceService masterPerformanceService;

    @GetMapping("/top")
    public ResponseEntity<?> getTopPerformingStaff(
            Authentication authentication, HttpServletRequest request,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return read(View.TOP, from, to, location, clientCode, page, pageSize);
    }

    @GetMapping("/low")
    public ResponseEntity<?> getLowPerformingStaff(
            Authentication authentication, HttpServletRequest request,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return read(View.LOW, from, to, location, clientCode, page, pageSize);
    }

    @GetMapping("/compliance")
    public ResponseEntity<?> getRoleCompliance(
            Authentication authentication, HttpServletRequest request,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "clientCode", required = false) String clientCode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return read(View.COMPLIANCE, from, to, location, clientCode, page, pageSize);
    }

    private enum View { TOP, LOW, COMPLIANCE }

    private ResponseEntity<?> read(View view, LocalDate from, LocalDate to, String location,
                                   String requestedClient, int page, int pageSize) {
        try {
            TenantScope scope = TenantContext.getTenantScope();
            if (scope == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Missing tenant scope"));
            }
            String selected = scope.clientCode();
            if (scope.isGlobal()) {
                if (!TenantContext.isMasterAdmin()) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Master Admin scope required"));
                }
                if (requestedClient != null && !requestedClient.isBlank()
                        && !"MASTER".equalsIgnoreCase(requestedClient.trim())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("error", "Select the tenant using the authenticated tenant scope"));
                }
            } else {
                if (selected == null || selected.isBlank() || "MASTER".equalsIgnoreCase(selected)) {
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Missing client code in token"));
                }
                if (requestedClient != null && !requestedClient.isBlank()
                        && !selected.equalsIgnoreCase(requestedClient.trim())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Client scope mismatch"));
                }
            }
            DashboardAccess.requireTenantWide(requestedClient);
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
            LocalDate f = from == null ? today.minusDays(30) : from;
            LocalDate t = to == null ? today : to;
            if (f.isAfter(t)) throw new IllegalArgumentException("'from' must not be after 'to'");
            if (f.isBefore(today.minusYears(2))) {
                throw new IllegalArgumentException("Date range cannot exceed 2 years in the past");
            }
            String loc = location == null || location.isBlank() || "ALL".equalsIgnoreCase(location.trim())
                    ? null : location.trim();
            int p = Math.max(1, page);
            int size = Math.max(0, pageSize);
            Object result;
            if (scope.isGlobal()) {
                result = switch (view) {
                    case TOP -> masterPerformanceService.staff(f, t, loc, p, size, true);
                    case LOW -> masterPerformanceService.staff(f, t, loc, p, size, false);
                    case COMPLIANCE -> masterPerformanceService.compliance(f, t, loc, p, size);
                };
            } else {
                result = switch (view) {
                    case TOP -> performanceService.getTopPerformingStaff(f, t, loc, selected, p, size);
                    case LOW -> performanceService.getLowPerformingStaff(f, t, loc, selected, p, size);
                    case COMPLIANCE -> performanceService.getRoleCompliance(f, t, loc, selected, p, size);
                };
            }
            return ResponseEntity.ok(result);
        } catch (CustomMessageException ex) {
            return ResponseEntity.status(ex.getStatus()).body(Map.of("error", ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("Dashboard performance {} failed", view, ex);
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to load dashboard performance"));
        }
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

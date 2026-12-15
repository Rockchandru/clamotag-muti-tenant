package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.JwtUtil;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.repository.ActiveUnitRepository;
import com.tamsen.rfidreport.service.CacheService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DashboardController — FIXED
 *
 * KEY CHANGES:
 *
 * 1. /location-overview — now accepts optional `date` query param and forwards
 *    it to CacheService → DashboardService so the correct date is passed
 *    into the SQL CTE.  Front-end date picker is now fully wired end-to-end.
 *
 * 2. /punch-trends — accepts optional `date` param; passes it to the service
 *    so hourly/weekly data reflects the selected day, not always today.
 *
 * 3. /staff-summary and /staff-summary-full — unchanged in signature; the
 *    service layer now handles ranges internally.
 *
 * 4. All other endpoints — unchanged; they already accept date/start/end params.
 */
@RestController
@RequestMapping("/api")
public class DashboardController {

    private final CacheService           dashservice;
    private final ActiveUnitRepository   actrepository;
    private JwtUtil jwtUtil;

    public DashboardController(ActiveUnitRepository actrepository,
                               CacheService dashservice , JwtUtil jwtUtil) {
        this.dashservice    = dashservice;
        this.actrepository  = actrepository;
        this.jwtUtil=jwtUtil;
    }

    private String normalizeClient(String clientCode) {
        if (clientCode == null) return null;
        String c = clientCode.trim();
        return c.isEmpty() ? null : c;
    }

    private LocalDate eff(LocalDate date) {
        return date != null ? date : LocalDate.now().minusDays(1);
    }

    // =========================================================================
    // DEBUG
    // =========================================================================

    @GetMapping("/debug/latest-activeunits-date")
    public ResponseEntity<Map<String, Object>> debugLatestDate(
            @RequestParam(required = false) String clientCode) {
        LocalDate latest = actrepository.findLatestCreatedDateForClient(normalizeClient(clientCode));
        Map<String, Object> m = new HashMap<>();
        m.put("clientCode", clientCode);
        m.put("latestDate", latest);
        return ResponseEntity.ok(m);
    }

    // =========================================================================
    // TOP-LEVEL COUNTS
    // =========================================================================

    @GetMapping("/total-deployed-locations")
    public ResponseEntity<?> getTotalDeployedLocations(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(
                Map.of("totalDeployedLocations",
                        dashservice.totalDeployedLocations(date, start, end, clientCode)));
    }

    @GetMapping("/total-active-devices")
    public ResponseEntity<?> getTotalActiveDevices(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(
                Map.of("totalActiveDevices",
                        dashservice.totalActiveDevices(date, start, end, clientCode)));
    }

    @GetMapping("/total-punches")
    public ResponseEntity<?> getTotalPunches(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(
                Map.of("totalPunches",
                        dashservice.totalPunches(date, start, end, clientCode)));
    }

    @GetMapping("/overall-active-staff")
    public ResponseEntity<?> getOverallActiveStaff(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(
                Map.of("overallActiveStaff",
                        dashservice.overallActiveStaff(date, start, end, clientCode)));
    }

    @GetMapping("/DashboardSummary")
    public ResponseEntity<DashboardDto> getSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getDashboardSummary(date, start, end, clientCode));
    }

    // =========================================================================
    // LOCATION OVERVIEW
    // FIX: accepts `date` param and forwards it so punch counts reflect UI date
    // =========================================================================

   /* @GetMapping("/location-overview")
    public ResponseEntity<List<LocationOverviewDto>> getLocationOverview(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        // Pass date explicitly; service resolves to latest if null
        return ResponseEntity.ok(dashservice.getLocationOverview(clientCode, date));
    }*/

    // =========================================================================
    // LOCATION / DEVICE / STAFF DETAILS
    // =========================================================================

    @GetMapping("/location-details")
    public ResponseEntity<List<LocationDetailDto>> locationDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchLocationDetails(date, start, end, clientCode));
    }

    @GetMapping("/device-status-summary")
    public ResponseEntity<DeviceStatusSummaryDto> getDeviceStatusSummary(
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getDeviceStatusSummary(clientCode));
    }

    @GetMapping("/device-summary")
    public ResponseEntity<List<DeviceDetailDto>> deviceSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchDeviceSummaryByLocation(date, clientCode));
    }

    @GetMapping("/device-details")
    public ResponseEntity<List<DeviceInfoDto>> deviceDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location) {
        return ResponseEntity.ok(dashservice.fetchDeviceDetails(date, clientCode, location));
    }

    // =========================================================================
    // PUNCH ENDPOINTS
    // =========================================================================

   /* @GetMapping("/punch-summary")
    public ResponseEntity<PunchSummaryDto> getPunchSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(
                dashservice.getPunchSummary(eff(date != null ? date : start), clientCode));
    }*/

    @GetMapping("/punch-details")
    public ResponseEntity<List<PunchDetailDto>> punchDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchPunchSummaryByLocation(date, clientCode));
    }

    // =========================================================================
    // STAFF ENDPOINTS
    // =========================================================================

    /*@GetMapping("/staff-summary")
    public ResponseEntity<StaffSummaryDto> getStaffSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(date, start, end, clientCode));
    }*/

   /* @GetMapping("/staff-summary-full")
    public ResponseEntity<StaffSummaryDto> getStaffSummaryFull(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(eff(date), clientCode));
    }*/

    @GetMapping("/staff-details")
    public ResponseEntity<List<StaffDetailDto>> staffDetails(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "true") boolean activeOnly) {
        return ResponseEntity.ok(dashservice.fetchStaffSummaryByLocation(clientCode, location, activeOnly));
    }

    @GetMapping("/staff-lists")
    public ResponseEntity<List<StaffListDto>> getStaffList(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String name) {
        return ResponseEntity.ok(dashservice.getStaffList(clientCode, location, status, name));
    }

    // =========================================================================
    // ATTENDANCE TREND
    // =========================================================================

    @GetMapping("/attendance-trend")
    public ResponseEntity<List<AttendanceTrendDto>> getAttendanceTrend(
            @RequestParam(required = false) String clientCode,
            @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(dashservice.getAttendanceTrend(clientCode, days));
    }

    // =========================================================================
    // PUNCH TRENDS — FIX: accepts optional `date` param for date-picker support
    // =========================================================================

    @GetMapping("/punch-trends")
    public ResponseEntity<ApiResponse<DashboardTrendResponse>> getPunchTrends(
            Authentication authentication,
            HttpServletRequest request,
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        try {
            String resolvedClient = resolveClientCode(clientCode, authentication, request);
            if (resolvedClient == null && !TenantContext.isMasterAdmin()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(new ApiResponse<>(false, "Missing client code in token", null));
            }

            DashboardTrendResponse response = dashservice.getPunchTrends(resolvedClient, date);

            boolean empty = (response == null)
                    || ((response.getHourlyTrend() == null || response.getHourlyTrend().isEmpty())
                    && (response.getComplianceTrend() == null || response.getComplianceTrend().isEmpty()));

            return ResponseEntity.ok(new ApiResponse<>(
                    true,
                    empty ? "No punch trend data available" : "Punch trend fetched successfully",
                    response));

        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(
                    new ApiResponse<>(false,
                            "Error fetching punch trend: " + e.getMessage(), null));
        }
    }

    private String resolveClientCode(String requestParam,
                                     Authentication authentication,
                                     HttpServletRequest request) {
        // 1. Explicit request param (non-blank)
        if (requestParam != null && !requestParam.isBlank())
            return requestParam.trim();

        // 2. Authentication details
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof String s && !s.isBlank())
                return s;
            if (details instanceof Map<?, ?> map) {
                Object cc = map.get("clientCode");
                if (cc == null) cc = map.get("client_code");
                if (cc != null && !cc.toString().isBlank()) return cc.toString();
            }
        }

        // 3. Request attribute set by JwtAuthFilter
        Object attr = request.getAttribute("clientCode");
        if (attr != null)
            return attr.toString().isBlank() ? null : attr.toString();

        // 4. Custom header
        String header = request.getHeader("X-Client-Code");
        if (header != null && !header.isBlank())
            return header.trim();

        // 5. Parse JWT directly (last resort)
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                String cc = jwtUtil.getClientCode(authHeader.substring(7));
                if (cc != null && !cc.isBlank()) return cc.trim();
            } catch (Exception ignored) {}
        }

        return null;
    }


    // =========================================================================
// LOCATION OVERVIEW — FIXED
// Accepts `date` param, forwards to service directly
// =========================================================================

    @GetMapping("/location-overview")
    public ResponseEntity<List<LocationOverviewDto>> getLocationOverview(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(dashservice.getLocationOverview(clientCode, date));
    }

// =========================================================================
// PUNCH SUMMARY — FIXED
// Now accepts start/end for range, passes all 4 params to service
// =========================================================================

    @GetMapping("/punch-summary")
    public ResponseEntity<PunchSummaryDto> getPunchSummary(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getPunchSummary(date, start, end, clientCode));
    }

// =========================================================================
// STAFF SUMMARY — FIXED
// Routes through getStaffSummaryFull which handles both single and range
// =========================================================================

    @GetMapping("/staff-summary")
    public ResponseEntity<StaffSummaryDto> getStaffSummary(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(date, start, end, clientCode));
    }

// =========================================================================
// STAFF SUMMARY FULL — FIXED
// Removed eff() wrapper + added start/end params so range works here too
// =========================================================================

    @GetMapping("/staff-summary-full")
    public ResponseEntity<StaffSummaryDto> getStaffSummaryFull(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(date, start, end, clientCode));
    }
}
























/*

package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.repository.ActiveUnitRepository;
import com.tamsen.rfidreport.service.DashboardService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.tamsen.rfidreport.service.CacheService;
@RestController
@RequestMapping("/api")
public class DashboardController {


    private String normalizeClient(String clientCode) {
        if (clientCode == null) return null;
        String c = clientCode.trim();
        return c.isEmpty() ? null : c;
    }
   // private final DashboardService dashservice;
    private ActiveUnitRepository actrepository;
    //AFTER: the cache layer implemented use the  use the cacheservice
    private final CacheService dashservice;


    public DashboardController( ActiveUnitRepository actrepository ,CacheService dashservice ) {
        this.dashservice = dashservice;
        */
/*DashboardService dashservice ,*//*

    }


    */
/* ── resolve effective date: use `date` param if provided, else today-1 ── *//*

    private LocalDate eff(LocalDate date) {
        return date != null ? date : LocalDate.now().minusDays(1);
    }




    @GetMapping("/debug/latest-activeunits-date")
    public ResponseEntity<Map<String,Object>> debugLatestDate(@RequestParam(value="clientCode", required=false) String clientCode) {
        LocalDate latest = actrepository.findLatestCreatedDateForClient(normalizeClient(clientCode));
        Map<String,Object> m = new HashMap<>();
        m.put("clientCode", clientCode);
        m.put("latestDate", latest);
        return ResponseEntity.ok(m);
    }



//============================ complete working code dashboard ====================


    // ── Top-level counts ─────────────────────────────────────────────────────

    @GetMapping("/total-deployed-locations")
    public ResponseEntity<?> getTotalDeployedLocations(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        Long value = dashservice.totalDeployedLocations(date, start, end, clientCode);
        return ResponseEntity.ok(Map.of("totalDeployedLocations", value));
    }

    @GetMapping("/total-active-devices")
    public ResponseEntity<?> getTotalActiveDevices(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        Long value = dashservice.totalActiveDevices(date, start, end, clientCode);
        return ResponseEntity.ok(Map.of("totalActiveDevices", value));
    }

    @GetMapping("/total-punches")
    public ResponseEntity<?> getTotalPunches(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        Long value = dashservice.totalPunches(date, start, end, clientCode);
        return ResponseEntity.ok(Map.of("totalPunches", value));
    }

    @GetMapping("/overall-active-staff")
    public ResponseEntity<?> getOverallActiveStaff(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        Long value = dashservice.overallActiveStaff(date, start, end, clientCode);
        return ResponseEntity.ok(Map.of("overallActiveStaff", value));
    }

    @GetMapping("/DashboardSummary")
    public ResponseEntity<DashboardDto> getSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getDashboardSummary(date, start, end, clientCode));
    }

    // ── Location overview (merged, real values) ───────────────────────────────

    @GetMapping("/location-overview")
    public ResponseEntity<List<LocationOverviewDto>> getLocationOverview(
            @RequestParam(required = false) String clientCode) {

        return ResponseEntity.ok(dashservice.getLocationOverview(clientCode));
    }
*/
/*
    }

/*

    @GetMapping("/location-overview")
    public ResponseEntity<List<LocationOverviewDto>> getLocationOverview(
            @RequestParam(required = false) String clientCode,
            @RequestParam(defaultValue = "false") boolean refresh) {

        String client = (clientCode == null) ? "" : clientCode.trim();


        List<LocationOverviewDto> response = dashservice.getLocationOverview(client);

        return ResponseEntity.ok(response);
    }
*//*



   */
/* @GetMapping("/location-overview")
    public ResponseEntity<List<LocationOverviewDto>> getLocationOverview(
            @RequestParam(required = false) String clientCode,
            @RequestParam(defaultValue = "false") boolean refresh) {

        String client = (clientCode == null) ? "" : clientCode.trim();

        // 🔹 refresh cache if needed
        if (refresh) {
            dashservice.refreshLocationOverview(client);
        }

        List<LocationOverviewDto> response = dashservice.getLocationOverview(client);

        return ResponseEntity.ok(response);
    }*//*


    // Keep /location-details for backward compatibility
    @GetMapping("/location-details")
    public ResponseEntity<List<LocationDetailDto>> locationDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchLocationDetails(date, start, end, clientCode));
    }



    @GetMapping("/device-status-summary")
    public ResponseEntity<DeviceStatusSummaryDto> getDeviceStatusSummary(
            @RequestParam(required = false) String clientCode) {

        return ResponseEntity.ok(dashservice.getDeviceStatusSummary(clientCode));
    }

    @GetMapping("/device-summary")
    public ResponseEntity<List<DeviceDetailDto>> deviceSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchDeviceSummaryByLocation(date, clientCode));
    }

    @GetMapping("/device-details")
    public ResponseEntity<List<DeviceInfoDto>> deviceDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location) {
        return ResponseEntity.ok(dashservice.fetchDeviceDetails(date, clientCode, location));
    }

    // ── Punch endpoints ───────────────────────────────────────────────────────

    @GetMapping("/punch-summary")
    public ResponseEntity<PunchSummaryDto> getPunchSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getPunchSummary(eff(date != null ? date : start), clientCode));
    }

    @GetMapping("/punch-details")
    public ResponseEntity<List<PunchDetailDto>> punchDetails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.fetchPunchSummaryByLocation(date, clientCode));
    }

    // ── Staff endpoints ───────────────────────────────────────────────────────

    @GetMapping("/staff-summary")
    public ResponseEntity<StaffSummaryDto> getStaffSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(date, start, end, clientCode));
    }

    @GetMapping("/staff-summary-full")
    public ResponseEntity<StaffSummaryDto> getStaffSummaryFull(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String clientCode) {
        return ResponseEntity.ok(dashservice.getStaffSummaryFull(eff(date), clientCode));
    }

    @GetMapping("/staff-details")
    public ResponseEntity<List<StaffDetailDto>> staffDetails(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location,
            @RequestParam(required = false, defaultValue = "true") boolean activeOnly) {
        return ResponseEntity.ok(dashservice.fetchStaffSummaryByLocation(clientCode, location, activeOnly));
    }

    @GetMapping("/staff-lists")
    public ResponseEntity<List<StaffListDto>> getStaffList(
            @RequestParam(required = false) String clientCode,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String name) {
        return ResponseEntity.ok(dashservice.getStaffList(clientCode, location, status, name));
    }

    // ── Attendance trend ──────────────────────────────────────────────────────

    @GetMapping("/attendance-trend")
    public ResponseEntity<List<AttendanceTrendDto>> getAttendanceTrend(
            @RequestParam(required = false) String clientCode,
            @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(dashservice.getAttendanceTrend(clientCode, days));
    }

    @GetMapping("/punch-trends")
    public ResponseEntity<ApiResponse<DashboardTrendResponse>> getPunchTrends(
            @RequestParam(required = false) String clientCode) {

        try {
            DashboardTrendResponse response = dashservice.getPunchTrends(clientCode);

            if (response == null ||
                    (response.getHourlyTrend() == null || response.getHourlyTrend().isEmpty()) &&
                            (response.getComplianceTrend() == null || response.getComplianceTrend().isEmpty())) {

                return ResponseEntity.ok(
                        new ApiResponse<>(
                                true,
                                "No punch trend data available",
                                response
                        )
                );
            }

            return ResponseEntity.ok(
                    new ApiResponse<>(
                            true,
                            "Punch trend fetched successfully",
                            response
                    )
            );

        } catch (Exception e) {

            return ResponseEntity.internalServerError().body(
                    new ApiResponse<>(
                            false,
                            "Error fetching punch trend: " + e.getMessage(),
                            null
                    )
            );
        }
    }
}



*/

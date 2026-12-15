package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/**
 * CacheService — UPDATED
 *
 * Changes vs previous version:
 *
 * 1. getLocationOverview(clientCode, targetDate) — new date-aware overload.
 *    Cache key includes the date so different dates get separate cache entries.
 *    The no-date overload now delegates here with null so it still gets cached.
 *
 * 2. getPunchTrends(clientCode, refDate) — new date-aware overload so the
 *    hourly/compliance charts respect the front-end date picker.
 *    NOT cached (real-time data) — same as before.
 *
 * Everything else is unchanged.
 */
@Service
public class CacheService {

    private static final Logger logger = LoggerFactory.getLogger(CacheService.class);

    private final DashboardService dashboardService;
    private final SummaryService   summaryService;

    public CacheService(DashboardService dashboardService,
                        SummaryService summaryService) {
        this.dashboardService = dashboardService;
        this.summaryService   = summaryService;
    }

    // =========================================================================
    // DASHBOARD SECTION
    // =========================================================================

    @Cacheable(
            cacheNames = "dashboardSummary",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public DashboardDto getDashboardSummary(LocalDate date, LocalDate start,
                                            LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] dashboardSummary client={} date={}", clientCode, date);
        return dashboardService.getDashboardSummary(date, start, end, clientCode);
    }

    // ── Location overview — date-unaware (defaults to latest) ────────────────

    @Cacheable(
            cacheNames = "locationOverview",
            key = "(#clientCode ?: 'ALL') + ':null'",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
        logger.debug("[CACHE MISS] locationOverview client={}", clientCode);
        return dashboardService.getLocationOverview(clientCode, null);
    }

    // ── Location overview — date-aware (from date picker) ────────────────────
/*
    @Cacheable(
            cacheNames = "locationOverview",
            key = "(#clientCode ?: 'ALL') + ':' + (#targetDate ?: 'null')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationOverviewDto> getLocationOverview(String clientCode, LocalDate targetDate) {
        logger.debug("[CACHE MISS] locationOverview client={} date={}", clientCode, targetDate);
        return dashboardService.getLocationOverview(clientCode, targetDate);
    }*/

    @Cacheable(
            cacheNames = "punchSummary",
            key = "#date + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public PunchSummaryDto getPunchSummary(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] punchSummary date={} client={}", date, clientCode);
        return dashboardService.getPunchSummary(date, clientCode);
    }

    @Cacheable(
            cacheNames = "staffSummary",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, LocalDate start,
                                               LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] staffSummary date={} client={}", date, clientCode);
        return dashboardService.getStaffSummaryFull(date, start, end, clientCode);
    }

    @Cacheable(
            cacheNames = "staffSummary",
            key = "#date + ':null:null:' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] staffSummary(date) date={} client={}", date, clientCode);
        return dashboardService.getStaffSummaryFull(date, clientCode);
    }

    @Cacheable(
            cacheNames = "attendanceTrend",
            key = "(#clientCode ?: 'ALL') + ':' + #days",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<AttendanceTrendDto> getAttendanceTrend(String clientCode, int days) {
        logger.debug("[CACHE MISS] attendanceTrend client={} days={}", clientCode, days);
        return dashboardService.getAttendanceTrend(clientCode, days);
    }

    @Cacheable(
            cacheNames = "staffList",
            key = "(#clientCode ?: 'ALL') + ':' + (#location ?: '') + ':' + (#status ?: '') + ':' + (#name ?: '')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<StaffListDto> getStaffList(String clientCode, String location,
                                           String status, String name) {
        logger.debug("[CACHE MISS] staffList client={} location={}", clientCode, location);
        return dashboardService.getStaffList(clientCode, location, status, name);
    }

    @Cacheable(
            cacheNames = "deviceSummary",
            key = "#clientCode ?: 'ALL'",
            unless = "#result == null"
    )
    public DeviceStatusSummaryDto getDeviceStatusSummary(String clientCode) {
        logger.debug("[CACHE MISS] deviceSummary client={}", clientCode);
        return dashboardService.getDeviceStatusSummary(clientCode);
    }

    @Cacheable(
            cacheNames = "locationDetails",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationDetailDto> fetchLocationDetails(LocalDate date, LocalDate start,
                                                        LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] locationDetails date={} client={}", date, clientCode);
        return dashboardService.fetchLocationDetails(date, start, end, clientCode);
    }

    @Cacheable(
            cacheNames = "punchSummary",
            key = "'byLocation:' + #date + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<PunchDetailDto> fetchPunchSummaryByLocation(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] punchByLocation date={} client={}", date, clientCode);
        return dashboardService.fetchPunchSummaryByLocation(date, clientCode);
    }

    // ── Punch trends — NOT cached (real-time); date-aware overload added ──────

    public DashboardTrendResponse getPunchTrends(String clientCode) {
        logger.debug("[NO CACHE] getPunchTrends client={}", clientCode);
        return dashboardService.getPunchTrends(clientCode);
    }

    public DashboardTrendResponse getPunchTrends(String clientCode, LocalDate refDate) {
        logger.debug("[NO CACHE] getPunchTrends client={} date={}", clientCode, refDate);
        return dashboardService.getPunchTrends(clientCode, refDate);
    }

    // ── Passthroughs ──────────────────────────────────────────────────────────

    public StaffSummaryDto getStaffSummary(LocalDate date, LocalDate start,
                                           LocalDate end, String clientCode) {
        return getStaffSummaryFull(date, start, end, clientCode);
    }

    public Long totalDeployedLocations(LocalDate date, LocalDate start,
                                       LocalDate end, String clientCode) {
        return dashboardService.totalDeployedLocations(date, start, end, clientCode);
    }

    public Long totalActiveDevices(LocalDate date, LocalDate start,
                                   LocalDate end, String clientCode) {
        return dashboardService.totalActiveDevices(date, start, end, clientCode);
    }

    public Long totalPunches(LocalDate date, LocalDate start,
                             LocalDate end, String clientCode) {
        return dashboardService.totalPunches(date, start, end, clientCode);
    }

    public Long overallActiveStaff(LocalDate date, LocalDate start,
                                   LocalDate end, String clientCode) {
        return dashboardService.overallActiveStaff(date, start, end, clientCode);
    }

    public List<DeviceDetailDto> fetchDeviceSummaryByLocation(LocalDate date, String clientCode) {
        return dashboardService.fetchDeviceSummaryByLocation(date, clientCode);
    }

    public List<DeviceInfoDto> fetchDeviceDetails(LocalDate date, String clientCode, String location) {
        return dashboardService.fetchDeviceDetails(date, clientCode, location);
    }

    public List<StaffDetailDto> fetchStaffSummaryByLocation(String clientCode,
                                                            String location, boolean activeOnly) {
        return dashboardService.fetchStaffSummaryByLocation(clientCode, location, activeOnly);
    }

    // =========================================================================
    // REPORT SECTION  (unchanged)
    // =========================================================================

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'summary:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheSummary(
            String clientCode, LocalDate date, String location,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] summary client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'tower:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL') + ':' + (#tower ?: 'All')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheTowerReport(
            String clientCode, LocalDate date, String location, String tower,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] towerReport client={} date={} loc={} tower={}", clientCode, date, location, tower);
        return builder.get();
    }

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'room:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<RoomPunchSummary> buildAndCacheRoomReport(
            String clientCode, LocalDate date, String location,
            Supplier<List<RoomPunchSummary>> builder) {
        logger.debug("[CACHE MISS] roomReport client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'stafffood:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<StaffFoodRow> getStaffFoodData(String clientCode, LocalDate date, String location) {
        logger.debug("[CACHE MISS] staffFood client={} date={} loc={}", clientCode, date, location);
        return summaryService.getStaffFoodReport(date, location, clientCode);
    }

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'nonpunch:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheNonPunching(
            String clientCode, LocalDate date, String location,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] nonPunching client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    @Cacheable(
            cacheNames = "clientCodeByLocation",
            key = "#location?.trim().toLowerCase()",
            unless = "#result == null"
    )
    public String getClientCodeForLocation(String location) {
        logger.debug("[CACHE MISS] clientCode for location={}", location);
        return summaryService.getClientCodeForLocation(location);
    }

    // =========================================================================
    // CACHE EVICTION
    // =========================================================================

    @Caching(evict = {
            @CacheEvict(cacheNames = "dashboardSummary",  allEntries = true),
            @CacheEvict(cacheNames = "locationOverview",  allEntries = true),
            @CacheEvict(cacheNames = "punchSummary",      allEntries = true),
            @CacheEvict(cacheNames = "staffSummary",      allEntries = true),
            @CacheEvict(cacheNames = "attendanceTrend",   allEntries = true),
            @CacheEvict(cacheNames = "staffList",         allEntries = true),
            @CacheEvict(cacheNames = "deviceSummary",     allEntries = true),
            @CacheEvict(cacheNames = "locationDetails",   allEntries = true),
            @CacheEvict(cacheNames = "latestPunchDate",   allEntries = true)
    })
    public void evictDashboardCaches() {
        logger.info("Dashboard caches evicted");
    }

    @CacheEvict(cacheNames = "reportSummary", allEntries = true)
    public void evictReportCaches() {
        logger.info("Report caches evicted");
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "dashboardSummary",     allEntries = true),
            @CacheEvict(cacheNames = "locationOverview",     allEntries = true),
            @CacheEvict(cacheNames = "punchSummary",         allEntries = true),
            @CacheEvict(cacheNames = "staffSummary",         allEntries = true),
            @CacheEvict(cacheNames = "attendanceTrend",      allEntries = true),
            @CacheEvict(cacheNames = "staffList",            allEntries = true),
            @CacheEvict(cacheNames = "deviceSummary",        allEntries = true),
            @CacheEvict(cacheNames = "locationDetails",      allEntries = true),
            @CacheEvict(cacheNames = "latestPunchDate",      allEntries = true),
            @CacheEvict(cacheNames = "reportSummary",        allEntries = true),
            @CacheEvict(cacheNames = "clientCodeByLocation", allEntries = true)
    })
    public void evictAllCaches() {
        logger.info("All caches evicted");
    }



    // date picker issues fixed

    // =========================================================================
// LOCATION OVERVIEW — date-aware cache key
// =========================================================================

    @Cacheable(
            cacheNames = "locationOverview",
            key = "(#clientCode ?: 'ALL') + ':' + (#targetDate ?: 'null')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationOverviewDto> getLocationOverview(String clientCode, LocalDate targetDate) {
        logger.debug("[CACHE MISS] locationOverview client={} date={}", clientCode, targetDate);
        return dashboardService.getLocationOverview(clientCode, targetDate);
    }

// =========================================================================
// PUNCH SUMMARY — FIXED cache key includes start+end for range queries
// Old: getPunchSummary(LocalDate date, String clientCode)  ← wrong, removed
// New: getPunchSummary(date, start, end, clientCode)       ← correct
// =========================================================================

    @Cacheable(
            cacheNames = "punchSummary",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public PunchSummaryDto getPunchSummary(LocalDate date, LocalDate start,
                                           LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] punchSummary date={} start={} end={} client={}",
                date, start, end, clientCode);
        return dashboardService.getPunchSummary(date, start, end, clientCode);
    }

    /**
     * Active-unit mutations change the location overview used while rebuilding
     * the materialized dashboard summary.  Evict only the dashboard entries
     * whose source is affected by Activeunits_table.
     */
    @Caching(evict = {
            @CacheEvict(cacheNames = "locationOverview", allEntries = true),
            @CacheEvict(cacheNames = "deviceSummary", allEntries = true)
    })
    public void evictActiveUnitDashboardCaches() {
        logger.info("Active-unit dashboard caches evicted");
    }
}




































/*
package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

*/
/**
 * CacheService — FINAL MERGED VERSION
 *
 * Single file replaces both:
 *   - CacheDashboardService  (dashboard endpoints)
 *   - CacheReportService     (report/summary endpoints)
 *
 * HOW IT WORKS (same pattern for every method):
 *   1. Spring AOP intercepts the call
 *   2. Checks Caffeine cache using the key
 *   3. Cache HIT  → returns result in 0.001ms, DB never called
 *   4. Cache MISS → calls delegate (DashboardService or SummaryService)
 *                   stores result in cache, returns it
 *
 * ZERO BUSINESS LOGIC HERE.
 * Every method delegates 100% to DashboardService or SummaryService.
 * Output is byte-for-byte identical to before — just faster.
 *
 * INJECT THIS CLASS INTO:
 *   - DashboardController  (replace DashboardService field with CacheService)
 *   - MainController       (inject CacheService alongside existing fields)
 *
 * CACHE KEY SAFETY:
 *   Every key includes clientCode (from JWT) so Client A never sees
 *   Client B's data. Different dates = different entries.
 *//*

@Service
public class CacheService {

    private static final Logger logger = LoggerFactory.getLogger(CacheService.class);

    // Both delegates injected — no logic duplication
    private final DashboardService dashboardService;
    private final SummaryService   summaryService;

    public CacheService(DashboardService dashboardService,
                        SummaryService summaryService) {
        this.dashboardService = dashboardService;
        this.summaryService   = summaryService;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  DASHBOARD SECTION
    //  Called from DashboardController (replace dashservice field with this)
    // ══════════════════════════════════════════════════════════════════════════

    @Cacheable(
            cacheNames = "dashboardSummary",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public DashboardDto getDashboardSummary(LocalDate date, LocalDate start,
                                            LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] dashboardSummary client={} date={}", clientCode, date);
        return dashboardService.getDashboardSummary(date, start, end, clientCode);
    }

    // Most important — heaviest query in the whole app
    @Cacheable(
            cacheNames = "locationOverview",
            key = "#clientCode ?: 'ALL'",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
        logger.debug("[CACHE MISS] locationOverview client={}", clientCode);
        return dashboardService.getLocationOverview(clientCode);
    }

    @Cacheable(
            cacheNames = "punchSummary",
            key = "#date + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public PunchSummaryDto getPunchSummary(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] punchSummary date={} client={}", date, clientCode);
        return dashboardService.getPunchSummary(date, clientCode);
    }

    @Cacheable(
            cacheNames = "staffSummary",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, LocalDate start,
                                               LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] staffSummary date={} client={}", date, clientCode);
        return dashboardService.getStaffSummaryFull(date, start, end, clientCode);
    }

    // Overload used by /staff-summary-full endpoint
    @Cacheable(
            cacheNames = "staffSummary",
            key = "#date + ':null:null:' + (#clientCode ?: 'ALL')",
            unless = "#result == null"
    )
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] staffSummary(date) date={} client={}", date, clientCode);
        return dashboardService.getStaffSummaryFull(date, clientCode);
    }

    @Cacheable(
            cacheNames = "attendanceTrend",
            key = "(#clientCode ?: 'ALL') + ':' + #days",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<AttendanceTrendDto> getAttendanceTrend(String clientCode, int days) {
        logger.debug("[CACHE MISS] attendanceTrend client={} days={}", clientCode, days);
        return dashboardService.getAttendanceTrend(clientCode, days);
    }

    @Cacheable(
            cacheNames = "staffList",
            key = "(#clientCode ?: 'ALL') + ':' + (#location ?: '') + ':' + (#status ?: '') + ':' + (#name ?: '')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<StaffListDto> getStaffList(String clientCode, String location,
                                           String status, String name) {
        logger.debug("[CACHE MISS] staffList client={} location={}", clientCode, location);
        return dashboardService.getStaffList(clientCode, location, status, name);
    }

    @Cacheable(
            cacheNames = "deviceSummary",
            key = "#clientCode ?: 'ALL'",
            unless = "#result == null"
    )
    public DeviceStatusSummaryDto getDeviceStatusSummary(String clientCode) {
        logger.debug("[CACHE MISS] deviceSummary client={}", clientCode);
        return dashboardService.getDeviceStatusSummary(clientCode);
    }

    @Cacheable(
            cacheNames = "locationDetails",
            key = "#date + ':' + #start + ':' + #end + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<LocationDetailDto> fetchLocationDetails(LocalDate date, LocalDate start,
                                                        LocalDate end, String clientCode) {
        logger.debug("[CACHE MISS] locationDetails date={} client={}", date, clientCode);
        return dashboardService.fetchLocationDetails(date, start, end, clientCode);
    }

    @Cacheable(
            cacheNames = "punchSummary",
            key = "'byLocation:' + #date + ':' + (#clientCode ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<PunchDetailDto> fetchPunchSummaryByLocation(LocalDate date, String clientCode) {
        logger.debug("[CACHE MISS] punchByLocation date={} client={}", date, clientCode);
        return dashboardService.fetchPunchSummaryByLocation(date, clientCode);
    }

    public DashboardTrendResponse getPunchTrends(String clientCode) {
        logger.debug("[NO CACHE] getPunchTrends client={}", clientCode);
        return dashboardService.getPunchTrends(clientCode);
    }

    // ── Passthrough (not cached — too variable or device-state data) ──────────

    public StaffSummaryDto getStaffSummary(LocalDate date, LocalDate start,
                                           LocalDate end, String clientCode) {
        return getStaffSummaryFull(date, start, end, clientCode); // reuses cached version
    }

    public Long totalDeployedLocations(LocalDate date, LocalDate start,
                                       LocalDate end, String clientCode) {
        return dashboardService.totalDeployedLocations(date, start, end, clientCode);
    }

    public Long totalActiveDevices(LocalDate date, LocalDate start,
                                   LocalDate end, String clientCode) {
        return dashboardService.totalActiveDevices(date, start, end, clientCode);
    }

    public Long totalPunches(LocalDate date, LocalDate start,
                             LocalDate end, String clientCode) {
        return dashboardService.totalPunches(date, start, end, clientCode);
    }

    public Long overallActiveStaff(LocalDate date, LocalDate start,
                                   LocalDate end, String clientCode) {
        return dashboardService.overallActiveStaff(date, start, end, clientCode);
    }

    public List<DeviceDetailDto> fetchDeviceSummaryByLocation(LocalDate date, String clientCode) {
        return dashboardService.fetchDeviceSummaryByLocation(date, clientCode);
    }

    public List<DeviceInfoDto> fetchDeviceDetails(LocalDate date, String clientCode, String location) {
        return dashboardService.fetchDeviceDetails(date, clientCode, location);
    }

    public List<StaffDetailDto> fetchStaffSummaryByLocation(String clientCode,
                                                            String location, boolean activeOnly) {
        return dashboardService.fetchStaffSummaryByLocation(clientCode, location, activeOnly);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  REPORT SECTION
    //  Called from MainController (inject CacheService alongside existing fields)
    // ══════════════════════════════════════════════════════════════════════════

    */
/**
     * /api/summary — employee floor summary
     *
     * Supplier pattern: MainController builds the list exactly as before.
     * On cache MISS  → supplier runs → result stored → returned.
     * On cache HIT   → supplier never called → result from Caffeine.
     *
     * Usage in MainController:
     *   List<EmployeeFloorSummary> summariesForLocation =
     *       cacheService.buildAndCacheSummary(clientCode, reportDate, loc, () -> {
     *           // existing build logic unchanged
     *           List<EmployeeFloorSummary> built = new ArrayList<>();
     *           for (Object[] headerRow : dedupedHeaderRows) {
     *               EmployeeFloorSummary s = summaryService.buildSummaryForEmployee(...);
     *               if (s != null) { s.setLocation(loc); built.add(s); }
     *           }
     *           return built;
     *       });
     *//*

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'summary:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheSummary(
            String clientCode, LocalDate date, String location,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] summary client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    */
/**
     * /api/tower-report
     *
     * Usage in MainController:
     *   List<EmployeeFloorSummary> summaries =
     *       cacheService.buildAndCacheTowerReport(clientCode, reportDate, location, tower, () -> {
     *           // existing build logic unchanged
     *           return summaryService.buildSummaries(rows, start, end, location, clientCode, tower);
     *       });
     *//*

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'tower:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL') + ':' + (#tower ?: 'All')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheTowerReport(
            String clientCode, LocalDate date, String location, String tower,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] towerReport client={} date={} loc={} tower={}", clientCode, date, location, tower);
        return builder.get();
    }

    */
/**
     * /api/roomreport (JSON list)
     *
     * Usage in MainController:
     *   List<RoomPunchSummary> allSummaries =
     *       cacheService.buildAndCacheRoomReport(clientCode, reportDate, locKey, () ->
     *           summaryService.getRoomSummaryForEmployeeShiftAware(
     *               effectiveNameFilter, reportDate, locKey, clientCode,
     *               shiftH, dayStart, nightStart)
     *       );
     *//*

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'room:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<RoomPunchSummary> buildAndCacheRoomReport(
            String clientCode, LocalDate date, String location,
            Supplier<List<RoomPunchSummary>> builder) {
        logger.debug("[CACHE MISS] roomReport client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    */
/**
     * /api/stafffood
     *
     * Usage in MainController:
     *   List<StaffFoodRow> all =
     *       cacheService.getStaffFoodData(clientCode, reportDate, locKey);
     * (direct call — no supplier needed, delegates straight to SummaryService)
     *//*

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'stafffood:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<StaffFoodRow> getStaffFoodData(String clientCode, LocalDate date, String location) {
        logger.debug("[CACHE MISS] staffFood client={} date={} loc={}", clientCode, date, location);
        return summaryService.getStaffFoodReport(date, location, clientCode);
    }

    */
/**
     * /api/nonpunching-summary
     *
     * Usage in MainController:
     *   List<EmployeeFloorSummary> summaries =
     *       cacheService.buildAndCacheNonPunching(clientCode, reportDate, loc, () -> {
     *           List<Object[]> rows = nameMappingRepository
     *               .getNonPunchingEmployees(start, end, loc, clientCode);
     *           return summaryService.buildNonPunchingSummaries(rows, start, end, loc, clientCode);
     *       });
     *//*

    @Cacheable(
            cacheNames = "reportSummary",
            key = "'nonpunch:' + (#clientCode ?: 'ALL') + ':' + #date + ':' + (#location ?: 'ALL')",
            unless = "#result == null || #result.isEmpty()"
    )
    public List<EmployeeFloorSummary> buildAndCacheNonPunching(
            String clientCode, LocalDate date, String location,
            Supplier<List<EmployeeFloorSummary>> builder) {
        logger.debug("[CACHE MISS] nonPunching client={} date={} loc={}", clientCode, date, location);
        return builder.get();
    }

    */
/**
     * clientCode lookup — shared by BOTH dashboard and report sections.
     * Replaces the ConcurrentHashMap inside SummaryService with a proper
     * Caffeine-backed cache that has a 30-min TTL.
     *
     * Usage everywhere you currently call summaryService.getClientCodeForLocation(loc):
     *   String clientCode = cacheService.getClientCodeForLocation(loc);
     *//*

    @Cacheable(
            cacheNames = "clientCodeByLocation",
            key = "#location?.trim().toLowerCase()",
            unless = "#result == null"
    )
    public String getClientCodeForLocation(String location) {
        logger.debug("[CACHE MISS] clientCode for location={}", location);
        return summaryService.getClientCodeForLocation(location);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  CACHE EVICTION
    //  Call evictAll() after bulk data import so fresh data is served.
    //  Individual evict methods let you clear only what changed.
    // ══════════════════════════════════════════════════════════════════════════

    */
/** Evict dashboard caches only *//*

    @Caching(evict = {
            @CacheEvict(cacheNames = "dashboardSummary",     allEntries = true),
            @CacheEvict(cacheNames = "locationOverview",     allEntries = true),
            @CacheEvict(cacheNames = "punchSummary",         allEntries = true),
            @CacheEvict(cacheNames = "staffSummary",         allEntries = true),
            @CacheEvict(cacheNames = "attendanceTrend",      allEntries = true),
            @CacheEvict(cacheNames = "staffList",            allEntries = true),
            @CacheEvict(cacheNames = "deviceSummary",        allEntries = true),
            @CacheEvict(cacheNames = "locationDetails",      allEntries = true),
            @CacheEvict(cacheNames = "latestPunchDate",      allEntries = true)
    })
    public void evictDashboardCaches() {
        logger.info("Dashboard caches evicted");
    }

    */
/** Evict report caches only *//*

    @CacheEvict(cacheNames = "reportSummary", allEntries = true)
    public void evictReportCaches() {
        logger.info("Report caches evicted");
    }

    */
/** Evict ALL caches — call after bulk data import *//*

    @Caching(evict = {
            @CacheEvict(cacheNames = "dashboardSummary",     allEntries = true),
            @CacheEvict(cacheNames = "locationOverview",     allEntries = true),
            @CacheEvict(cacheNames = "punchSummary",         allEntries = true),
            @CacheEvict(cacheNames = "staffSummary",         allEntries = true),
            @CacheEvict(cacheNames = "attendanceTrend",      allEntries = true),
            @CacheEvict(cacheNames = "staffList",            allEntries = true),
            @CacheEvict(cacheNames = "deviceSummary",        allEntries = true),
            @CacheEvict(cacheNames = "locationDetails",      allEntries = true),
            @CacheEvict(cacheNames = "latestPunchDate",      allEntries = true),
            @CacheEvict(cacheNames = "reportSummary",        allEntries = true),
            @CacheEvict(cacheNames = "clientCodeByLocation", allEntries = true)
    })
    public void evictAllCaches() {
        logger.info("All caches evicted");
    }
}*/

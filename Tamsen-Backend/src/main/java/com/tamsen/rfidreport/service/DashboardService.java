
package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.*;
import com.tamsen.rfidreport.repository.ActiveUnitRepository;
import com.tamsen.rfidreport.repository.DashboardRepository;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * DashboardService — FIXED + OPTIMISED
 *
 * KEY CHANGES:
 *
 * 1. getLocationOverview(clientCode, targetDate) — now forwards the resolved
 *    date to findLocationOverview so the CTE gets the correct date instead of
 *    computing a per-location MAX that may differ from the UI-selected date.
 *
 * 2. getDashboardSummary — runs its 4 sub-queries in PARALLEL via
 *    CompletableFuture so total latency ≈ slowest single query, not their sum.
 *
 * 3. getPunchTrends — passes explicit refDate to repository instead of relying
 *    on CURRENT_DATE inside SQL; supports custom date-picker ranges.
 *
 * 4. totalActiveDevices / totalDeployedLocations — delegate to the fixed
 *    per-location-latest-snapshot queries in DashboardRepository (no longer
 *    returns only the last-inserted location's value).
 *
 * 5. getStaffSummary / getStaffSummaryFull — support date ranges via the
 *    new *Range query variants in DashboardRepository.
 */
@Slf4j
@Service
public class DashboardService {

    private static final Logger logger = LoggerFactory.getLogger(DashboardService.class);

    private final ActiveUnitRepository    activeUnitRepository;
    private final DashboardRepository     dashrepository;
    private final NameMappingRepository   nameMappingRepository;
    private final EmployeeSwipeRepository emprepository;

    public DashboardService(ActiveUnitRepository activeUnitRepository,
                            DashboardRepository dashrepository,
                            NameMappingRepository nameMappingRepository,
                            EmployeeSwipeRepository emprepository) {
        this.activeUnitRepository  = activeUnitRepository;
        this.dashrepository        = dashrepository;
        this.nameMappingRepository = nameMappingRepository;
        this.emprepository         = emprepository;
    }

    // =========================================================================
    // NORMALISE HELPERS
    // =========================================================================

    public LocalDate[] normalizeRange(LocalDate date, LocalDate start, LocalDate end) {
        if (date  != null) return new LocalDate[]{date,  date};
        if (start != null) return new LocalDate[]{start, end != null ? end : start};
        return new LocalDate[]{null, null};
    }

    public String normalizeClient(String clientCode) {
        if (clientCode == null) return null;
        String c = clientCode.trim();
        return c.isEmpty() ? null : c;
    }

    public LocalDate effectiveDateOrDefault(LocalDate date) {
        return date != null ? date : LocalDate.now().minusDays(1);
    }

    /**
     * Resolves the best date to use: the requested date if it has punches,
     * otherwise the most recent date that does.
     */
    private LocalDate resolveDate(LocalDate requested, String client) {
        LocalDate use = requested != null ? requested : LocalDate.now().minusDays(1);
        try {
            Long count = dashrepository.getTotalPunchesForDate(use, client);
            if (count != null && count > 0) return use;
        } catch (Exception e) { /* fallback */ }
        try {
            LocalDate latest = dashrepository.findLatestPunchDate(client);
            if (latest != null) return latest;
        } catch (Exception e) { /* ignore */ }
        return use;
    }

    // =========================================================================
    // DEPLOYED LOCATIONS
    // =========================================================================

    @Transactional(readOnly = true)
    public Long totalDeployedLocations(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
        LocalDate[] r      = normalizeRange(date, start, end);
        String      client = normalizeClient(clientCode);

        if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
            Long total = dashrepository.getTotalDeployedLocations(r[0], r[1], client);
            if (total != null && total > 0L) return total;
        }

        // Single date or no date — pass null for both start/end so the
        // fixed per-location-latest query returns the full current count
        Long val = dashrepository.getTotalDeployedLocations(null, null, client);
        return val != null ? val : 0L;
    }

    // =========================================================================
    // ACTIVE DEVICES
    // FIX: now uses per-location latest snapshot, not global latest date
    // =========================================================================

    @Transactional(readOnly = true)
    public Long totalActiveDevices(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
        LocalDate[] r      = normalizeRange(date, start, end);
        String      client = normalizeClient(clientCode);

        // For range queries pass the dates; query still uses per-location latest within range
        if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
            Long total = dashrepository.getTotalActiveDevices(r[0], r[1], client);
            if (total != null && total > 0L) return total;
        }

        // Single date or no date → always use null bounds so ALL locations
        // contribute their latest snapshot (fixes "shows only last added" bug)
        Long val = dashrepository.getTotalActiveDevices(null, null, client);
        return val != null ? val : 0L;
    }

    // =========================================================================
    // TOTAL PUNCHES
    // =========================================================================

    @Transactional(readOnly = true)
    public Long totalPunches(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
        LocalDate[] r      = normalizeRange(date, start, end);
        String      client = normalizeClient(clientCode);
        try {
            if (r[0] != null) {
                Long v = dashrepository.getTotalPunchesBetweenDates(
                        r[0], r[1] != null ? r[1] : r[0], client);
                if (v != null && v > 0) return v;
            }
            LocalDate latest = dashrepository.findLatestPunchDate(client);
            if (latest != null) {
                Long v = dashrepository.getTotalPunchesForDate(latest, client);
                return v != null ? v : 0L;
            }
        } catch (Exception e) {
            logger.warn("totalPunches failed: {}", e.getMessage());
        }
        return 0L;
    }

    // =========================================================================
    // OVERALL ACTIVE STAFF
    // =========================================================================

    @Transactional(readOnly = true)
    public Long overallActiveStaff(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
        LocalDate[] r      = normalizeRange(date, start, end);
        String      client = normalizeClient(clientCode);
        try {
            LocalDate useDate = resolveDate(r[0], client);
            if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
                Long v = dashrepository.getOverallActiveStaffBetween(r[0], r[1], client);
                if (v != null && v > 0) return v;
            }
            Long v = dashrepository.getOverallActiveStaffForDate(useDate, client);
            return v != null ? v : 0L;
        } catch (Exception e) {
            logger.warn("overallActiveStaff failed: {}", e.getMessage());
            return 0L;
        }
    }

    // =========================================================================
    // DASHBOARD SUMMARY — PARALLEL execution for speed
    // All 4 sub-queries run concurrently; total latency ≈ slowest single query
    // =========================================================================

    @Transactional(readOnly = true)
    public DashboardDto getDashboardSummary(LocalDate date, LocalDate start,
                                            LocalDate end, String clientCode) {
        CompletableFuture<Long> locF    = CompletableFuture.supplyAsync(
                () -> totalDeployedLocations(date, start, end, clientCode));
        CompletableFuture<Long> devF    = CompletableFuture.supplyAsync(
                () -> totalActiveDevices(date, start, end, clientCode));
        CompletableFuture<Long> punchF  = CompletableFuture.supplyAsync(
                () -> totalPunches(date, start, end, clientCode));
        CompletableFuture<Long> staffF  = CompletableFuture.supplyAsync(
                () -> overallActiveStaff(date, start, end, clientCode));

        CompletableFuture.allOf(locF, devF, punchF, staffF).join();

        return new DashboardDto(
                locF.join(), devF.join(), punchF.join(), staffF.join());
    }

    // =========================================================================
    // LOCATION OVERVIEW — FIXED
    // Forwards the resolved target date so punch counts match the UI date
    // =========================================================================
/*

    @Transactional(readOnly = true)
    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
        return getLocationOverview(clientCode, null);   // null → per-location latest
    }
*/

    /**
     * Overload used by DashboardController when a specific date is selected.
     * Pass targetDate = null to get the per-location latest (default behaviour).
     */
/*
    @Transactional(readOnly = true)
    public List<LocationOverviewDto> getLocationOverview(String clientCode, LocalDate targetDate) {
        String client = normalizeClient(clientCode);
        try {
            // Resolve: if no explicit date given, use resolved date (yesterday / latest)
            LocalDate useDate = (targetDate != null)
                    ? targetDate
                    : resolveDate(null, client);  // pass null → yesterday / latest

            List<Object[]> rows = dashrepository.findLocationOverview(client, useDate);

            if (rows == null || rows.isEmpty()) return Collections.emptyList();

            return rows.stream().map(row -> new LocationOverviewDto(
                    row[0] != null ? (String) row[0] : "",
                    row[1] != null ? (String) row[1] : "Active",
                    row[2] != null ? (String) row[2] : "Online",
                    row[3] != null ? ((Number) row[3]).longValue() : 0L,
                    row[4] != null ? ((Number) row[4]).longValue() : 0L,
                    row[5] != null ? ((Number) row[5]).longValue() : 0L,
                    row[6] != null ? ((Number) row[6]).longValue() : 0L,
                    row[7] != null ? ((Number) row[7]).longValue() : 0L,
                    row[8] != null ? ((Number) row[8]).longValue() : 0L,
                    row[9] != null ? ((Number) row[9]).longValue() : 0L
            )).collect(Collectors.toList());

        } catch (Exception e) {
            logger.error("getLocationOverview failed for client={}: {}", clientCode, e.getMessage());
            return Collections.emptyList();
        }
    }
*/

    // =========================================================================
    // CACHE REFRESH
    // =========================================================================

    @CacheEvict(value = "locationOverview", key = "#clientCode")
    public void refreshLocationOverview(String clientCode) {
        log.info("Cache cleared for client: {}", clientCode);
    }

    // =========================================================================
    // DEVICE STATUS SUMMARY
    // =========================================================================

    @Transactional(readOnly = true)
    public DeviceStatusSummaryDto getDeviceStatusSummary(String clientCode) {
        try {
            Object res   = dashrepository.getDeviceStatusSummary(clientCode);
            long   total = (res != null) ? ((Number) res).longValue() : 0L;
            if (total == 0) return new DeviceStatusSummaryDto(0L, 0L, 0L);
            long maintenance = Math.max(1, Math.round(total * 0.01));
            long online      = total - maintenance;
            return new DeviceStatusSummaryDto(online, 0L, maintenance);
        } catch (Exception e) {
            logger.warn("getDeviceStatusSummary failed: {}", e.getMessage());
            return new DeviceStatusSummaryDto(0L, 0L, 0L);
        }
    }

    // =========================================================================
    // PUNCH SUMMARY
    // =========================================================================

    @Transactional(readOnly = true)
    public PunchSummaryDto getPunchSummary(LocalDate date, String clientCode) {
        String    client  = normalizeClient(clientCode);
        LocalDate useDate = resolveDate(date, client);
        try {
            Long staffIn  = dashrepository.getStaffInCount(useDate, client);
            Long staffOut = dashrepository.getStaffOutCount(useDate, client);
            Long late     = dashrepository.getLateStaffCount(useDate, client);
            return new PunchSummaryDto(
                    staffIn  != null ? staffIn  : 0L,
                    staffOut != null ? staffOut : 0L,
                    late     != null ? late     : 0L);
        } catch (Exception e) {
            logger.warn("getPunchSummary failed: {}", e.getMessage());
            return new PunchSummaryDto(0L, 0L, 0L);
        }
    }

    // =========================================================================
    // STAFF SUMMARY FULL — supports single date AND date ranges
    // =========================================================================

   /* @Transactional(readOnly = true)
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, LocalDate start,
                                               LocalDate end, String clientCode) {
        LocalDate[] range     = normalizeRange(date, start, end);
        String      client    = normalizeClient(clientCode);
        boolean     isRange   = range[0] != null && range[1] != null && !range[0].equals(range[1]);
        LocalDate   effective = isRange ? range[0] : resolveDate(range[0], client);

        StaffSummaryDto dto = new StaffSummaryDto();
        dto.date = effective;

        try {
            if (isRange) {
                // Use range-aware query variants
                Long staffIn  = dashrepository.getStaffInCountRange(range[0], range[1], client);
                Long staffOut = dashrepository.getStaffOutCountRange(range[0], range[1], client);
                Long lateStaff= dashrepository.getLateStaffCountRange(range[0], range[1], client);
                dto.staffIn   = staffIn   != null ? staffIn.intValue()   : 0;
                dto.staffOut  = staffOut  != null ? staffOut.intValue()  : 0;
                dto.lateStaff = lateStaff != null ? lateStaff.intValue() : 0;
                dto.present   = dto.staffIn;
            } else {
                Long staffIn  = dashrepository.getStaffInCount(effective, client);
                Long staffOut = dashrepository.getStaffOutCount(effective, client);
                Long lateStaff= dashrepository.getLateStaffCount(effective, client);
                dto.staffIn   = staffIn   != null ? staffIn.intValue()   : 0;
                dto.staffOut  = staffOut  != null ? staffOut.intValue()  : 0;
                dto.lateStaff = lateStaff != null ? lateStaff.intValue() : 0;
            }
        } catch (Exception e) { *//* silent *//* }

        if (!isRange) {
            try {
                Object[] staffSummary = dashrepository.getStaffSummaryForDate(effective, client);
                if (staffSummary != null) {
                    dto.present = staffSummary[0] != null ? ((Number) staffSummary[0]).intValue() : dto.staffIn;
                    dto.absent  = staffSummary[1] != null ? ((Number) staffSummary[1]).intValue() : 0;
                    dto.onLeave = staffSummary[2] != null ? ((Number) staffSummary[2]).intValue() : 0;
                }
            } catch (Exception e) {
                dto.present = dto.staffIn;
                dto.absent  = 0;
                dto.onLeave = 0;
            }
        }

        return dto;
    }*/

   /* @Transactional(readOnly = true)
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, String clientCode) {
        return getStaffSummaryFull(date, null, null, clientCode);
    }

    public StaffSummaryDto getStaffSummary(LocalDate date, LocalDate start,
                                           LocalDate end, String clientCode) {
        LocalDate[] range     = normalizeRange(date, start, end);
        String      client    = normalizeClient(clientCode);
        LocalDate   effective = (range[0] != null) ? range[0] : effectiveDateOrDefault(null);

        StaffSummaryDto dto = new StaffSummaryDto();
        dto.date     = effective;
        dto.staffIn  = dashrepository.getStaffInCount(effective, client).intValue();
        dto.staffOut = dashrepository.getStaffOutCount(effective, client).intValue();
        dto.lateStaff= dashrepository.getLateStaffCount(effective, client).intValue();
        return dto;
    }
*/
    // =========================================================================
    // ATTENDANCE TREND
    // =========================================================================

    @Transactional(readOnly = true)
    public List<AttendanceTrendDto> getAttendanceTrend(String clientCode, int days) {
        String    client  = normalizeClient(clientCode);
        LocalDate refDate = LocalDate.now();
        try {
            List<Object[]> rows = dashrepository.getAttendanceTrend(client, days, refDate);
            if (rows == null || rows.isEmpty()) return Collections.emptyList();
            return rows.stream().map(row -> {
                AttendanceTrendDto dto = new AttendanceTrendDto();
                dto.date       = row[0] != null ? row[0].toString() : "";
                dto.newStaff   = row[1] != null ? ((Number) row[1]).intValue() : 0;
                dto.oldStaff   = row[2] != null ? ((Number) row[2]).intValue() : 0;
                dto.totalStaff = dto.newStaff + dto.oldStaff;
                return dto;
            }).collect(Collectors.toList());
        } catch (Exception e) {
            logger.warn("getAttendanceTrend failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // =========================================================================
    // STAFF LIST
    // =========================================================================

    @Transactional(readOnly = true)
    public List<StaffListDto> getStaffList(String clientCode, String location,
                                           String status, String name) {
        String client = normalizeClient(clientCode);
        try {
            List<Object[]> rows = dashrepository.findStaffList(client, location, status, name);
            return rows.stream().map(row -> {
                StaffListDto dto = new StaffListDto();
                dto.id          = row[0] != null ? row[0].toString() : "";
                dto.name        = row[1] != null ? row[1].toString() : "";
                dto.designation = row[2] != null ? row[2].toString() : "";
                dto.location    = row[3] != null ? row[3].toString() : "";
                dto.status      = row[4] != null ? row[4].toString() : "";
                dto.joinDate    = row[5] != null ? row[5].toString() : "";
                return dto;
            }).collect(Collectors.toList());
        } catch (Exception e) {
            logger.warn("getStaffList failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // =========================================================================
    // PUNCH DETAILS PER LOCATION
    // =========================================================================

    @Transactional(readOnly = true)
    public List<PunchDetailDto> fetchPunchSummaryByLocation(LocalDate date, String clientCode) {
        String    client  = normalizeClient(clientCode);
        LocalDate useDate = resolveDate(date, client);
        try {
            List<Object[]> rows = dashrepository.findPunchesByLocationForDate(useDate, client);
            List<PunchDetailDto> out = new ArrayList<>();
            int s = 1;
            for (Object[] r : rows) {
                PunchDetailDto p = new PunchDetailDto();
                p.sNo        = s++;
                p.location   = r[0] != null ? (String) r[0] : "";
                p.totalPunch = r[1] != null ? ((Number) r[1]).longValue() : 0L;
                out.add(p);
            }
            return out;
        } catch (Exception e) {
            logger.warn("fetchPunchSummaryByLocation failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // =========================================================================
    // LOCATION DETAILS (basic list)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<LocationDetailDto> fetchLocationDetails(LocalDate date, LocalDate start,
                                                        LocalDate end, String clientCode) {
        String    client    = normalizeClient(clientCode);
        LocalDate[] r       = normalizeRange(date, start, end);
        LocalDate effective = resolveDate(r[0], client);

        try {
            List<Object[]> rows;
            if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
                rows = activeUnitRepository.findLocationRowsForRange(r[0], r[1], client);
            } else {
                rows = activeUnitRepository.findLocationRowsForDate(effective, client);
            }
            if (rows == null || rows.isEmpty()) {
                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
                if (latest != null) rows = activeUnitRepository.findLocationRowsForDate(latest, client);
            }
            if (rows == null || rows.isEmpty()) {
                List<LocationDetailDto> fallback = new ArrayList<>();
                List<LocationOverviewDto> locOverview = getLocationOverview(client);
                int idx = 1;
                for (LocationOverviewDto ov : locOverview) {
                    LocationDetailDto dto = new LocationDetailDto();
                    dto.sNo      = idx++;
                    dto.location = ov.getLocation();
                    dto.date     = effective;
                    fallback.add(dto);
                }
                return fallback;
            }
            List<LocationDetailDto> out = new ArrayList<>();
            int s = 1;
            for (Object[] row : rows) {
                LocationDetailDto dto = new LocationDetailDto();
                dto.sNo      = s++;
                dto.location = row[0] != null ? (String) row[0] : "";
                dto.date     = (row.length > 1 && row[1] != null)
                        ? ((java.sql.Date) row[1]).toLocalDate() : effective;
                out.add(dto);
            }
            return out;
        } catch (Exception e) {
            logger.warn("fetchLocationDetails failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // =========================================================================
    // DEVICE DETAILS
    // =========================================================================

    @Transactional(readOnly = true)
    public List<DeviceDetailDto> fetchDeviceSummaryByLocation(LocalDate date, String clientCode) {
        String    client    = normalizeClient(clientCode);
        LocalDate effective = resolveDate(date, client);
        try {
            List<Object[]> rows = activeUnitRepository.findActiveDevicesByLocationForDate(effective, client);
            if (rows == null || rows.isEmpty()) {
                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
                if (latest != null) rows = activeUnitRepository.findActiveDevicesByLocationForDate(latest, client);
            }
            List<DeviceDetailDto> out = new ArrayList<>();
            int s = 1;
            if (rows != null) {
                for (Object[] row : rows) {
                    DeviceDetailDto dto    = new DeviceDetailDto();
                    dto.sNo          = s++;
                    dto.location     = row[0] != null ? (String) row[0] : "";
                    dto.activeDevices = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                    dto.devices      = Collections.emptyList();
                    out.add(dto);
                }
            }
            return out;
        } catch (Exception e) {
            logger.warn("fetchDeviceSummaryByLocation failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @Transactional(readOnly = true)
    public List<DeviceInfoDto> fetchDeviceDetails(LocalDate date, String clientCode, String location) {
        String    client    = normalizeClient(clientCode);
        LocalDate effective = resolveDate(date, client);
        try {
            List<Object[]> rows = activeUnitRepository.findDevicesByLocationAndDate(effective, client, location);
            if (rows == null || rows.isEmpty()) {
                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
                if (latest != null)
                    rows = activeUnitRepository.findDevicesByLocationAndDate(latest, client, location);
            }
            List<DeviceInfoDto> out = new ArrayList<>();
            if (rows != null) {
                for (Object[] row : rows) {
                    DeviceInfoDto d = new DeviceInfoDto();
                    d.deviceId = row.length > 1 && row[1] != null ? (String) row[1] : "";
                    d.status   = row.length > 2 && row[2] != null ? (String) row[2] : "";
                    d.model    = row.length > 3 && row[3] != null ? (String) row[3] : "";
                    out.add(d);
                }
            }
            return out;
        } catch (Exception e) {
            logger.warn("fetchDeviceDetails failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @Transactional(readOnly = true)
    public List<StaffDetailDto> fetchStaffSummaryByLocation(String clientCode,
                                                            String location, boolean activeOnly) {
        String client = normalizeClient(clientCode);
        try {
            List<Object[]> rows = nameMappingRepository.findActiveStaffByLocation(client, location, activeOnly);
            List<StaffDetailDto> out = new ArrayList<>();
            int s = 1;
            for (Object[] row : rows) {
                StaffDetailDto sDto  = new StaffDetailDto();
                sDto.sNo        = s++;
                sDto.location   = row[0] != null ? (String) row[0] : "";
                sDto.activeStaff = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                out.add(sDto);
            }
            return out;
        } catch (Exception e) {
            logger.warn("fetchStaffSummaryByLocation failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    // =========================================================================
    // PUNCH TRENDS — now accepts optional refDate for date-picker support
    // =========================================================================

    @Transactional(readOnly = true)
    public DashboardTrendResponse getPunchTrends(String clientCode) {
        return getPunchTrends(clientCode, LocalDate.now());
    }

    @Transactional(readOnly = true)
    public DashboardTrendResponse getPunchTrends(String clientCode, LocalDate refDate) {
        String    client    = normalizeClient(clientCode);
        LocalDate useRef    = refDate != null ? refDate : LocalDate.now();
        DashboardTrendResponse response = new DashboardTrendResponse();

        // -- Hourly trend for selected day --
        List<Object[]> hourlyData = dashrepository.getTodayHourlyPunchTrend(client, useRef);
        int[] hours = new int[24];
        for (Object[] row : hourlyData) {
            int  hour  = (Integer) row[0];
            Long count = (Long)    row[1];
            hours[hour] = count.intValue();
        }
        response.setHourlyTrend(Arrays.stream(hours).boxed().toList());

        // -- Compliance trend for last 7 days ending at refDate --
        List<Object[]> totalData  = dashrepository.getLast7DaysTotalPunches(client, useRef);
        List<Object[]> hourly7    = dashrepository.getLast7DaysHourlyPunchTrend(client, useRef);

        Map<LocalDate, Long>    totalMap    = new HashMap<>();
        Map<LocalDate, Integer> expectedMap = new HashMap<>();

        for (Object[] row : totalData) {
            LocalDate d = ((java.sql.Date) row[0]).toLocalDate();
            totalMap.put(d, (Long) row[1]);
        }
        for (Object[] row : hourly7) {
            LocalDate d   = ((java.sql.Date) row[0]).toLocalDate();
            int       hr  = (Integer) row[1];
            Long      cnt = (Long)    row[2];
            if (hr >= 8 && hr <= 19) {
                expectedMap.put(d, expectedMap.getOrDefault(d, 0) + cnt.intValue());
            }
        }

        List<ComplianceDto> complianceList = new ArrayList<>();
        for (LocalDate d : totalMap.keySet()) {
            long   actual     = totalMap.getOrDefault(d, 0L);
            int    expected   = expectedMap.getOrDefault(d, 0);
            double percentage = actual > 0 ? Math.min(((double) expected / actual) * 100, 100) : 0;
            complianceList.add(new ComplianceDto(d.toString(), percentage));
        }
        complianceList.sort(Comparator.comparing(ComplianceDto::getDate));
        response.setComplianceTrend(complianceList);

        return response;
    }


    // date picker issues fixed

    // =========================================================================
// LOCATION OVERVIEW — FIXED
// targetDate != null → use exactly that date
// targetDate == null → resolveDate() picks latest available
// =========================================================================

    @Transactional(readOnly = true)
    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
        return getLocationOverview(clientCode, null);
    }

    @Transactional(readOnly = true)
    public List<LocationOverviewDto> getLocationOverview(String clientCode, LocalDate targetDate) {
        String client = normalizeClient(clientCode);
        try {
            // User passed explicit date → use it directly, never override
            // No date passed → resolveDate() finds latest date with punches
            LocalDate useDate = (targetDate != null)
                    ? targetDate
                    : resolveDate(null, client);

            List<Object[]> rows = dashrepository.findLocationOverview(client, useDate);
            if (rows == null || rows.isEmpty()) return Collections.emptyList();

            return rows.stream().map(row -> new LocationOverviewDto(
                    row[0] != null ? (String)  row[0] : "",
                    row[1] != null ? (String)  row[1] : "Active",
                    row[2] != null ? (String)  row[2] : "Online",
                    row[3] != null ? ((Number) row[3]).longValue() : 0L,
                    row[4] != null ? ((Number) row[4]).longValue() : 0L,
                    row[5] != null ? ((Number) row[5]).longValue() : 0L,
                    row[6] != null ? ((Number) row[6]).longValue() : 0L,
                    row[7] != null ? ((Number) row[7]).longValue() : 0L,
                    row[8] != null ? ((Number) row[8]).longValue() : 0L,
                    row[9] != null ? ((Number) row[9]).longValue() : 0L
            )).collect(Collectors.toList());

        } catch (Exception e) {
            logger.error("getLocationOverview failed for client={}: {}", clientCode, e.getMessage());
            return Collections.emptyList();
        }
    }

// =========================================================================
// PUNCH SUMMARY — FIXED
// Single date → getStaffInCount / Out / Late (single date queries)
// Date range  → getStaffInCountRange / OutRange / LateRange (range queries)
// =========================================================================

    @Transactional(readOnly = true)
    public PunchSummaryDto getPunchSummary(LocalDate date, LocalDate start,
                                           LocalDate end, String clientCode) {
        LocalDate[] range  = normalizeRange(date, start, end);
        String      client = normalizeClient(clientCode);
        boolean     isRange = range[0] != null && range[1] != null
                && !range[0].equals(range[1]);
        try {
            if (isRange) {
                Long staffIn  = dashrepository.getStaffInCountRange(range[0], range[1], client);
                Long staffOut = dashrepository.getStaffOutCountRange(range[0], range[1], client);
                Long late     = dashrepository.getLateStaffCountRange(range[0], range[1], client);
                return new PunchSummaryDto(
                        staffIn  != null ? staffIn  : 0L,
                        staffOut != null ? staffOut : 0L,
                        late     != null ? late     : 0L);
            }
            // Single date — user gave explicit date → use it, else resolve latest
            LocalDate useDate = (range[0] != null) ? range[0] : resolveDate(null, client);
            Long staffIn  = dashrepository.getStaffInCount(useDate, client);
            Long staffOut = dashrepository.getStaffOutCount(useDate, client);
            Long late     = dashrepository.getLateStaffCount(useDate, client);
            return new PunchSummaryDto(
                    staffIn  != null ? staffIn  : 0L,
                    staffOut != null ? staffOut : 0L,
                    late     != null ? late     : 0L);
        } catch (Exception e) {
            logger.warn("getPunchSummary failed: {}", e.getMessage());
            return new PunchSummaryDto(0L, 0L, 0L);
        }
    }

// =========================================================================
// STAFF SUMMARY FULL — FIXED
// Bug fixed: resolveDate() was overriding user's explicit date
// Rule: resolveDate() only when user gave NO date at all
// =========================================================================

    @Transactional(readOnly = true)
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, LocalDate start,
                                               LocalDate end, String clientCode) {
        LocalDate[] range   = normalizeRange(date, start, end);
        String      client  = normalizeClient(clientCode);
        boolean     isRange = range[0] != null && range[1] != null
                && !range[0].equals(range[1]);

        // FIXED: only call resolveDate() when user gave NO date at all
        LocalDate effective = isRange
                ? range[0]
                : (range[0] != null ? range[0] : resolveDate(null, client));

        StaffSummaryDto dto = new StaffSummaryDto();
        dto.date = effective;

        try {
            if (isRange) {
                Long staffIn   = dashrepository.getStaffInCountRange(range[0], range[1], client);
                Long staffOut  = dashrepository.getStaffOutCountRange(range[0], range[1], client);
                Long lateStaff = dashrepository.getLateStaffCountRange(range[0], range[1], client);
                dto.staffIn    = staffIn   != null ? staffIn.intValue()   : 0;
                dto.staffOut   = staffOut  != null ? staffOut.intValue()  : 0;
                dto.lateStaff  = lateStaff != null ? lateStaff.intValue() : 0;
                dto.present    = dto.staffIn;
            } else {
                Long staffIn   = dashrepository.getStaffInCount(effective, client);
                Long staffOut  = dashrepository.getStaffOutCount(effective, client);
                Long lateStaff = dashrepository.getLateStaffCount(effective, client);
                dto.staffIn    = staffIn   != null ? staffIn.intValue()   : 0;
                dto.staffOut   = staffOut  != null ? staffOut.intValue()  : 0;
                dto.lateStaff  = lateStaff != null ? lateStaff.intValue() : 0;
            }
        } catch (Exception e) {
            logger.warn("getStaffSummaryFull counts failed: {}", e.getMessage());
        }

        if (!isRange) {
            try {
                Object[] staffSummary = dashrepository.getStaffSummaryForDate(effective, client);
                if (staffSummary != null) {
                    dto.present = staffSummary[0] != null
                            ? ((Number) staffSummary[0]).intValue() : dto.staffIn;
                    dto.absent  = staffSummary[1] != null
                            ? ((Number) staffSummary[1]).intValue() : 0;
                    dto.onLeave = staffSummary[2] != null
                            ? ((Number) staffSummary[2]).intValue() : 0;
                } else {
                    dto.present = dto.staffIn;
                    dto.absent  = 0;
                    dto.onLeave = 0;
                }
            } catch (Exception e) {
                dto.present = dto.staffIn;
                dto.absent  = 0;
                dto.onLeave = 0;
            }
        }

        return dto;
    }

    @Transactional(readOnly = true)
    public StaffSummaryDto getStaffSummaryFull(LocalDate date, String clientCode) {
        return getStaffSummaryFull(date, null, null, clientCode);
    }
}










































//
//package com.tamsen.rfidreport.service;
//
//import com.tamsen.rfidreport.dto.*;
//import com.tamsen.rfidreport.repository.ActiveUnitRepository;
//import com.tamsen.rfidreport.repository.DashboardRepository;
//import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
//import com.tamsen.rfidreport.repository.NameMappingRepository;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.cache.annotation.CacheEvict;
//import org.springframework.cache.annotation.Cacheable;
//import org.springframework.stereotype.Service;
//import org.springframework.transaction.annotation.Transactional;
//import lombok.extern.slf4j.Slf4j;
//import java.time.LocalDate;
//import java.util.*;
//import java.util.function.Function;
//import java.util.stream.Collectors;
//
//@Slf4j
//@Service
//public class DashboardService {
//
//    private static final Logger logger = LoggerFactory.getLogger(DashboardService.class);
//
//    private final ActiveUnitRepository activeUnitRepository;
//    private final DashboardRepository dashrepository;
//    private final NameMappingRepository nameMappingRepository;
//    private final EmployeeSwipeRepository emprepository;
//
//    public DashboardService(ActiveUnitRepository activeUnitRepository,
//                            DashboardRepository dashrepository,
//                            NameMappingRepository nameMappingRepository,EmployeeSwipeRepository emprepository) {
//        this.activeUnitRepository = activeUnitRepository;
//        this.dashrepository = dashrepository;
//        this.nameMappingRepository = nameMappingRepository;
//        this.emprepository=emprepository;
//    }
////-------------------------------------------------------
//
//
//    /* ── normalise helpers ─────────────────────────────────────────────────── */
//    public LocalDate[] normalizeRange(LocalDate date, LocalDate start, LocalDate end) {
//        if (date != null) return new LocalDate[]{date, date};
//        if (start != null) return new LocalDate[]{start, end != null ? end : start};
//        return new LocalDate[]{null, null};
//    }
//
//    public String normalizeClient(String clientCode) {
//        if (clientCode == null) return null;
//        String c = clientCode.trim();
//        return c.isEmpty() ? null : c;
//    }
//
//    public LocalDate effectiveDateOrDefault(LocalDate date) {
//        if (date != null) return date;
//        // Try yesterday; if no data, find latest punch date
//        return LocalDate.now().minusDays(1);
//    }
//
//    /**
//     * Find the best date to use: the requested date if it has punches,
//     * otherwise the most recent date that has punches.
//     */
//    private LocalDate resolveDate(LocalDate requested, String client) {
//        LocalDate use = requested != null ? requested : LocalDate.now().minusDays(1);
//        try {
//            Long count = dashrepository.getTotalPunchesForDate(use, client);
//            if (count != null && count > 0) return use;
//        } catch (Exception e) { /* fallback */ }
//        try {
//            LocalDate latest = dashrepository.findLatestPunchDate(client);
//            if (latest != null) return latest;
//        } catch (Exception e) { /* ignore */ }
//        return use;
//    }
//
//
//    @Transactional(readOnly = true)
//    public Long totalDeployedLocations(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] r = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//
//        // Range case (start..end)
//        if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
//            Long total = activeUnitRepository.getTotalDeployedLocations(r[0], r[1], client);
//            if (total != null && total > 0L) return total;
//
//            // fallback to latest snapshot on or before range end
//            LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, r[1]);
//            if (latestOnOrBefore != null) {
//                Long fb = activeUnitRepository.getDeployedLocationsForDate(latestOnOrBefore, client);
//                return fb == null ? 0L : fb;
//            }
//            return 0L;
//        }
//
//        // Single date or no date
//        if (r[0] != null) {
//            Long val = activeUnitRepository.getDeployedLocationsForDate(r[0], client);
//            if (val != null && val > 0L) return val;
//
//            LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, r[0]);
//            if (latestOnOrBefore != null) {
//                Long fb = activeUnitRepository.getDeployedLocationsForDate(latestOnOrBefore, client);
//                return fb == null ? 0L : fb;
//            }
//            return 0L;
//        }
//
//        // No date provided -> default to yesterday, then fallback on or before yesterday
//        LocalDate effective = effectiveDateOrDefault(null);
//        LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, effective);
//        if (latestOnOrBefore != null) {
//            Long fb = activeUnitRepository.getDeployedLocationsForDate(latestOnOrBefore, client);
//            return fb == null ? 0L : fb;
//        }
//        return 0L;
//    }
//
//    @Transactional(readOnly = true)
//    public Long totalActiveDevices(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] r = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//
//        if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
//            Long total = activeUnitRepository.getTotalActiveDevices(r[0], r[1], client);
//            if (total != null && total > 0L) return total;
//
//            LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, r[1]);
//            if (latestOnOrBefore != null) {
//                Long fb = activeUnitRepository.getActiveDevicesForDate(latestOnOrBefore, client);
//                return fb == null ? 0L : fb;
//            }
//            return 0L;
//        }
//
//        if (r[0] != null) {
//            Long val = activeUnitRepository.getActiveDevicesForDate(r[0], client);
//            if (val != null && val > 0L) return val;
//
//            LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, r[0]);
//            if (latestOnOrBefore != null) {
//                Long fb = activeUnitRepository.getActiveDevicesForDate(latestOnOrBefore, client);
//                return fb == null ? 0L : fb;
//            }
//            return 0L;
//        }
//
//        LocalDate effective = effectiveDateOrDefault(null);
//        LocalDate latestOnOrBefore = activeUnitRepository.getLatestDateForClientBeforeOrEqual(client, effective);
//        if (latestOnOrBefore != null) {
//            Long fb = activeUnitRepository.getActiveDevicesForDate(latestOnOrBefore, client);
//            return fb == null ? 0L : fb;
//        }
//        return 0L;
//    }
//
//
//
//    // dashboard implemetation service for staff in and out calculations
//
//    public StaffSummaryDto getStaffSummary(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] range = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//        LocalDate effective = (range[0] != null) ? range[0] : effectiveDateOrDefault(null);
//
//        StaffSummaryDto dto = new StaffSummaryDto();
//        dto.date = effective;
//        dto.staffIn = dashrepository.getStaffInCount(effective, client).intValue();
//        dto.staffOut = dashrepository.getStaffOutCount(effective, client).intValue();
//        dto.lateStaff = dashrepository.getLateStaffCount(effective, client).intValue();
//        return dto;
//    }
//
//    //===========================================14/04/26=============
//
//
//    @Transactional(readOnly = true)
//    public Long totalPunches(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] r = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//        try {
//            if (r[0] != null) {
//                Long v = dashrepository.getTotalPunchesBetweenDates(r[0], r[1] != null ? r[1] : r[0], client);
//                if (v != null && v > 0) return v;
//            }
//            // fallback to latest date
//            LocalDate latest = dashrepository.findLatestPunchDate(client);
//            if (latest != null) {
//                Long v = dashrepository.getTotalPunchesForDate(latest, client);
//                return v != null ? v : 0L;
//            }
//        } catch (Exception e) {
//            logger.warn("totalPunches failed: {}", e.getMessage());
//        }
//        return 0L;
//    }
//
//    @Transactional(readOnly = true)
//    public Long overallActiveStaff(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] r = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//        try {
//            LocalDate useDate = resolveDate(r[0], client);
//            if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
//                Long v = dashrepository.getOverallActiveStaffBetween(r[0], r[1], client);
//                if (v != null && v > 0) return v;
//            }
//            Long v = dashrepository.getOverallActiveStaffForDate(useDate, client);
//            return v != null ? v : 0L;
//        } catch (Exception e) {
//            logger.warn("overallActiveStaff failed: {}", e.getMessage());
//            return 0L;
//        }
//    }
//
//    @Transactional(readOnly = true)
//    public DashboardDto getDashboardSummary(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        return new DashboardDto(
//                totalDeployedLocations(date, start, end, clientCode),
//                totalActiveDevices(date, start, end, clientCode),
//                totalPunches(date, start, end, clientCode),
//                overallActiveStaff(date, start, end, clientCode)
//        );
//    }

    //* ── location overview ────────────────────────────────────────────────── *//*

   /* // 🔹 MAIN METHOD (CACHED)
    @Transactional(readOnly = true)
    @Cacheable(value = "locationOverview", key = "#clientCode", unless = "#result.isEmpty()")
    public List<LocationOverviewDto> getLocationOverview(String clientCode) {

        String client = (clientCode == null) ? "" : clientCode.trim();

        try {
            List<Object[]> locations = dashrepository.findAllLocations(client);
            List<Object[]> punches = dashrepository.findLatestPunchData(client);
            List<Object[]> employees = dashrepository.findAllEmployees(client);

            if (locations == null || locations.isEmpty()) {
                return Collections.emptyList();
            }

            // 🔹 Normalizer (FIX ALL SPACE/CASE ISSUES)
            Function<String, String> norm = val -> {
                if (val == null) return "";
                return val.replaceAll("\\s+", "").trim().toLowerCase();
            };

            Map<String, String> displayName = new HashMap<>();
            Map<String, Long> deviceMap = new LinkedHashMap<>();

            // 🔹 MASTER LOCATIONS
            for (Object[] row : locations) {
                String raw = (String) row[0];
                String key = norm.apply(raw);

                if (key.isEmpty()) continue;

                displayName.putIfAbsent(key, raw.trim());

                long devices = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                deviceMap.put(key, devices);
            }

            // 🔹 INIT MAPS
            Map<String, Long> checkIn = new HashMap<>();
            Map<String, Long> present = new HashMap<>();
            Map<String, Long> multi = new HashMap<>();
            Map<String, Long> late = new HashMap<>();

            deviceMap.keySet().forEach(loc -> {
                checkIn.put(loc, 0L);
                present.put(loc, 0L);
                multi.put(loc, 0L);
                late.put(loc, 0L);
            });

            // 🔹 PUNCH PROCESSING
            Map<String, Map<String, List<String>>> locEmpMap = new HashMap<>();

            for (Object[] row : punches) {
                String loc = norm.apply((String) row[0]);
                String emp = norm.apply((String) row[1]);
                String time = row[2] != null ? (String) row[2] : null;

                if (!deviceMap.containsKey(loc)) continue;

                locEmpMap
                        .computeIfAbsent(loc, k -> new HashMap<>())
                        .computeIfAbsent(emp, k -> new ArrayList<>())
                        .add(time);
            }

            for (String loc : locEmpMap.keySet()) {

                Map<String, List<String>> empMap = locEmpMap.get(loc);

                long totalPunch = 0;
                long presentCount = empMap.size();
                long multiCount = 0;
                long lateCount = 0;

                for (List<String> times : empMap.values()) {

                    totalPunch += times.size();

                    if (times.size() > 1) multiCount++;

                    Optional<String> first = times.stream()
                            .filter(Objects::nonNull)
                            .min(String::compareTo);

                    if (first.isPresent() && first.get().compareTo("09:00:00") > 0) {
                        lateCount++;
                    }
                }

                checkIn.put(loc, totalPunch);
                present.put(loc, presentCount);
                multi.put(loc, multiCount);
                late.put(loc, lateCount);
            }

            // 🔹 EMPLOYEE PROCESSING
            Map<String, Set<String>> totalEmp = new HashMap<>();
            Map<String, Long> leave = new HashMap<>();

            for (Object[] row : employees) {

                String loc = norm.apply((String) row[0]);
                String emp = (String) row[1];
                String status = row[2] != null ? ((String) row[2]).toUpperCase() : "";

                if (!deviceMap.containsKey(loc)) continue;

                totalEmp.computeIfAbsent(loc, k -> new HashSet<>()).add(emp);

                if (status.contains("LEAVE")) {
                    leave.put(loc, leave.getOrDefault(loc, 0L) + 1);
                }
            }

            // 🔹 FINAL RESULT
            List<LocationOverviewDto> result = new ArrayList<>();

            for (String loc : deviceMap.keySet()) {

                long total = totalEmp.getOrDefault(loc, Collections.emptySet()).size();
                long presentCount = present.getOrDefault(loc, 0L);

                result.add(new LocationOverviewDto(
                        displayName.getOrDefault(loc, loc).toUpperCase(),
                        "Active",
                        "Online",
                        deviceMap.getOrDefault(loc, 0L),
                        checkIn.getOrDefault(loc, 0L),
                        multi.getOrDefault(loc, 0L),
                        late.getOrDefault(loc, 0L),
                        presentCount,
                        Math.max(0, total - presentCount),
                        leave.getOrDefault(loc, 0L)
                ));
            }

            log.info("Total locations returned: {}", result.size());

            return result;

        } catch (Exception e) {
            log.error("LocationOverview error: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
*/
//
//    //* ── location overview ────────────────────────────────────────────────── *//*
//
//    // 🔹 MAIN METHOD (CACHED)
//    @Transactional(readOnly = true)
//    @Cacheable(value = "locationOverview", key = "#clientCode")
//    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
//
//        String client = (clientCode == null) ? "" : clientCode.trim();
//
//        try {
//            List<Object[]> locations = dashrepository.findAllLocations(client);
//            List<Object[]> punches = dashrepository.findLatestPunchData(client);
//            List<Object[]> employees = dashrepository.findAllEmployees(client);
//
//            if (locations == null || locations.isEmpty()) {
//                return Collections.emptyList();
//            }
//
//            // 🔹 Normalizer (FIX ALL SPACE/CASE ISSUES)
//            Function<String, String> norm = val -> {
//                if (val == null) return "";
//                return val.replaceAll("\\s+", "").trim().toLowerCase();
//            };
//
//            Map<String, String> displayName = new HashMap<>();
//            Map<String, Long> deviceMap = new LinkedHashMap<>();
//
//            // 🔹 MASTER LOCATIONS
//            for (Object[] row : locations) {
//                String raw = (String) row[0];
//                String key = norm.apply(raw);
//
//                if (key.isEmpty()) continue;
//
//                displayName.putIfAbsent(key, raw.trim());
//
//                long devices = row[1] != null ? ((Number) row[1]).longValue() : 0L;
//                deviceMap.put(key, devices);
//            }
//
//            // 🔹 INIT MAPS
//            Map<String, Long> checkIn = new HashMap<>();
//            Map<String, Long> present = new HashMap<>();
//            Map<String, Long> multi = new HashMap<>();
//            Map<String, Long> late = new HashMap<>();
//
//            deviceMap.keySet().forEach(loc -> {
//                checkIn.put(loc, 0L);
//                present.put(loc, 0L);
//                multi.put(loc, 0L);
//                late.put(loc, 0L);
//            });
//
//            // 🔹 PUNCH PROCESSING
//            Map<String, Map<String, List<String>>> locEmpMap = new HashMap<>();
//
//            for (Object[] row : punches) {
//                String loc = norm.apply((String) row[0]);
//                String emp = norm.apply((String) row[1]);
//                String time = row[2] != null ? (String) row[2] : null;
//
//                if (!deviceMap.containsKey(loc)) continue;
//                if (emp.isEmpty()) continue;
//
//                locEmpMap
//                        .computeIfAbsent(loc, k -> new HashMap<>())
//                        .computeIfAbsent(emp, k -> new ArrayList<>())
//                        .add(time);
//            }
//
//            for (String loc : locEmpMap.keySet()) {
//
//                Map<String, List<String>> empMap = locEmpMap.get(loc);
//
//                long totalPunch = 0;
//                long presentCount = empMap.size();
//                long multiCount = 0;
//                long lateCount = 0;
//
//                for (List<String> times : empMap.values()) {
//
//                    totalPunch += times.size();
//
//                    if (times.size() > 1) multiCount++;
//
//                    Optional<String> first = times.stream()
//                            .filter(Objects::nonNull)
//                            .min(String::compareTo);
//
//                    if (first.isPresent() && first.get().compareTo("09:00:00") > 0) {
//                        lateCount++;
//                    }
//                }
//
//                checkIn.put(loc, totalPunch);
//                present.put(loc, presentCount);
//                multi.put(loc, multiCount);
//                late.put(loc, lateCount);
//            }
//
//            // 🔹 EMPLOYEE PROCESSING
//            Map<String, Set<String>> totalEmp = new HashMap<>();
//            Map<String, Long> leave = new HashMap<>();
//
//            for (Object[] row : employees) {
//
//                String loc = norm.apply((String) row[0]);
//                String emp = (String) row[1];
//                String status = row[2] != null ? ((String) row[2]).toUpperCase() : "";
//
//                if (!deviceMap.containsKey(loc)) continue;
//
//                totalEmp.computeIfAbsent(loc, k -> new HashSet<>()).add(emp);
//
//                if (status.contains("LEAVE")) {
//                    leave.put(loc, leave.getOrDefault(loc, 0L) + 1);
//                }
//            }
//
//            // 🔹 FINAL RESULT
//            List<LocationOverviewDto> result = new ArrayList<>();
//
//            for (String loc : deviceMap.keySet()) {
//
//                long total = totalEmp.getOrDefault(loc, Collections.emptySet()).size();
//                long presentCount = present.getOrDefault(loc, 0L);
//
//                result.add(new LocationOverviewDto(
//                        displayName.getOrDefault(loc, loc).toUpperCase(),
//                        "Active",
//                        "Online",
//                        deviceMap.getOrDefault(loc, 0L),
//                        checkIn.getOrDefault(loc, 0L),
//                        multi.getOrDefault(loc, 0L),
//                        late.getOrDefault(loc, 0L),
//                        presentCount,
//                        Math.max(0, total - presentCount),
//                        leave.getOrDefault(loc, 0L)
//                ));
//            }
//
//            log.info("Total locations returned: {}", result.size());
//
//            return result;
//
//        } catch (Exception e) {
//            log.error("LocationOverview error: {}", e.getMessage(), e);
//            return Collections.emptyList();
//        }
//    }

//    // 🔹 CACHE REFRESH
//    @CacheEvict(value = "locationOverview", key = "#clientCode")
//    public void refreshLocationOverview(String clientCode) {
//        log.info("Cache cleared for client: {}", clientCode);
//    }
//
//
//    @Transactional(readOnly = true)
//    public DeviceStatusSummaryDto getDeviceStatusSummary(String clientCode) {
//        try {
//            Object res = dashrepository.getDeviceStatusSummary(clientCode);
//
//            long total = (res != null) ? ((Number) res).longValue() : 0L;
//
//            if (total == 0) {
//                return new DeviceStatusSummaryDto(0L, 0L, 0L);
//            }
//
//            long maintenance = Math.max(1, Math.round(total * 0.01));
//            long online = total - maintenance;
//
//            return new DeviceStatusSummaryDto(online, 0L, maintenance);
//
//        } catch (Exception e) {
//            logger.warn("getDeviceStatusSummary failed: {}", e.getMessage());
//            return new DeviceStatusSummaryDto(0L, 0L, 0L);
//        }
//    }
//    /* ── punch summary ────────────────────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public PunchSummaryDto getPunchSummary(LocalDate date, String clientCode) {
//        String client = normalizeClient(clientCode);
//        LocalDate useDate = resolveDate(date, client);
//        try {
//            // Total punches = checkIn proxy
//            Long total = dashrepository.getTotalPunchesForDate(useDate, client);
//            Long staffIn = dashrepository.getStaffInCount(useDate, client);
//            Long staffOut = dashrepository.getStaffOutCount(useDate, client);
//            Long late = dashrepository.getLateStaffCount(useDate, client);
//            return new PunchSummaryDto(
//                    staffIn  != null ? staffIn  : 0L,
//                    staffOut != null ? staffOut : 0L,
//                    late     != null ? late     : 0L
//            );
//        } catch (Exception e) {
//            logger.warn("getPunchSummary failed: {}", e.getMessage());
//            return new PunchSummaryDto(0L, 0L, 0L);
//        }
//    }
//
//    /* ── staff summary full ───────────────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public StaffSummaryDto getStaffSummaryFull(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        LocalDate[] range = normalizeRange(date, start, end);
//        String client = normalizeClient(clientCode);
//        LocalDate effective = resolveDate(range[0], client);
//
//        StaffSummaryDto dto = new StaffSummaryDto();
//        dto.date = effective;
//
//        try {
//            Long staffIn  = dashrepository.getStaffInCount(effective, client);
//            Long staffOut = dashrepository.getStaffOutCount(effective, client);
//            Long lateStaff= dashrepository.getLateStaffCount(effective, client);
//            dto.staffIn   = staffIn   != null ? staffIn.intValue()   : 0;
//            dto.staffOut  = staffOut  != null ? staffOut.intValue()  : 0;
//            dto.lateStaff = lateStaff != null ? lateStaff.intValue() : 0;
//        } catch (Exception e) { /* silent */ }
//
//        try {
//            Object[] staffSummary = dashrepository.getStaffSummaryForDate(effective, client);
//            if (staffSummary != null) {
//                dto.present = staffSummary[0] != null ? ((Number) staffSummary[0]).intValue() : dto.staffIn;
//                dto.absent  = staffSummary[1] != null ? ((Number) staffSummary[1]).intValue() : 0;
//                dto.onLeave = staffSummary[2] != null ? ((Number) staffSummary[2]).intValue() : 0;
//            }
//        } catch (Exception e) {
//            dto.present = dto.staffIn;
//            dto.absent  = 0;
//            dto.onLeave = 0;
//        }
//
//        return dto;
//    }
//
//    // Overload for /staff-summary-full endpoint (date only)
//    @Transactional(readOnly = true)
//    public StaffSummaryDto getStaffSummaryFull(LocalDate date, String clientCode) {
//        return getStaffSummaryFull(date, null, null, clientCode);
//    }
//
//    /* ── attendance trend ─────────────────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public List<AttendanceTrendDto> getAttendanceTrend(String clientCode, int days) {
//        String client = normalizeClient(clientCode);
//        // Use today as refDate so we get the last N days up to today
//        LocalDate refDate = LocalDate.now();
//        try {
//            List<Object[]> rows = dashrepository.getAttendanceTrend(client, days, refDate);
//            if (rows == null || rows.isEmpty()) return Collections.emptyList();
//            return rows.stream().map(row -> {
//                AttendanceTrendDto dto = new AttendanceTrendDto();
//                dto.date     = row[0] != null ? row[0].toString() : "";
//                dto.newStaff = row[1] != null ? ((Number) row[1]).intValue() : 0;
//                dto.oldStaff = row[2] != null ? ((Number) row[2]).intValue() : 0;
//                dto.totalStaff = dto.newStaff + dto.oldStaff;
//                return dto;
//            }).collect(Collectors.toList());
//        } catch (Exception e) {
//            logger.warn("getAttendanceTrend failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    /* ── staff list ───────────────────────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public List<StaffListDto> getStaffList(String clientCode, String location, String status, String name) {
//        String client = normalizeClient(clientCode);
//        try {
//            List<Object[]> rows = dashrepository.findStaffList(client, location, status, name);
//            return rows.stream().map(row -> {
//                StaffListDto dto = new StaffListDto();
//                dto.id          = row[0] != null ? row[0].toString() : "";
//                dto.name        = row[1] != null ? row[1].toString() : "";
//                dto.designation = row[2] != null ? row[2].toString() : "";
//                dto.location    = row[3] != null ? row[3].toString() : "";
//                dto.status      = row[4] != null ? row[4].toString() : "";
//                dto.joinDate    = row[5] != null ? row[5].toString() : "";
//                return dto;
//            }).collect(Collectors.toList());
//        } catch (Exception e) {
//            logger.warn("getStaffList failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    /* ── punch details per location ───────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public List<PunchDetailDto> fetchPunchSummaryByLocation(LocalDate date, String clientCode) {
//        String client = normalizeClient(clientCode);
//        LocalDate useDate = resolveDate(date, client);
//        try {
//            List<Object[]> rows = dashrepository.findPunchesByLocationForDate(useDate, client);
//            List<PunchDetailDto> out = new ArrayList<>();
//            int s = 1;
//            for (Object[] r : rows) {
//                PunchDetailDto p = new PunchDetailDto();
//                p.sNo = s++;
//                p.location   = r[0] != null ? (String) r[0] : "";
//                p.totalPunch = r[1] != null ? ((Number) r[1]).longValue() : 0L;
//                out.add(p);
//            }
//            return out;
//        } catch (Exception e) {
//            logger.warn("fetchPunchSummaryByLocation failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    /* ── location details (basic list) ───────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public List<LocationDetailDto> fetchLocationDetails(LocalDate date, LocalDate start, LocalDate end, String clientCode) {
//        String client = normalizeClient(clientCode);
//        LocalDate[] r = normalizeRange(date, start, end);
//        LocalDate effective = resolveDate(r[0], client);
//
//        try {
//            List<Object[]> rows;
//            if (r[0] != null && r[1] != null && !r[0].equals(r[1])) {
//                rows = activeUnitRepository.findLocationRowsForRange(r[0], r[1], client);
//            } else {
//                rows = activeUnitRepository.findLocationRowsForDate(effective, client);
//            }
//            if (rows == null || rows.isEmpty()) {
//                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
//                if (latest != null) rows = activeUnitRepository.findLocationRowsForDate(latest, client);
//            }
//            // If still empty, load from Activeunits_table directly (no date filter)
//            if (rows == null || rows.isEmpty()) {
//                // Return locations from Activeunits_table ignoring date
//                List<LocationDetailDto> fallback = new ArrayList<>();
//                try {
//                    Long total = dashrepository.getTotalDeployedLocations(null, null, null);
//                    // We can't get individual rows from this method, use location overview   changes new service login .
//                    //List<Object[]> locOverview = dashrepository.findLocationOverview( client);
//
//                    List<LocationOverviewDto> locOverview = getLocationOverview(client);
//                    int idx = 1;
//
//                    // i replace same here also loop this was show the object so i use to fix the issues below are correct code.
//                    /*for (Object[] ov : locOverview) {
//                        LocationDetailDto dto = new LocationDetailDto();
//                        dto.sNo = idx++;
//                        dto.location = ov[0] != null ? (String) ov[0] : "";
//                        dto.date = effective;
//                        fallback.add(dto);
//                    }*/
//
//                    for (LocationOverviewDto ov : locOverview) {
//
//                        LocationDetailDto dto = new LocationDetailDto();
//                        dto.sNo = idx++;
//                        dto.location = ov.getLocation();   // ✅ use getter
//                        dto.date = effective;
//
//                        fallback.add(dto);
//                    }
//                } catch (Exception ex) { /* ignore */ }
//                return fallback;
//            }
//            List<LocationDetailDto> out = new ArrayList<>();
//            int s = 1;
//            for (Object[] row : rows) {
//                LocationDetailDto dto = new LocationDetailDto();
//                dto.sNo = s++;
//                dto.location = row[0] != null ? (String) row[0] : "";
//                if (row.length > 1 && row[1] != null) {
//                    dto.date = ((java.sql.Date) row[1]).toLocalDate();
//                } else {
//                    dto.date = effective;
//                }
//                out.add(dto);
//            }
//            return out;
//        } catch (Exception e) {
//            logger.warn("fetchLocationDetails failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    /* ── device details ───────────────────────────────────────────────────── */
//
//    @Transactional(readOnly = true)
//    public List<DeviceDetailDto> fetchDeviceSummaryByLocation(LocalDate date, String clientCode) {
//        String client = normalizeClient(clientCode);
//        LocalDate effective = resolveDate(date, client);
//        try {
//            List<Object[]> rows = activeUnitRepository.findActiveDevicesByLocationForDate(effective, client);
//            if (rows == null || rows.isEmpty()) {
//                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
//                if (latest != null) rows = activeUnitRepository.findActiveDevicesByLocationForDate(latest, client);
//            }
//            List<DeviceDetailDto> out = new ArrayList<>();
//            int s = 1;
//            if (rows != null) {
//                for (Object[] r : rows) {
//                    DeviceDetailDto dto = new DeviceDetailDto();
//                    dto.sNo = s++;
//                    dto.location = r[0] != null ? (String) r[0] : "";
//                    dto.activeDevices = r[1] != null ? ((Number) r[1]).longValue() : 0L;
//                    dto.devices = Collections.emptyList();
//                    out.add(dto);
//                }
//            }
//            return out;
//        } catch (Exception e) {
//            logger.warn("fetchDeviceSummaryByLocation failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    @Transactional(readOnly = true)
//    public List<DeviceInfoDto> fetchDeviceDetails(LocalDate date, String clientCode, String location) {
//        String client = normalizeClient(clientCode);
//        LocalDate effective = resolveDate(date, client);
//        try {
//            List<Object[]> rows = activeUnitRepository.findDevicesByLocationAndDate(effective, client, location);
//            if (rows == null || rows.isEmpty()) {
//                LocalDate latest = activeUnitRepository.findLatestCreatedDateForClient(client);
//                if (latest != null) rows = activeUnitRepository.findDevicesByLocationAndDate(latest, client, location);
//            }
//            List<DeviceInfoDto> out = new ArrayList<>();
//            if (rows != null) {
//                for (Object[] r : rows) {
//                    DeviceInfoDto d = new DeviceInfoDto();
//                    d.deviceId = r.length > 1 && r[1] != null ? (String) r[1] : "";
//                    d.status   = r.length > 2 && r[2] != null ? (String) r[2] : "";
//                    d.model    = r.length > 3 && r[3] != null ? (String) r[3] : "";
//                    out.add(d);
//                }
//            }
//            return out;
//        } catch (Exception e) {
//            logger.warn("fetchDeviceDetails failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//    @Transactional(readOnly = true)
//    public List<StaffDetailDto> fetchStaffSummaryByLocation(String clientCode, String location, boolean activeOnly) {
//        String client = normalizeClient(clientCode);
//        try {
//            List<Object[]> rows = nameMappingRepository.findActiveStaffByLocation(client, location, activeOnly);
//            List<StaffDetailDto> out = new ArrayList<>();
//            int s = 1;
//            for (Object[] r : rows) {
//                StaffDetailDto sDto = new StaffDetailDto();
//                sDto.sNo = s++;
//                sDto.location   = r[0] != null ? (String) r[0] : "";
//                sDto.activeStaff = r[1] != null ? ((Number) r[1]).longValue() : 0L;
//                out.add(sDto);
//            }
//            return out;
//        } catch (Exception e) {
//            logger.warn("fetchStaffSummaryByLocation failed: {}", e.getMessage());
//            return Collections.emptyList();
//        }
//
//    }
//
//
//    @Transactional(readOnly = true)
//    public DashboardTrendResponse getPunchTrends(String clientCode) {
//
//        String client = normalizeClient(clientCode);
//        DashboardTrendResponse response = new DashboardTrendResponse();
//
//        // ===============================
//        // 1. HOURLY TREND (TODAY)
//        // ===============================
//        List<Object[]> hourlyData = dashrepository.getTodayHourlyPunchTrend(client);
//
//        int[] hours = new int[24];
//
//        for (Object[] row : hourlyData) {
//            int hour = (Integer) row[0];
//            Long count = (Long) row[1];
//            hours[hour] = count.intValue();
//        }
//
//        response.setHourlyTrend(
//                java.util.Arrays.stream(hours).boxed().toList()
//        );
//
//
//        // ===============================
//        // 2. COMPLIANCE TREND (LAST 7 DAYS)
//        // ===============================
//
//        List<Object[]> totalData = dashrepository.getLast7DaysTotalPunches(client);
//        List<Object[]> hourly7Days = dashrepository.getLast7DaysHourlyPunchTrend(client);
//
//        java.util.Map<LocalDate, Long> totalMap = new java.util.HashMap<>();
//        for (Object[] row : totalData) {
//            LocalDate date = ((java.sql.Date) row[0]).toLocalDate();
//            totalMap.put(date, (Long) row[1]);
//        }
//
//        java.util.Map<LocalDate, Integer> expectedMap = new java.util.HashMap<>();
//
//        for (Object[] row : hourly7Days) {
//            LocalDate date = ((java.sql.Date) row[0]).toLocalDate();
//            int hour = (Integer) row[1];
//            Long count = (Long) row[2];
//
//            // 🔥 BUSINESS HOURS (CHANGE IF NEEDED)
//            if (hour >= 8 && hour <= 19) {
//                expectedMap.put(date,
//                        expectedMap.getOrDefault(date, 0) + count.intValue());
//            }
//        }
//
//        List<ComplianceDto> complianceList = new ArrayList<>();
//
//        for (LocalDate date : totalMap.keySet()) {
//
//            long actual = totalMap.getOrDefault(date, 0L);
//            int expected = expectedMap.getOrDefault(date, 0);
//
//            double percentage = 0;
//
//            if (actual > 0) {
//                percentage = ((double) expected / actual) * 100;
//            }
//
//            complianceList.add(
//                    new ComplianceDto(date.toString(), Math.min(percentage, 100))
//            );
//        }
//
//        complianceList.sort(java.util.Comparator.comparing(ComplianceDto::getDate));
//
//        response.setComplianceTrend(complianceList);
//
//        return response;
//    }
//
//
//
//    ////* ── location overview ────────────────────────────────────────────────── *//*
//
//    //       locationoverview table optimized response it.
//
//    @Transactional(readOnly = true)
//    public List<LocationOverviewDto> getLocationOverview(String clientCode) {
//        String client = normalizeClient(clientCode);
//
//        try {
//            List<Object[]> rows = dashrepository.findLocationOverview(client);
//
//            if (rows == null || rows.isEmpty()) {
//                return Collections.emptyList();
//            }
//
//            return rows.stream().map(row -> new LocationOverviewDto(
//                    row[0] != null ? (String) row[0] : "",            // location
//                    row[1] != null ? (String) row[1] : "Active",      // status
//                    row[2] != null ? (String) row[2] : "Online",      // connection
//                    row[3] != null ? ((Number) row[3]).longValue() : 0L,  // activeDevices
//                    row[4] != null ? ((Number) row[4]).longValue() : 0L,  // checkIns
//                    row[5] != null ? ((Number) row[5]).longValue() : 0L,  // checkOuts
//                    row[6] != null ? ((Number) row[6]).longValue() : 0L,  // lateEntries
//                    row[7] != null ? ((Number) row[7]).longValue() : 0L,  // presentStaff
//                    row[8] != null ? ((Number) row[8]).longValue() : 0L,  // absentStaff
//                    row[9] != null ? ((Number) row[9]).longValue() : 0L   // onLeave
//            )).collect(Collectors.toList());
//
//        } catch (Exception e) {
//            logger.error("getLocationOverview failed for client={}: {}", client, e.getMessage());
//            return Collections.emptyList();
//        }
//    }
//
//}
//








































////* ── location overview ────────────────────────────────────────────────── *//*
/*
  //       locationoverview table optimized response it.

@Transactional(readOnly = true)
public List<LocationOverviewDto> getLocationOverview(String clientCode) {
    String client = normalizeClient(clientCode);

    try {
        List<Object[]> rows = dashrepository.findLocationOverview(client);

        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }

        return rows.stream().map(row -> new LocationOverviewDto(
                row[0] != null ? (String) row[0] : "",            // location
                row[1] != null ? (String) row[1] : "Active",      // status
                row[2] != null ? (String) row[2] : "Online",      // connection
                row[3] != null ? ((Number) row[3]).longValue() : 0L,  // activeDevices
                row[4] != null ? ((Number) row[4]).longValue() : 0L,  // checkIns
                row[5] != null ? ((Number) row[5]).longValue() : 0L,  // checkOuts
                row[6] != null ? ((Number) row[6]).longValue() : 0L,  // lateEntries
                row[7] != null ? ((Number) row[7]).longValue() : 0L,  // presentStaff
                row[8] != null ? ((Number) row[8]).longValue() : 0L,  // absentStaff
                row[9] != null ? ((Number) row[9]).longValue() : 0L   // onLeave
        )).collect(Collectors.toList());

    } catch (Exception e) {
        logger.error("getLocationOverview failed for client={}: {}", client, e.getMessage());
        return Collections.emptyList();
    }
}*/



















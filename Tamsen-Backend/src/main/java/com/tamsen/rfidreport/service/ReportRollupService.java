package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.ReportDailySummary;
import com.tamsen.rfidreport.repository.ReportDailySummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Builds (and rebuilds) the daily rollup rows for Summary/Tower/Employee
 * reports. Reuses the explicit-client SummaryService rollup entry point —
 * the SAME heavy computation your /summary endpoint already uses. This is
 * the ONLY place that computation runs; every controller read after this
 * just SELECTs the already-computed result from report_daily_summary.
 */
@Service
public class ReportRollupService {

    private static final Logger logger = LoggerFactory.getLogger(ReportRollupService.class);

    @Autowired private SummaryService summaryService;
    @Autowired private ReportDailySummaryRepository rollupRepo;

    @Transactional
    public void buildDailyRollup(String clientCode, String location, LocalDate reportDate) {
        if (clientCode == null || clientCode.isBlank() || "MASTER".equalsIgnoreCase(clientCode)
                || "All".equalsIgnoreCase(clientCode) || reportDate == null
                || location == null || location.isBlank() || "All".equalsIgnoreCase(location.trim())) {
            return;
        }

        List<EmployeeFloorSummary> summaries;
        try {
            summaries = summaryService.getSortedSummariesForClientDateAndLocation(clientCode, reportDate, location);
        } catch (Exception ex) {
            logger.error("Rollup build failed client={} loc={} date={}: {}",
                    clientCode, location, reportDate, ex.getMessage(), ex);
            return;
        }

        rollupRepo.deleteExisting(clientCode, location, reportDate);

        if (summaries == null || summaries.isEmpty()) {
            logger.debug("No summary data for client={} loc={} date={} — rollup left empty", clientCode, location, reportDate);
            return;
        }

        // ── FIX: dedupe by employeeId before saving — the source list can
        // contain the same employee twice (e.g. Main table has stray duplicate
        // header rows), which would violate the unique constraint and roll
        // back the entire location's rollup. ──
        java.util.Map<String, EmployeeFloorSummary> uniqueByEmp = new java.util.LinkedHashMap<>();
        for (EmployeeFloorSummary s : summaries) {
            if (s.getEmployeeId() == null || s.getEmployeeId().isBlank()) continue;
            uniqueByEmp.putIfAbsent(s.getEmployeeId(), s); // keep first occurrence
        }

        for (EmployeeFloorSummary s : uniqueByEmp.values()) {
            ReportDailySummary row = new ReportDailySummary();
            row.setClientCode(clientCode);
            row.setLocation(location);
            row.setReportDate(reportDate);
            row.setEmployeeId(s.getEmployeeId());
            row.setEmployeeName(s.getEmployeeName());
            row.setDesignation(s.getDesignation());

            Map<String, Long> towers = s.getTowerPunches();
            row.setTowerA(towers != null ? towers.getOrDefault("A", 0L) : 0L);
            row.setTowerB(towers != null ? towers.getOrDefault("B", 0L) : 0L);
            row.setTowerC(towers != null ? towers.getOrDefault("C", 0L) : 0L);
            row.setTowerD(towers != null ? towers.getOrDefault("D", 0L) : 0L);
            row.setTowerE(towers != null ? towers.getOrDefault("E", 0L) : 0L);

            row.setTotalPunch(s.getTotal());
            row.setExpectedPunch(s.getExpectedPunch());
            row.setMissingPunch(s.getMissingPunch());
            row.setRawCount(s.getRawCount());
            row.setComputedAt(LocalDateTime.now());

            rollupRepo.save(row);
        }

        logger.info("Rollup built: client={} loc={} date={} rows={} (source had {} rows, {} duplicates removed)",
                clientCode, location, reportDate, uniqueByEmp.size(), summaries.size(),
                summaries.size() - uniqueByEmp.size());
    }

    /**
     * Ensures rollup rows exist for every location × date combination in the requested scope.
     * Only builds where rows are genuinely missing — existing rollup rows are never recomputed.
     * Returns the number of rollup builds performed.
     */
    public int ensureRollupAvailable(String clientCode, List<String> locations,
                                      LocalDate fromDate, LocalDate toDate) {
        if (clientCode == null || clientCode.isBlank() || locations == null || locations.isEmpty()) {
            return 0;
        }
        int built = 0;
        for (String location : locations) {
            if (location == null || location.isBlank() || "All".equalsIgnoreCase(location)) continue;
            for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
                if (!rowsExist(clientCode, location, d)) {
                    try {
                        buildDailyRollup(clientCode, location, d);
                        built++;
                    } catch (Exception ex) {
                        logger.error("ensureRollup: failed client={} loc={} date={}: {}",
                                clientCode, location, d, ex.getMessage(), ex);
                    }
                }
            }
        }
        return built;
    }

    public boolean rowsExist(String clientCode, String location, LocalDate reportDate) {
        return rollupRepo.existsByClientCodeAndLocationAndReportDate(clientCode, location, reportDate);
    }

    public int cleanupOlderThan(int daysToKeep) {
        LocalDate cutoff = LocalDate.now().minusDays(daysToKeep);
        return rollupRepo.deleteOlderThan(cutoff);
    }
}
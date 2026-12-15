package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.model.ReportNonPunchDailySummary;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import com.tamsen.rfidreport.repository.ReportNonPunchDailySummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds daily rollup rows for the Non-Punching Report. Reuses
 * NameMappingRepository.getNonPunchingEmployees() (the same query the
 * live /nonpunching-summary endpoint already uses) plus
 * SummaryService.buildNonPunchingSummaries() to shape the rows, then
 * persists ONE row per employee-with-zero-punches into
 * report_nonpunch_daily_summary.
 */
@Service
public class NonPunchingRollupService {

    private static final Logger logger = LoggerFactory.getLogger(NonPunchingRollupService.class);

    @Autowired private NameMappingRepository nameMappingRepository;
    @Autowired private SummaryService summaryService;
    @Autowired private ReportNonPunchDailySummaryRepository rollupRepo;

    @Transactional
    public void buildDailyRollup(String clientCode, String location, LocalDate reportDate) {
        if (clientCode == null || clientCode.isBlank() || location == null || location.isBlank()) {
            return;
        }

        java.sql.Timestamp[] range = SummaryService.toDayTimestamps(reportDate);
        LocalDateTime start = range[0].toLocalDateTime();
        LocalDateTime end   = range[1].toLocalDateTime();

        List<Object[]> rawRows;
        try {
            rawRows = nameMappingRepository.getNonPunchingEmployees(start, end, location, clientCode);
        } catch (Exception ex) {
            logger.error("NonPunch rollup fetch failed client={} loc={} date={}: {}",
                    clientCode, location, reportDate, ex.getMessage(), ex);
            return;
        }

        rollupRepo.deleteExisting(clientCode, location, reportDate);

        if (rawRows == null || rawRows.isEmpty()) {
            logger.debug("No non-punching employees for client={} loc={} date={}", clientCode, location, reportDate);
            return;
        }

        List<EmployeeFloorSummary> summaries =
                summaryService.buildNonPunchingSummaries(rawRows, start, end, location, clientCode);

        if (summaries == null || summaries.isEmpty()) return;

        Set<String> seenKeys = new HashSet<>();
        for (EmployeeFloorSummary s : summaries) {
            String key = clientCode + "\u0000" + location + "\u0000" + s.getEmployeeId();
            if (!seenKeys.add(key)) {
                logger.warn("NonPunch rollup skipped duplicate employee client={} loc={} emp={} date={}",
                        clientCode, location, s.getEmployeeId(), reportDate);
                continue;
            }
            ReportNonPunchDailySummary row = new ReportNonPunchDailySummary();
            row.setClientCode(clientCode);
            row.setLocation(location);
            row.setReportDate(reportDate);
            row.setEmployeeId(s.getEmployeeId());
            row.setEmployeeName(s.getEmployeeName());
            row.setDesignation(s.getDesignation());
            row.setComputedAt(LocalDateTime.now());
            rollupRepo.save(row);
        }

        logger.info("NonPunch rollup built: client={} loc={} date={} rows={}",
                clientCode, location, reportDate, summaries.size());
    }

    public boolean rowsExist(String clientCode, String location, LocalDate reportDate) {
        return rollupRepo.existsByClientCodeAndLocationAndReportDate(clientCode, location, reportDate);
    }

    public int cleanupOlderThan(int daysToKeep) {
        return rollupRepo.deleteOlderThan(LocalDate.now().minusDays(daysToKeep));
    }
}
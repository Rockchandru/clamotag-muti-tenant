package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.model.ReportFoodDailySummary;
import com.tamsen.rfidreport.repository.ReportFoodDailySummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Builds daily rollup rows for the Staff Food Report. Reuses
 * SummaryService.getStaffFoodReport() — the same query the live
 * /stafffood endpoint already uses. Stores one row per employee
 * per day with breakfast/lunch/dinner Y/N flags.
 */
@Service
public class FoodReportRollupService {

    private static final Logger logger = LoggerFactory.getLogger(FoodReportRollupService.class);

    @Autowired private SummaryService summaryService;
    @Autowired private ReportFoodDailySummaryRepository rollupRepo;

    @Transactional
    public void buildDailyRollup(String clientCode, String location, LocalDate reportDate) {
        if (clientCode == null || clientCode.isBlank()) return;

        List<StaffFoodRow> rows;
        try {
            rows = summaryService.getStaffFoodReport(reportDate, location, clientCode);
        } catch (Exception ex) {
            logger.error("Food rollup build failed client={} loc={} date={}: {}",
                    clientCode, location, reportDate, ex.getMessage(), ex);
            return;
        }

        String locKey = (location == null || location.isBlank()) ? "All" : location;
        rollupRepo.deleteExisting(clientCode, locKey, reportDate);

        if (rows == null || rows.isEmpty()) {
            logger.debug("No food data for client={} loc={} date={}", clientCode, locKey, reportDate);
            return;
        }

        for (StaffFoodRow r : rows) {
            ReportFoodDailySummary row = new ReportFoodDailySummary();
            row.setClientCode(clientCode);
            row.setLocation(locKey);
            row.setReportDate(reportDate);
            row.setEmployeeId(r.getEmployeeNo());
            row.setEmployeeName(r.getName());
            row.setDesignation(r.getDesignation());
            row.setPlaceType(r.getPlaceType());
            row.setBreakfast(r.getBreakfast());
            row.setLunch(r.getLunch());
            row.setDinner(r.getDinner());
            row.setComputedAt(LocalDateTime.now());
            rollupRepo.save(row);
        }

        logger.info("Food rollup built: client={} loc={} date={} rows={}",
                clientCode, locKey, reportDate, rows.size());
    }

    public boolean rowsExist(String clientCode, String location, LocalDate reportDate) {
        return rollupRepo.existsByClientCodeAndLocationAndReportDate(clientCode, location, reportDate);
    }

    public int cleanupOlderThan(int daysToKeep) {
        return rollupRepo.deleteOlderThan(LocalDate.now().minusDays(daysToKeep));
    }
}
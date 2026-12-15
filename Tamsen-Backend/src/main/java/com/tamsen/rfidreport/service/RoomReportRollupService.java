package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.model.ReportRoomDailySummary;
import com.tamsen.rfidreport.repository.ReportRoomDailySummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds daily room-report rollups. Unlike Summary (one row per employee),
 * the raw room report can have MULTIPLE rows per employee+room per day
 * (one row per in/out punch pair). This service groups all those pair-rows
 * together per employee+room and stores ONE aggregated row per day —
 * SUMming minutes/actualPunch, taking MIN/MAX for first/last punch time.
 */
@Service
public class RoomReportRollupService {

    private static final Logger logger = LoggerFactory.getLogger(RoomReportRollupService.class);

    @Autowired private SummaryService summaryService;
    @Autowired private ReportRoomDailySummaryRepository rollupRepo;

    private static final int DEFAULT_SHIFT_HOURS = 12;
    private static final int DEFAULT_DAY_START = 6;
    private static final int DEFAULT_NIGHT_START = 20;

    @Transactional
    public void buildDailyRollup(String clientCode, String location, LocalDate reportDate) {
        if (clientCode == null || clientCode.isBlank() || location == null || location.isBlank()) {
            return;
        }

        List<RoomPunchSummary> rawRows;
        try {
            rawRows = summaryService.getRoomSummaryForEmployeeShiftAware(
                    null, reportDate, location, clientCode,
                    DEFAULT_SHIFT_HOURS, DEFAULT_DAY_START, DEFAULT_NIGHT_START);
        } catch (Exception ex) {
            logger.error("Room rollup build failed client={} loc={} date={}: {}",
                    clientCode, location, reportDate, ex.getMessage(), ex);
            return;
        }

        rollupRepo.deleteExisting(clientCode, location, reportDate);

        if (rawRows == null || rawRows.isEmpty()) {
            logger.debug("No room data for client={} loc={} date={} — rollup left empty", clientCode, location, reportDate);
            return;
        }

        // Group all pair-rows by employeeId||roomNo, skipping the TOTAL / EXPECTED (sum) marker rows
        Map<String, List<RoomPunchSummary>> grouped = new LinkedHashMap<>();
        for (RoomPunchSummary r : rawRows) {
            if (r == null) continue;
            String room = r.getRoomNo();
            if ("TOTAL".equals(room) || "EXPECTED (sum)".equals(room)) continue;
            String emp = r.getEmployeeNo();
            if (emp == null || emp.isBlank()) continue;

            String key = emp + "||" + room;
            grouped.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(r);
        }

        int savedCount = 0;
        for (Map.Entry<String, List<RoomPunchSummary>> entry : grouped.entrySet()) {
            List<RoomPunchSummary> pairs = entry.getValue();
            if (pairs.isEmpty()) continue;

            RoomPunchSummary first = pairs.get(0);

            long sumMinutes = 0L;
            long sumActual = 0L;
            long maxAllPunch = 0L;   // only one row in the group carries the real collapsed count
            long maxExpected = 0L;   // employee-level expected slots, same across the day's rows
            long maxInterval = 0L;
            LocalDateTime minFirst = null;
            LocalDateTime maxLast = null;

            for (RoomPunchSummary p : pairs) {
                sumMinutes += p.getTotalMinutes() == null ? 0L : p.getTotalMinutes();
                sumActual += p.getActualPunch();
             //   if (p.getAllPunch() > maxAllPunch) maxAllPunch = p.getAllPunch();
                if (p.getExpectedPunch() > maxExpected) maxExpected = p.getExpectedPunch();
                if (p.getIntervalMinutes() > maxInterval) maxInterval = p.getIntervalMinutes();

                if (p.getFirstPunchDevice() != null &&
                        (minFirst == null || p.getFirstPunchDevice().isBefore(minFirst))) {
                    minFirst = p.getFirstPunchDevice();
                }
                if (p.getLastPunchDevice() != null &&
                        (maxLast == null || p.getLastPunchDevice().isAfter(maxLast))) {
                    maxLast = p.getLastPunchDevice();
                }
            }

            ReportRoomDailySummary row = new ReportRoomDailySummary();
            row.setClientCode(clientCode);
            row.setLocation(location);
            row.setReportDate(reportDate);
            row.setEmployeeId(first.getEmployeeNo());
            row.setEmployeeName(first.getName());
            row.setDesignation(first.getDesignation());
            row.setRoomNo(first.getRoomNo());
            row.setFirstPunch(minFirst);
            row.setLastPunch(maxLast);
            row.setAllPunch(maxAllPunch);
            row.setActualPunch(sumActual);
            row.setTotalMinutes(sumMinutes);
            row.setExpectedPunch(maxExpected);
            row.setIntervalMinutes(maxInterval);
            row.setComputedAt(LocalDateTime.now());

            rollupRepo.save(row);
            savedCount++;
        }

        logger.info("Room rollup built: client={} loc={} date={} rows={}",
                clientCode, location, reportDate, savedCount);
    }

    public boolean rowsExist(String clientCode, String location, LocalDate reportDate) {
        return rollupRepo.existsByClientCodeAndLocationAndReportDate(clientCode, location, reportDate);
    }

    public int cleanupOlderThan(int daysToKeep) {
        LocalDate cutoff = LocalDate.now().minusDays(daysToKeep);
        return rollupRepo.deleteOlderThan(cutoff);
    }
}
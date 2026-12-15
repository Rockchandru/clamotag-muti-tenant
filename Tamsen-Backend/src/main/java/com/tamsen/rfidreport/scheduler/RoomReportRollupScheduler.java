package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.RoomReportRollupService;
import com.tamsen.rfidreport.service.SummaryService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

@Component
public class RoomReportRollupScheduler {

    @Value("${app.report-rollup.enabled:true}")
    private boolean schedulingEnabled;

    private static final Logger logger = LoggerFactory.getLogger(RoomReportRollupScheduler.class);

    @Value("${report.room.rollup.backfill-days:30}")
    private int backfillDays;

    @Value("${report.room.rollup.refresh-window-days:2}")
    private int refreshWindowDays;

    @Value("${report.room.rollup.backfill-delay-ms:150}")
    private long backfillDelayMs;

    @Value("${report.room.rollup.retention-days:120}")
    private int retentionDays;

    private final RoomReportRollupService rollupService;
    private final SummaryService          summaryService;
    private final JdbcTemplate            jdbcTemplate;

    public RoomReportRollupScheduler(RoomReportRollupService rollupService,
                                     SummaryService summaryService,
                                     JdbcTemplate jdbcTemplate) {
        this.rollupService = rollupService;
        this.summaryService = summaryService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Async
    @SchedulerLock(name = "roomRollup_onStartup", lockAtMostFor = "PT20M", lockAtLeastFor = "PT10S")
    public void onStartup() {
        if (!schedulingEnabled) return;
        LocalDate today = LocalDate.now();
        logger.info("Room rollup: building recent window at startup...");
        refreshWindow(today);
        logger.info("Room rollup: backfilling last {} days...", backfillDays);
        backfillHistory(today);
        logger.info("Room rollup: startup build complete.");
    }

    @Scheduled(cron = "0 */15 * * * ?")
    @Async
    @SchedulerLock(name = "roomRollup_refreshWindow", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void refreshWindowScheduled() {
        refreshWindow(LocalDate.now());
    }

    private void refreshWindow(LocalDate today) {
        List<String> clients = fetchAllClientCodes();
        for (int i = 0; i < Math.max(1, refreshWindowDays); i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                for (String location : safeLocations(clientCode)) {
                    safeBuild(clientCode, location, day);
                }
            }
        }
    }

    private void backfillHistory(LocalDate today) {
        List<String> clients = fetchAllClientCodes();
        for (int i = refreshWindowDays; i <= backfillDays; i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                for (String location : safeLocations(clientCode)) {
                    if (rollupService.rowsExist(clientCode, location, day)) continue;
                    safeBuild(clientCode, location, day);
                    sleepQuietly(backfillDelayMs);
                }
            }
        }
    }

    @Scheduled(cron = "0 40 1 * * ?")
    @Async
    @SchedulerLock(name = "roomRollup_cleanup", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void cleanupOldRollups() {
        int deleted = rollupService.cleanupOlderThan(retentionDays);
        logger.info("Room rollup cleanup removed {} rows", deleted);
    }

    private void safeBuild(String clientCode, String location, LocalDate date) {
        try {
            rollupService.buildDailyRollup(clientCode, location, date);
        } catch (Exception ex) {
            logger.warn("Room rollup failed client={} loc={} date={}: {}", clientCode, location, date, ex.getMessage());
        }
    }

    private List<String> safeLocations(String clientCode) {
        try {
            List<String> locs = summaryService.getLocationsForClient(clientCode);
            return locs == null ? Collections.emptyList() : locs;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

    private List<String> fetchAllClientCodes() {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT client_code FROM Client_Details WHERE client_code IS NOT NULL AND TRIM(client_code) != ''",
                    String.class);
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }
}

package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.ReportRollupService;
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

/**
 * ReportRollupScheduler — builds report_daily_summary in the background.
 *
 * Same shape as your existing CacheWarmupScheduler / DashboardDailyRollupScheduler:
 *  - Runs once at startup (background thread, does not delay app boot)
 *  - Runs every 15 min to catch late-arriving punches for "today"
 *  - Backfills history on startup, skipping days already built
 *  - Nightly cleanup keeps the table bounded (deletes rows past retention)
 */
@Component
public class ReportRollupScheduler {

    @Value("${app.report-rollup.enabled:true}")
    private boolean schedulingEnabled;

    private static final Logger logger = LoggerFactory.getLogger(ReportRollupScheduler.class);

    @Value("${report.rollup.backfill-days:30}")
    private int backfillDays;

    @Value("${report.rollup.refresh-window-days:2}")
    private int refreshWindowDays; // today + yesterday rebuilt unconditionally every tick

    @Value("${report.rollup.backfill-delay-ms:150}")
    private long backfillDelayMs;

    @Value("${report.rollup.retention-days:120}")
    private int retentionDays;

    private final ReportRollupService rollupService;
    private final SummaryService      summaryService;
    private final JdbcTemplate        jdbcTemplate;

    public ReportRollupScheduler(ReportRollupService rollupService,
                                 SummaryService summaryService,
                                 JdbcTemplate jdbcTemplate) {
        this.rollupService = rollupService;
        this.summaryService = summaryService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Async
    @SchedulerLock(name = "reportRollup_onStartup", lockAtMostFor = "PT20M", lockAtLeastFor = "PT10S")
    public void onStartup() {
        if (!schedulingEnabled) return;
        LocalDate today = LocalDate.now();
        long start = System.currentTimeMillis();
        logger.info("Report rollup: building recent window ({} days) at startup...", refreshWindowDays);
        refreshWindow(today);
        logger.info("Report rollup: backfilling last {} days (skipping already-built)...", backfillDays);
        int[] stats = backfillHistory(today);
        long elapsed = System.currentTimeMillis() - start;
        logger.info("Report rollup: startup complete — built={}, skipped={}, failed={}, elapsed={}ms",
                stats[0], stats[1], stats[2], elapsed);
    }

    @Scheduled(cron = "0 */15 * * * ?")
    @Async
    @SchedulerLock(name = "reportRollup_refreshWindow", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void refreshWindowScheduled() {
        LocalDate today = LocalDate.now();
        long start = System.currentTimeMillis();
        logger.debug("Report rollup: scheduled refresh window started");
        int[] stats = refreshWindow(today);
        long elapsed = System.currentTimeMillis() - start;
        logger.info("Report rollup: refresh window done — built={}, skipped={}, failed={}, elapsed={}ms",
                stats[0], stats[1], stats[2], elapsed);
    }

    private int[] refreshWindow(LocalDate today) {
        int built = 0, skipped = 0, failed = 0;
        List<String> clients = fetchAllClientCodes();
        for (int i = 0; i < Math.max(1, refreshWindowDays); i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                for (String location : safeLocations(clientCode)) {
                    boolean ok = safeBuild(clientCode, location, day, true);
                    if (ok) built++; else failed++;
                }
            }
        }
        return new int[]{built, skipped, failed};
    }

    private int[] backfillHistory(LocalDate today) {
        int built = 0, skipped = 0, failed = 0;
        List<String> clients = fetchAllClientCodes();
        for (int i = refreshWindowDays; i <= backfillDays; i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                for (String location : safeLocations(clientCode)) {
                    if (rollupService.rowsExist(clientCode, location, day)) {
                        skipped++;
                        continue;
                    }
                    boolean ok = safeBuild(clientCode, location, day, false);
                    if (ok) built++; else failed++;
                    sleepQuietly(backfillDelayMs);
                }
            }
        }
        return new int[]{built, skipped, failed};
    }

    @Scheduled(cron = "0 30 1 * * ?")
    @Async
    @SchedulerLock(name = "reportRollup_cleanup", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void cleanupOldRollups() {
        int deleted = rollupService.cleanupOlderThan(retentionDays);
        logger.info("Report rollup cleanup removed {} rows older than {} days", deleted, retentionDays);
    }

    private boolean safeBuild(String clientCode, String location, LocalDate date, boolean recentRefresh) {
        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                if (recentRefresh) {
                    var replacement = rollupService.buildScheduledDailyRollup(clientCode, location, date);
                    rollupService.completeScheduledDynamicRollup(replacement);
                } else {
                    rollupService.buildDailyRollup(clientCode, location, date);
                }
                return true;
            } catch (Exception ex) {
                if (attempt < maxAttempts) {
                    logger.warn("Rollup build attempt {}/{} failed client={} loc={} date={}: {}",
                            attempt, maxAttempts, clientCode, location, date, ex.getMessage());
                    sleepQuietly(500L);
                } else {
                    logger.error("Rollup build FAILED after {} attempts client={} loc={} date={}: {}",
                            maxAttempts, clientCode, location, date, ex.getMessage(), ex);
                }
            }
        }
        return false;
    }

    private List<String> safeLocations(String clientCode) {
        try {
            List<String> locs = summaryService.getLocationsForClient(clientCode);
            return locs == null ? Collections.emptyList() : locs;
        } catch (Exception ex) {
            logger.warn("Could not fetch locations for rollup client={}: {}", clientCode, ex.getMessage());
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
                    "SELECT client_code FROM Client_Details " +
                            "WHERE client_code IS NOT NULL AND TRIM(client_code) != ''",
                    String.class);
        } catch (Exception ex) {
            logger.error("Could not fetch client codes for rollup: {}", ex.getMessage());
            return Collections.emptyList();
        }
    }
}

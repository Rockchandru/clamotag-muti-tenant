package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.PerformanceRollupService;
import com.tamsen.rfidreport.service.SummaryService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * PerformanceRollupScheduler — materialises performance_daily (the Top / Low
 * Performing Staff and Role Compliance cards) in the background.
 *
 * Same shape as NonPunchingRollupScheduler / DashboardDailyRollupScheduler:
 * startup build of the recent window, a 15-min refresh of "today", a 30-day
 * startup backfill (skipping already-built days), and a nightly retention
 * cleanup. Every method is ShedLock-guarded so only one instance across a
 * cluster executes a given run.
 *
 * Gated like every other report rollup on `app.report-rollup.enabled`
 * (default true) — same shared flag as DashboardDailyRollupScheduler /
 * NonPunchingRollupScheduler / ReportRollupScheduler / RoomReportRollupScheduler /
 * FoodReportRollupScheduler. It is ON by default; nothing here touches the
 * existing dashboard behaviour or `Main` writes.
 *
 * Build unit is (client, date) with location=null — every active employee of
 * the client is computed in ONE pass and stored with its own location column,
 * which exactly matches PerformanceService.buildPerformanceList() semantics.
 */
@Component
public class PerformanceRollupScheduler {

    @Value("${app.report-rollup.enabled:true}")
    private boolean schedulingEnabled;

    private static final Logger logger = LoggerFactory.getLogger(PerformanceRollupScheduler.class);

    @Value("${performance.rollup.backfill-days:30}")
    private int backfillDays;

    @Value("${performance.rollup.refresh-window-days:2}")
    private int refreshWindowDays;

    @Value("${performance.rollup.backfill-delay-ms:150}")
    private long backfillDelayMs;

    @Value("${performance.rollup.retention-days:120}")
    private int retentionDays;

    private final PerformanceRollupService rollupService;
    private final SummaryService           summaryService;
    private final RollupClientCodeProvider clientCodeProvider;

    public PerformanceRollupScheduler(PerformanceRollupService rollupService,
                                      SummaryService summaryService,
                                      RollupClientCodeProvider clientCodeProvider) {
        this.rollupService = rollupService;
        this.summaryService = summaryService;
        this.clientCodeProvider = clientCodeProvider;
    }

    public boolean isEnabled() { return schedulingEnabled; }

    @EventListener(ApplicationReadyEvent.class)
    @Async
    @SchedulerLock(name = "performanceRollup_onStartup", lockAtMostFor = "PT20M", lockAtLeastFor = "PT10S")
    public void onStartup() {
        if (!schedulingEnabled) return;
        LocalDate today = LocalDate.now();
        logger.info("Performance rollup: building recent window at startup...");
        refreshWindow(today);
        logger.info("Performance rollup: backfilling last {} days...", backfillDays);
        backfillHistory(today);
        logger.info("Performance rollup: startup build complete.");
    }

    @Scheduled(cron = "0 */5 * * * *")
    @Async
    @SchedulerLock(name = "performanceRollup_refreshWindow", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void refreshWindowScheduled() {
        if (!schedulingEnabled) return;
        refreshWindow(LocalDate.now());
    }

    /** Rebuilds the last refresh-window-days unconditionally — catches late-arriving RFID punches. */
    private void refreshWindow(LocalDate today) {
        List<String> clients = clientCodeProvider.clientCodes();
        for (int i = 0; i < Math.max(1, refreshWindowDays); i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                safeBuild(clientCode, day);
            }
        }
    }

    /** Backfills history older than the refresh window, but only days that don't already have rows. */
    private void backfillHistory(LocalDate today) {
        List<String> clients = clientCodeProvider.clientCodes();
        for (int i = refreshWindowDays; i <= backfillDays; i++) {
            LocalDate day = today.minusDays(i);
            for (String clientCode : clients) {
                if (rollupService.dayExists(clientCode, day)) continue;
                safeBuild(clientCode, day);
                sleepQuietly(backfillDelayMs);
            }
        }
    }

    @Scheduled(cron = "0 45 1 * * ?")
    @Async
    @SchedulerLock(name = "performanceRollup_cleanup", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void cleanupOldRollups() {
        if (!schedulingEnabled) return;
        int deleted = rollupService.cleanupOlderThan(retentionDays);
        logger.info("Performance rollup cleanup removed {} rows", deleted);
    }

    private void safeBuild(String clientCode, LocalDate date) {
        try {
            rollupService.buildDailyRows(clientCode, date, null);
        } catch (Exception ex) {
            logger.warn("Performance rollup failed client={} date={}: {}", clientCode, date, ex.getMessage());
        }
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }
}
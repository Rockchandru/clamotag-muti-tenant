package com.tamsen.rfidreport.scheduler;
import com.tamsen.rfidreport.service.DashboardDailyRollupService;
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
 * DashboardDailyRollupScheduler
 *
 * Fixes applied from the production review:
 *
 *  - Multiple application instances (High): every @Scheduled method is
 *    wrapped in @SchedulerLock (ShedLock). If you run 2+ instances behind
 *    a load balancer, only ONE instance actually executes a given run at
 *    a time - the others skip it instead of doing duplicate work and
 *    hammering the DB simultaneously. Requires the shedlock dependency +
 *    a `shedlock` table + @EnableSchedulerLock on your main application
 *    class - see PRODUCTION-REVIEW.md for the exact setup.
 *
 *  - Late-arriving RFID data (High): refreshRecentWindow() now rebuilds
 *    the last `refresh-window-days` days (default 2 -> today AND
 *    yesterday), not just "today". A punch that syncs into Main a few
 *    hours after midnight is picked up on the next 5-minute tick instead
 *    of being permanently missed once a day is treated as "closed".
 *
 *  - Backfill rebuilding existing rows (Medium): the startup backfill now
 *    checks existsByClientCodeAndSummaryDate() first and skips days that
 *    are already built, so a routine restart doesn't recompute 30 days x
 *    N clients of history every single time.
 *
 *  - Startup DB load (Medium): the backfill loop sleeps briefly between
 *    each day/client it actually has to build, so a cold start (first
 *    deploy, or a brand-new client) spreads its load instead of firing
 *    everything at once.
 */
@Component
public class DashboardDailyRollupScheduler {

    @Value("${app.report-rollup.enabled:true}")
    private boolean schedulingEnabled;

    private static final Logger logger = LoggerFactory.getLogger(DashboardDailyRollupScheduler.class);

    @Value("${dashboard.rollup.backfill-days:30}")
    private int backfillDays;

    // how many recent days get unconditionally recomputed every 5 minutes,
    // to absorb late-arriving punches (not just "today")
    @Value("${dashboard.rollup.refresh-window-days:2}")
    private int refreshWindowDays;

    // small pause between builds during the (potentially large) startup
    // backfill, so it doesn't fire dozens of heavy queries at once
    @Value("${dashboard.rollup.backfill-delay-ms:150}")
    private long backfillDelayMs;

    private final DashboardDailyRollupService rollupService;
    private final RollupClientCodeProvider     clientCodeProvider;

    public DashboardDailyRollupScheduler(DashboardDailyRollupService rollupService,
                                         RollupClientCodeProvider clientCodeProvider) {
        this.rollupService = rollupService;
        this.clientCodeProvider = clientCodeProvider;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Async
    @SchedulerLock(name = "dashboardRollup_onStartup", lockAtMostFor = "PT15M", lockAtLeastFor = "PT10S")
    public void onStartup() {
        if (!schedulingEnabled) return;
        LocalDate today = LocalDate.now();
        List<String> clients = clientCodeProvider.clientCodes();

        logger.info("Dashboard rollup: building recent window ({} days) for {} client(s) + aggregate...",
                refreshWindowDays, clients.size());
        refreshWindow(today, clients);
        logger.info("Dashboard rollup: recent window build complete.");

        logger.info("Dashboard rollup: backfilling last {} days (skipping days already built)...", backfillDays);
        backfillHistory(today, clients);
        logger.info("Dashboard rollup: history backfill complete.");
    }

    @Scheduled(cron = "0 */5 * * * ?")
    @Async
    @SchedulerLock(name = "dashboardRollup_refreshWindow", lockAtMostFor = "PT4M", lockAtLeastFor = "PT30S")
    public void refreshWindowScheduled() {
        LocalDate today = LocalDate.now();
        List<String> clients = clientCodeProvider.clientCodes();
        logger.debug("Dashboard rollup: scheduled refresh window for {} client(s)", clients.size());
        refreshWindow(today, clients);
    }

    /** Rebuilds today AND the previous (refreshWindowDays - 1) days, unconditionally - this is what catches late RFID syncs. */
    private void refreshWindow(LocalDate today, List<String> clients) {
        for (int i = 0; i < Math.max(1, refreshWindowDays); i++) {
            LocalDate day = today.minusDays(i);
            safeBuild(null, day);
            for (String clientCode : clients) {
                safeBuild(clientCode, day);
            }
        }
    }

    /** Backfills history OLDER than the refresh window, but only days that don't already have a row. */
    private void backfillHistory(LocalDate today, List<String> clients) {
        for (int i = refreshWindowDays; i <= backfillDays; i++) {
            LocalDate day = today.minusDays(i);
            safeBuildIfMissing(null, day);
            for (String clientCode : clients) {
                safeBuildIfMissing(clientCode, day);
            }
        }
    }

    private void safeBuild(String clientCode, LocalDate date) {
        try {
            rollupService.buildDailyRow(clientCode, date);
        } catch (Exception ex) {
            logger.warn("Rollup build failed client={} date={}: {}", clientCode, date, ex.getMessage());
        }
    }

    private void safeBuildIfMissing(String clientCode, LocalDate date) {
        try {
            String key = clientCode == null ? "ALL" : clientCode;
            if (rollupService.rowExists(key, date)) {
                return; // already built - Medium fix: don't recompute existing history
            }
            rollupService.buildDailyRow(clientCode, date);
            sleepQuietly(backfillDelayMs); // spread out DB load - Medium fix
        } catch (Exception ex) {
            logger.warn("Backfill build failed client={} date={}: {}", clientCode, date, ex.getMessage());
        }
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

}

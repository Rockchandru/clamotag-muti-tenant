package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.CacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
 * CacheWarmupScheduler — FINAL VERSION
 *
 * KEY POINTS:
 *   1. No hardcoded client codes — fetches from Client_Details table
 *      (same table your JWT login uses).
 *   2. Warms BOTH dashboard and report caches via single CacheService.
 *   3. Runs at startup (background) + every 5 min (before TTL expires).
 *      So users NEVER wait for a cold cache.
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class CacheWarmupScheduler {

    private static final Logger logger = LoggerFactory.getLogger(CacheWarmupScheduler.class);

    private final CacheService  cacheService;
    private final JdbcTemplate  jdbcTemplate;

    public CacheWarmupScheduler(CacheService cacheService,
                                JdbcTemplate jdbcTemplate) {
        this.cacheService = cacheService;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ── Warm once at startup (background thread — does not delay app boot) ────

    @EventListener(ApplicationReadyEvent.class)
    @Async
    public void warmOnStartup() {
        logger.info("Cache warmup starting (post-startup)...");
        warmAll();
        logger.info("Cache warmup complete.");
    }

    // ── Warm every 5 minutes (TTL is 5 min — runs BEFORE expiry) ─────────────

    @Scheduled(cron = "0 */5 * * * ?")
    @Async
    public void warmOnSchedule() {
        logger.debug("Scheduled cache warmup triggered");
        warmAll();
    }


    // ── Internal ──────────────────────────────────────────────────────────────
    private void warmAll() {

        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);

        LocalDate last7Days = today.minusDays(7);

        LocalDate firstDayOfMonth =
                today.withDayOfMonth(1);

        LocalDate previousMonthStart =
                today.minusMonths(1).withDayOfMonth(1);

        LocalDate previousMonthEnd =
                today.withDayOfMonth(1).minusDays(1);

        LocalDate last30Days =
                today.minusDays(30);

        // Fetch all client codes dynamically
        List<String> clients = fetchAllClientCodes();

        logger.info("Warming caches for {} client(s)", clients.size());

        // ── Aggregate (super-admin) warmup ──────────────────────────────
        try {

            logger.info(
                    "Warming aggregate cache filters [today, yesterday, last7Days, thisMonth, lastMonth, last30Days]"
            );

            warmCommonFilters(
                    null,
                    today,
                    yesterday,
                    last7Days,
                    firstDayOfMonth,
                    previousMonthStart,
                    previousMonthEnd,
                    last30Days
            );

            logger.info("Aggregate cache warmup completed successfully");

        } catch (Exception ex) {

            logger.warn(
                    "Aggregate cache warmup failed: {}",
                    ex.getMessage()
            );
        }

        // ── Client-specific warmup ─────────────────────────────────────
        for (String clientCode : clients) {

            try {

                logger.info(
                        "Warming cache filters for client={} [today, yesterday, last7Days, thisMonth, lastMonth, last30Days]",
                        clientCode
                );

                warmCommonFilters(
                        clientCode,
                        today,
                        yesterday,
                        last7Days,
                        firstDayOfMonth,
                        previousMonthStart,
                        previousMonthEnd,
                        last30Days
                );

                logger.info(
                        "Cache warmup completed successfully for client={}",
                        clientCode
                );

            } catch (Exception ex) {

                logger.warn(
                        "Warmup failed for client={}: {}",
                        clientCode,
                        ex.getMessage()
                );
            }
        }
    }
/*
    private void warmAll() {
        LocalDate yesterday = LocalDate.now().minusDays(1);

        // Fetch all client codes dynamically — no hardcoding
        List<String> clients = fetchAllClientCodes();
        logger.info("Warming caches for {} client(s)", clients.size());

        // null = super-admin aggregate view (no client filter)
        warmForClient(null, yesterday);

        for (String clientCode : clients) {
            try {
                warmForClient(clientCode, yesterday);
            } catch (Exception ex) {
                logger.warn("Warmup failed for client={}: {}", clientCode, ex.getMessage());
            }
        }
    }*/

    private void warmRange(
            String clientCode,
            LocalDate start,
            LocalDate end) {

        try {
            cacheService.getDashboardSummary(
                    end,
                    start,
                    end,
                    clientCode);
        } catch (Exception ex) {
            logger.warn("dashboard range warm fail client={}: {}",
                    clientCode,
                    ex.getMessage());
        }

        try {
            cacheService.getAttendanceTrend(clientCode, 30);
        } catch (Exception ex) {
            logger.warn("attendanceTrend warm fail client={}: {}",
                    clientCode,
                    ex.getMessage());
        }
    }

    private void warmCommonFilters(
            String clientCode,
            LocalDate today,
            LocalDate yesterday,
            LocalDate last7Days,
            LocalDate firstDayOfMonth,
            LocalDate previousMonthStart,
            LocalDate previousMonthEnd,
            LocalDate last30Days) {

        // Today
        warmForClient(clientCode, today);

        // Yesterday
        warmForClient(clientCode, yesterday);

        // Last 7 Days
        warmRange(clientCode, last7Days, today);

        // This Month
        warmRange(clientCode, firstDayOfMonth, today);

        // Last Month
        warmRange(clientCode,
                previousMonthStart,
                previousMonthEnd);

        // Last 30 Days
        warmRange(clientCode,
                last30Days,
                today);
    }
    private void warmForClient(String clientCode, LocalDate date) {
        logger.debug("Warming client={} date={}", clientCode, date);

        // ── Dashboard caches ──────────────────────────────────────────────────
        try { cacheService.getDashboardSummary(date, null, null, clientCode); }
        catch (Exception ex) { logger.warn("dashboardSummary warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.getLocationOverview(clientCode); }
        catch (Exception ex) { logger.warn("locationOverview warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.getStaffSummaryFull(date, clientCode); }
        catch (Exception ex) { logger.warn("staffSummary warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.getPunchSummary(date, clientCode); }
        catch (Exception ex) { logger.warn("punchSummary warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.getAttendanceTrend(clientCode, 30); }
        catch (Exception ex) { logger.warn("attendanceTrend warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.getDeviceStatusSummary(clientCode); }
        catch (Exception ex) { logger.warn("deviceSummary warm fail client={}: {}", clientCode, ex.getMessage()); }

        try { cacheService.fetchPunchSummaryByLocation(date, clientCode); }
        catch (Exception ex) { logger.warn("punchByLocation warm fail client={}: {}", clientCode, ex.getMessage()); }

        // ── Report caches ─────────────────────────────────────────────────────
        // Staff food is a direct delegate — warm it here
        try { cacheService.getStaffFoodData(clientCode, date, null); }
        catch (Exception ex) { logger.warn("staffFood warm fail client={}: {}", clientCode, ex.getMessage()); }

        // summary/tower/room/nonpunching use Supplier pattern — those are warmed
        // on first real user request (cannot pre-build without knowing location+tower).
        // They will be warm from the SECOND request onwards.
    }

    /**
     * Fetch all client codes from Client_Details.
     * Same table used by your JWT login — no hardcoding needed anywhere.
     */
    private List<String> fetchAllClientCodes() {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT client_code FROM Client_Details " +
                            "WHERE client_code IS NOT NULL AND TRIM(client_code) != ''",
                    String.class
            );
        } catch (Exception ex) {
            logger.error("Could not fetch client codes for warmup: {}", ex.getMessage());
            return Collections.emptyList();
        }
    }
}
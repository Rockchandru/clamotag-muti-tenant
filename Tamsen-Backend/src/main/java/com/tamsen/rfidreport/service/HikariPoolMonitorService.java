package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.dto.PoolSnapshot;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * HikariPoolMonitorService
 *
 * Monitors HikariCP connection pool usage and determines when alert thresholds
 * are breached. This class is purely observational — it does NOT modify any
 * existing datasource, email, or scheduler configuration.
 *
 * Design decisions:
 *  - Alert cooldown prevents duplicate/spam email alerts.
 *  - All pool stats are exposed via typed snapshot object (PoolSnapshot).
 *  - Fail-safe: if HikariCP is not available, monitoring degrades gracefully.
 */
@Service
public class HikariPoolMonitorService {

    private static final Logger logger = LoggerFactory.getLogger(HikariPoolMonitorService.class);

    /**
     * Pool usage % above which an alert is fired. Configurable via properties.
     */
    @Value("${hikari.monitor.alert.threshold-percent:80}")
    private double alertThresholdPercent;

    /**
     * Minimum minutes between successive alert emails for the same condition.
     * Prevents inbox flooding when the pool stays saturated for a long period.
     */
    @Value("${hikari.monitor.alert.cooldown-minutes:30}")
    private long alertCooldownMinutes;

    private final DataSource dataSource;

    /**
     * Guards against sending duplicate alerts within the cooldown window.
     */
    private final AtomicBoolean alertInCooldown = new AtomicBoolean(false);

    /**
     * Timestamp of the last fired alert — used to lift the cooldown.
     */
    private final AtomicReference<Instant> lastAlertTime = new AtomicReference<>(Instant.EPOCH);

    public HikariPoolMonitorService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // ──────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────

    /**
     * Capture a point-in-time snapshot of the HikariCP pool metrics.
     *
     * @return Optional with snapshot data, or empty if pool is not accessible.
     */
    public Optional<PoolSnapshot> captureSnapshot() {
        HikariPoolMXBean poolMXBean = resolvePoolMXBean();
        if (poolMXBean == null) {
            logger.warn("⚠️ HikariCP MXBean not available — pool monitoring skipped this cycle");
            return Optional.empty();
        }

        int active = poolMXBean.getActiveConnections();
        int idle = poolMXBean.getIdleConnections();
        int total = poolMXBean.getTotalConnections();
        int waiting = poolMXBean.getThreadsAwaitingConnection();
        int maxSize = resolveMaxPoolSize();

        double usagePct = (maxSize > 0) ? (active * 100.0 / maxSize) : 0.0;

        PoolSnapshot snapshot = new PoolSnapshot(active, idle, total, waiting, maxSize, usagePct);

       /* logger.info("📊 HikariCP pool — active={} idle={} total={} waiting={} max={} usage={:.1f}%",
                active, idle, total, waiting, maxSize, usagePct);
*/


        logger.info("📊 HikariCP pool — active={} idle={} total={} waiting={} max={} usage={}%",
                active, idle, total, waiting, maxSize, String.format("%.1f", usagePct));


        return Optional.of(snapshot);
    }

    /**
     * Returns true when the pool usage in the given snapshot exceeds the
     * configured threshold AND the alert is not currently in its cooldown window.
     */
    public boolean shouldAlert(PoolSnapshot snapshot) {
        if (snapshot.getUsagePercent() < alertThresholdPercent) {
            // Usage is healthy — reset cooldown so next spike fires immediately.
            alertInCooldown.set(false);
            return false;
        }

        // Usage is above threshold. Check cooldown.
        if (alertInCooldown.get()) {
            Instant cooldownExpiry = lastAlertTime.get().plus(alertCooldownMinutes, ChronoUnit.MINUTES);
            if (Instant.now().isBefore(cooldownExpiry)) {
                logger.debug("🔕 Alert suppressed — cooldown active until {}", cooldownExpiry);
                return false;
            }
            // Cooldown expired — allow a new alert.
            alertInCooldown.set(false);
        }

        return true;
    }

    /**
     * Records that an alert was sent so the cooldown timer restarts.
     * Call this immediately after dispatching an alert.
     */
    public void recordAlertSent() {
        lastAlertTime.set(Instant.now());
        alertInCooldown.set(true);
        logger.info("🔔 Alert recorded — next alert suppressed for {} minutes", alertCooldownMinutes);
    }

    /**
     * Expose configured threshold for use in alert messages.
     */
    public double getAlertThresholdPercent() {
        return alertThresholdPercent;
    }

    /**
     * Resets the alert cooldown so the next threshold breach fires immediately.
     * Intended for use by the REST controller during Postman/integration testing.
     */
    public void resetCooldown() {
        alertInCooldown.set(false);
        lastAlertTime.set(Instant.EPOCH);
        logger.info("🔄 Alert cooldown reset manually");
    }

    // ──────────────────────────────────────────────────────────────
    // Internal helpers
    // ──────────────────────────────────────────────────────────────

    private HikariPoolMXBean resolvePoolMXBean() {
        try {
            if (dataSource instanceof HikariDataSource hikariDs) {
                return hikariDs.getHikariPoolMXBean();
            }
            // Unwrap if wrapped (e.g., by Spring proxy)
            HikariDataSource unwrapped = dataSource.unwrap(HikariDataSource.class);
            return unwrapped.getHikariPoolMXBean();
        } catch (Exception e) {
            logger.warn("⚠️ Unable to resolve HikariCP MXBean: {}", e.getMessage());
            return null;
        }
    }

    private int resolveMaxPoolSize() {
        try {
            if (dataSource instanceof HikariDataSource hikariDs) {
                return hikariDs.getMaximumPoolSize();
            }
            HikariDataSource unwrapped = dataSource.unwrap(HikariDataSource.class);
            return unwrapped.getMaximumPoolSize();
        } catch (Exception e) {
            logger.warn("⚠️ Unable to resolve maximum pool size: {}", e.getMessage());
            return 10; // safe default matching common Spring Boot default
        }
    }

}
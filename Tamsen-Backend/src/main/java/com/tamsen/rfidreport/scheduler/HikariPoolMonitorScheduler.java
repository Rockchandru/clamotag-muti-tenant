package com.tamsen.rfidreport.scheduler;
import com.tamsen.rfidreport.dto.PoolSnapshot;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.HikariPoolMonitorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * HikariPoolMonitorScheduler
 *
 * Runs on a fixed schedule, checks HikariCP pool utilisation, and fires a
 * DB-alert email to the fixed admin address when usage exceeds the threshold.
 *
 * Key design constraints respected:
 *  ✔ Does NOT touch EmailScheduler, Emailservices internals, or any existing scheduler.
 *  ✔ Alert goes to a FIXED admin address (hikari.monitor.admin.email) — completely
 *    separate from the location-based TO/CC recipient management used for PDF reports.
 *  ✔ Injects Emailservices by constructor — no field injection.
 *  ✔ Uses a dedicated cron expression independent of the report scheduler.
 *  ✔ Cooldown is delegated to HikariPoolMonitorService to prevent alert spam.
 *  ✔ Alert emails carry NO PDF attachments (empty map).
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class HikariPoolMonitorScheduler {

    private static final Logger logger = LoggerFactory.getLogger(HikariPoolMonitorScheduler.class);

    private final HikariPoolMonitorService monitorService;
    private final PoolAlertEmailBuilder alertEmailBuilder;
    private final Emailservices emailService;

    /**
     * Fixed admin email address for DB connection-pool alerts.
     * This is SEPARATE from the location TO/CC recipient files used for PDF reports.
     * Default: chandru2003c@gmail.com — override in application.properties if needed.
     *
     *   hikari.monitor.admin.email=chandru2003c@gmail.com
     */
    @Value("${hikari.monitor.admin.email:chandru2003c@gmail.com}")
    private String adminEmail;

    public HikariPoolMonitorScheduler(HikariPoolMonitorService monitorService,
                                      PoolAlertEmailBuilder alertEmailBuilder,
                                      Emailservices emailService) {
        this.monitorService    = monitorService;
        this.alertEmailBuilder = alertEmailBuilder;
        this.emailService      = emailService;
    }

    // ──────────────────────────────────────────────────────────────
    // Scheduled check
    // ──────────────────────────────────────────────────────────────

    /**
     * Default: every 5 minutes.  Override with hikari.monitor.cron in application.properties.
     *
     * Example override (every 2 minutes for staging):
     *   hikari.monitor.cron=0 *\/2 * * * ?
     */
    @Scheduled(cron = "${hikari.monitor.cron:0 */5 * * * ?}")
    public void checkPoolUsage() {
        logger.debug("🔍 HikariCP pool monitor check started");

        Optional<PoolSnapshot> snapshotOpt = monitorService.captureSnapshot();
        if (snapshotOpt.isEmpty()) {
            // Monitor service already logged a warning; nothing else to do.
            return;
        }

        PoolSnapshot snapshot = snapshotOpt.get();

        if (!monitorService.shouldAlert(snapshot)) {
            // Either usage is healthy, or we are within cooldown — nothing to do.
            return;
        }

        // Threshold exceeded and cooldown has cleared — fire the alert.
        logger.warn("🚨 Connection pool usage {:.1f}% exceeds threshold {:.1f}%. Sending alert email.",
                snapshot.getUsagePercent(), monitorService.getAlertThresholdPercent());

        dispatchAlertEmail(snapshot);
    }

    // ──────────────────────────────────────────────────────────────
    // Alert dispatch
    // ──────────────────────────────────────────────────────────────

    private void dispatchAlertEmail(PoolSnapshot snapshot) {
        // Validate the fixed admin address at dispatch time (catches misconfiguration early).
        if (!emailService.isValidEmail(adminEmail)) {
            logger.error("❌ Pool alert skipped — admin email is invalid: '{}'", adminEmail);
            return;
        }

        String subject = alertEmailBuilder.buildSubject(snapshot);
        String body    = alertEmailBuilder.buildBody(snapshot, monitorService.getAlertThresholdPercent());

        // Single fixed recipient — no connection to the location TO/CC recipient files.
        List<String> to = List.of(adminEmail);

        try {
            emailService.sendWithAttachments(
                    to,                              // TO: fixed admin only
                    List.of(),                       // CC: none — this is an internal alert
                    subject,
                    body,
                    java.util.Collections.emptyMap() // no PDF attachments
            );

            // Record AFTER successful send so cooldown only starts on actual delivery.
            monitorService.recordAlertSent();
            logger.info("✅ Pool alert email dispatched to admin: {}", adminEmail);

        } catch (Exception e) {
            // Never propagate — a failed alert must not crash the monitor scheduler.
            logger.error("❌ Failed to send pool alert email to {}: {}", adminEmail, e.getMessage(), e);
        }
    }
}
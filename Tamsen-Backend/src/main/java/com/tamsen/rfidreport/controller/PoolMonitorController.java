package com.tamsen.rfidreport.controller;



import com.tamsen.rfidreport.dto.PoolSnapshot;
import com.tamsen.rfidreport.scheduler.PoolAlertEmailBuilder;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.HikariPoolMonitorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * PoolMonitorController
 *
 * REST API to inspect and test the HikariCP connection-pool monitor.
 * All endpoints are under /api/monitor/pool
 *
 * Endpoints:
 *  GET  /api/monitor/pool/status          → current pool snapshot + health verdict
 *  GET  /api/monitor/pool/snapshot        → raw pool numbers only
 *  POST /api/monitor/pool/trigger-alert   → manually fire a test alert email
 *  GET  /api/monitor/pool/alert-status    → cooldown state and threshold config
 *  POST /api/monitor/pool/reset-cooldown  → reset cooldown for testing purposes
 *
 * Does NOT modify any existing controller, scheduler, or email service.
 */
@RestController
@RequestMapping("/api/monitor/pool")
public class PoolMonitorController {

    private static final Logger logger = LoggerFactory.getLogger(PoolMonitorController.class);

    private static final DateTimeFormatter IST =
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss z")
                    .withZone(ZoneId.of("Asia/Kolkata"));

    private final HikariPoolMonitorService monitorService;
    private final PoolAlertEmailBuilder alertEmailBuilder;
    private final Emailservices emailService;

    @Value("${hikari.monitor.alert.threshold-percent:80}")
    private double thresholdPercent;

    @Value("${hikari.monitor.alert.cooldown-minutes:30}")
    private long cooldownMinutes;

    @Value("${hikari.monitor.admin.email:info@tamsen.in}")
    private String adminEmail;

    @Value("${hikari.monitor.cron:0 */5 * * * ?}")
    private String monitorCron;

    public PoolMonitorController(HikariPoolMonitorService monitorService,
                                 PoolAlertEmailBuilder alertEmailBuilder,
                                 Emailservices emailService) {
        this.monitorService    = monitorService;
        this.alertEmailBuilder = alertEmailBuilder;
        this.emailService      = emailService;
    }

    // ─────────────────────────────────────────────────────────────
    // GET /api/monitor/pool/status
    // Full pool health status with human-readable verdict
    // ─────────────────────────────────────────────────────────────

    /**
     * Returns the current pool snapshot along with a health verdict.
     *
     * Postman: GET http://localhost:8888/api/monitor/pool/status
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getPoolStatus() {
        Optional<PoolSnapshot> opt = monitorService.captureSnapshot();

        if (opt.isEmpty()) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("status",    "ERROR");
            err.put("message",   "HikariCP MXBean not available — pool metrics unavailable");
            err.put("timestamp", IST.format(Instant.now()));
            return ResponseEntity.status(503).body(err);
        }

        PoolSnapshot snap = opt.get();
        String verdict = resolveVerdict(snap.getUsagePercent());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status",                verdict);
        body.put("usagePercent",          round(snap.getUsagePercent()));
        body.put("activeConnections",     snap.getActiveConnections());
        body.put("idleConnections",       snap.getIdleConnections());
        body.put("totalConnections",      snap.getTotalConnections());
        body.put("threadsAwaitingConn",   snap.getThreadsAwaitingConnection());
        body.put("maxPoolSize",           snap.getMaxPoolSize());
        body.put("alertThresholdPercent", thresholdPercent);
        body.put("alertWouldFire",        monitorService.shouldAlert(snap));
        body.put("capturedAt",            IST.format(snap.getCapturedAt()));
        body.put("message",               buildMessage(snap));

        logger.info("📊 Pool status API called — usage={}% verdict={}", round(snap.getUsagePercent()), verdict);
        return ResponseEntity.ok(body);
    }

    // ─────────────────────────────────────────────────────────────
    // GET /api/monitor/pool/snapshot
    // Raw numbers only — lightweight for polling
    // ─────────────────────────────────────────────────────────────

    /**
     * Returns raw pool counters only. Lightweight — use for polling dashboards.
     *
     * Postman: GET http://localhost:8888/api/monitor/pool/snapshot
     */
    @GetMapping("/snapshot")
    public ResponseEntity<Map<String, Object>> getSnapshot() {
        Optional<PoolSnapshot> opt = monitorService.captureSnapshot();

        if (opt.isEmpty()) {
            return ResponseEntity.status(503)
                    .body(Map.of("error", "Pool MXBean unavailable"));
        }

        PoolSnapshot snap = opt.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("active",      snap.getActiveConnections());
        body.put("idle",        snap.getIdleConnections());
        body.put("total",       snap.getTotalConnections());
        body.put("waiting",     snap.getThreadsAwaitingConnection());
        body.put("max",         snap.getMaxPoolSize());
        body.put("usagePct",    round(snap.getUsagePercent()));
        body.put("capturedAt",  IST.format(snap.getCapturedAt()));
        return ResponseEntity.ok(body);
    }

    // ─────────────────────────────────────────────────────────────
    // GET /api/monitor/pool/alert-status
    // Shows threshold config and cooldown state
    // ─────────────────────────────────────────────────────────────

    /**
     * Shows current alert configuration and whether the cooldown is active.
     *
     * Postman: GET http://localhost:8888/api/monitor/pool/alert-status
     */
    @GetMapping("/alert-status")
    public ResponseEntity<Map<String, Object>> getAlertStatus() {
        Optional<PoolSnapshot> opt = monitorService.captureSnapshot();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("adminAlertEmail",       adminEmail);
        body.put("thresholdPercent",      thresholdPercent);
        body.put("cooldownMinutes",       cooldownMinutes);
        body.put("monitorCron",           monitorCron);

        if (opt.isPresent()) {
            PoolSnapshot snap = opt.get();
            body.put("currentUsagePct",   round(snap.getUsagePercent()));
            body.put("thresholdBreached", snap.getUsagePercent() >= thresholdPercent);
            body.put("alertWouldFire",    monitorService.shouldAlert(snap));
        } else {
            body.put("currentUsagePct",   "unavailable");
            body.put("thresholdBreached", false);
            body.put("alertWouldFire",    false);
        }

        body.put("timestamp", IST.format(Instant.now()));
        return ResponseEntity.ok(body);
    }

    // ─────────────────────────────────────────────────────────────
    // POST /api/monitor/pool/trigger-alert
    // Manually fire a test alert email — for Postman verification
    // ─────────────────────────────────────────────────────────────

    /**
     * Sends a test alert email to the admin immediately, bypassing the cooldown.
     * Use this from Postman to verify the email pipeline works end-to-end.
     *
     * Postman: POST http://localhost:8888/api/monitor/pool/trigger-alert
     * Body: none required. Optional query param: ?force=true (default: false)
     *
     * force=false → only sends if pool usage is actually above threshold
     * force=true  → always sends a test alert regardless of pool state
     */
    @PostMapping("/trigger-alert")
    public ResponseEntity<Map<String, Object>> triggerAlert(
            @RequestParam(value = "force", defaultValue = "false") boolean force) {

        logger.info("📨 Manual alert trigger called — force={}", force);

        Optional<PoolSnapshot> opt = monitorService.captureSnapshot();
        PoolSnapshot snap;

        if (opt.isEmpty()) {
            // Build a synthetic snapshot for the test email when MXBean is unavailable
            snap = new PoolSnapshot(0, 0, 0, 0, 10, 0.0);
            logger.warn("⚠️ MXBean unavailable — using synthetic snapshot for test alert");
        } else {
            snap = opt.get();
        }

        // If not forcing, only send when threshold is actually breached
        if (!force && snap.getUsagePercent() < thresholdPercent) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sent",        false);
            body.put("reason",      "Pool usage " + round(snap.getUsagePercent()) +
                    "% is below threshold " + thresholdPercent +
                    "%. Use ?force=true to send anyway.");
            body.put("usagePct",    round(snap.getUsagePercent()));
            body.put("threshold",   thresholdPercent);
            body.put("timestamp",   IST.format(Instant.now()));
            return ResponseEntity.ok(body);
        }

        // Validate admin email before attempting send
        if (!emailService.isValidEmail(adminEmail)) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("sent",    false);
            err.put("reason",  "Admin email is invalid: " + adminEmail);
            err.put("timestamp", IST.format(Instant.now()));
            return ResponseEntity.badRequest().body(err);
        }

        String subject = force
                ? "🧪 [TEST] " + alertEmailBuilder.buildSubject(snap)
                : alertEmailBuilder.buildSubject(snap);
        String htmlBody = alertEmailBuilder.buildBody(snap, thresholdPercent);

        try {
            emailService.sendWithAttachments(
                    List.of(adminEmail),
                    List.of(),
                    subject,
                    htmlBody,
                    Collections.emptyMap()
            );

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sent",        true);
            body.put("to",          adminEmail);
            body.put("subject",     subject);
            body.put("forced",      force);
            body.put("usagePct",    round(snap.getUsagePercent()));
            body.put("timestamp",   IST.format(Instant.now()));
            body.put("message",     "Alert email dispatched successfully. Check " + adminEmail);

            logger.info("✅ Manual alert email sent to {}", adminEmail);
            return ResponseEntity.ok(body);

        } catch (Exception e) {
            logger.error("❌ Manual alert send failed: {}", e.getMessage(), e);
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("sent",      false);
            err.put("error",     e.getMessage());
            err.put("timestamp", IST.format(Instant.now()));
            return ResponseEntity.status(500).body(err);
        }
    }

    // ─────────────────────────────────────────────────────────────
    // POST /api/monitor/pool/reset-cooldown
    // Resets cooldown so you can re-trigger alerts during testing
    // ─────────────────────────────────────────────────────────────

    /**
     * Resets the alert cooldown timer. Useful during Postman testing so you can
     * fire multiple test alerts without waiting 30 minutes between each.
     *
     * Postman: POST http://localhost:8888/api/monitor/pool/reset-cooldown
     */
    @PostMapping("/reset-cooldown")
    public ResponseEntity<Map<String, Object>> resetCooldown() {
        monitorService.resetCooldown();
        logger.info("🔄 Alert cooldown manually reset via API");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success",   true);
        body.put("message",   "Cooldown reset. Next alert will fire immediately if threshold is breached.");
        body.put("timestamp", IST.format(Instant.now()));
        return ResponseEntity.ok(body);
    }

    // ─────────────────────────────────────────────────────────────
    // Private helpers
    // ─────────────────────────────────────────────────────────────

    private String resolveVerdict(double usagePct) {
        if (usagePct >= 90) return "CRITICAL";
        if (usagePct >= thresholdPercent) return "WARNING";
        if (usagePct >= 50) return "MODERATE";
        return "HEALTHY";
    }

    private String buildMessage(PoolSnapshot snap) {
        double pct = snap.getUsagePercent();
        if (pct >= 90)
            return "CRITICAL: Pool nearly exhausted. Immediate action required.";
        if (pct >= thresholdPercent)
            return "WARNING: Pool usage above " + (int) thresholdPercent + "%. Alert email will fire.";
        if (snap.getThreadsAwaitingConnection() > 0)
            return "Threads are waiting for connections — consider increasing pool size.";
        return "Pool is healthy. No action required.";
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
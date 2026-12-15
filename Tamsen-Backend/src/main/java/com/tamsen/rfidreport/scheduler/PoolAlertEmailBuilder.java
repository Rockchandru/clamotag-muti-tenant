package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.dto.PoolSnapshot;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * PoolAlertEmailBuilder
 *
 * Builds the subject line and HTML body for connection-pool alert emails.
 * Kept separate from the monitor service so styling / content can evolve
 * independently of monitoring logic.
 *
 * No dependencies on Emailservices — the scheduler injects and calls both.
 */
@Component
public class PoolAlertEmailBuilder {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss z");

    /** Subject line for the alert email. */
    public String buildSubject(PoolSnapshot snapshot) {
        return String.format(
                "⚠️ DB Connection Pool Alert — %.0f%% Usage Detected | Tamsen RFID",
                snapshot.getUsagePercent());
    }

    /** HTML body for the alert email. */
    public String buildBody(PoolSnapshot snapshot, double thresholdPct) {
        String capturedAt = ZonedDateTime
                .ofInstant(snapshot.getCapturedAt(), ZoneId.of("Asia/Kolkata"))
                .format(FORMATTER);

        String usageColor = snapshot.getUsagePercent() >= 90 ? "#c0392b" : "#e67e22";

        return "<html><body style='font-family:Arial,sans-serif;color:#222;line-height:1.6;'>"

                + "<h2 style='color:" + usageColor + ";margin-bottom:4px;'>"
                + "⚠️ Database Connection Pool Usage Alert"
                + "</h2>"

                + "<p>The HikariCP connection pool has exceeded the configured threshold of "
                + "<strong>" + (int) thresholdPct + "%</strong> utilisation. "
                + "Immediate attention may be required to prevent connection exhaustion.</p>"

                + "<table style='border-collapse:collapse;width:100%;max-width:520px;"
                +        "margin:16px 0;font-size:14px;'>"
                + "<thead>"
                + "<tr style='background:#2c3e50;color:#fff;'>"
                + "<th style='padding:8px 12px;text-align:left;'>Metric</th>"
                + "<th style='padding:8px 12px;text-align:right;'>Value</th>"
                + "</tr>"
                + "</thead>"
                + "<tbody>"
                + row("Active Connections",  String.valueOf(snapshot.getActiveConnections()),  usageColor)
                + row("Idle Connections",    String.valueOf(snapshot.getIdleConnections()),    null)
                + row("Total Connections",   String.valueOf(snapshot.getTotalConnections()),   null)
                + row("Threads Waiting",     String.valueOf(snapshot.getThreadsAwaitingConnection()), null)
                + row("Max Pool Size",       String.valueOf(snapshot.getMaxPoolSize()),        null)
                + row("Pool Usage %",
                String.format("%.1f%%", snapshot.getUsagePercent()),
                usageColor)
                + row("Captured At (IST)",   capturedAt, null)
                + "</tbody>"
                + "</table>"

                + "<p><strong>Recommended actions:</strong></p>"
                + "<ul style='margin:0 0 12px 18px;padding:0;'>"
                + "<li>Check for long-running queries or unclosed connections via DB slow-query log.</li>"
                + "<li>Review application logs for connection-leak warnings (HikariCP leakDetectionThreshold).</li>"
                + "<li>Consider increasing <code>spring.datasource.hikari.maximum-pool-size</code> if load is genuine.</li>"
                + "<li>Verify scheduled jobs complete and release connections promptly.</li>"
                + "</ul>"

                + "<p style='color:#7f8c8d;font-size:12px;'>"
                + "This alert was generated automatically by the Tamsen RFID connection-pool monitor. "
                + "A repeat alert will be suppressed for the configured cooldown period."
                + "</p>"

                + "<hr style='border:none;border-top:1px solid #eee;margin:12px 0;'/>"
                + "<p style='margin:0;'>With Best Regards,<br/>"
                + "<span style='font-size:13px;font-weight:600;'>Tamsen Support Team</span><br/>"
                + "<a href='mailto:info@tamsen.in' style='font-size:10px;color:#2c3e50;text-decoration:none;'>"
                + "info@tamsen.in</a></p>"

                + "</body></html>";
    }

    // ── private helpers ──────────────────────────────────────────

    private String row(String label, String value, String valueColor) {
        String valStyle = "padding:7px 12px;text-align:right;font-weight:600;"
                + (valueColor != null ? "color:" + valueColor + ";" : "");
        return "<tr style='border-bottom:1px solid #eee;'>"
                + "<td style='padding:7px 12px;'>" + label + "</td>"
                + "<td style='" + valStyle + "'>" + value + "</td>"
                + "</tr>";
    }
}
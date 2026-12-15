package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.RfidConsolidatedReportSender;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class RfidConsolidatedReportScheduler {

    private static final Logger logger = LoggerFactory.getLogger(RfidConsolidatedReportScheduler.class);

    private final RfidConsolidatedReportSender sender;

    @Value("${rfid.consolidated.enabled:true}")
    private boolean enabled;

    @Value("${rfid.consolidated.daysAgo:1}")
    private int daysAgo;

    @Value("${rfid.consolidated.cron:0 30 3 * * ?}")
    private String cron;

    public RfidConsolidatedReportScheduler(RfidConsolidatedReportSender sender) {
        this.sender = sender;
    }

    @PostConstruct
    public void init() {
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now());
        logger.info("✅ RFID consolidated scheduler LOADED: enabled={} cron='{}' (server time) | NEXT RUN = {} server = {} IST | to={}",
                enabled, cron, next, next.withZoneSameInstant(ZoneId.of("Asia/Kolkata")), sender.configuredTo());
    }

    // Server-time cron, same style as the wellness report. 0 30 3 * * ?  =  9:00 AM IST on a UTC server.
    @Scheduled(cron = "${rfid.consolidated.cron:0 30 3 * * ?}")
    public void sendReport() {
        logger.info("⏰ RFID consolidated job TRIGGERED (enabled={})", enabled);
        if (!enabled) {
            logger.info("🟡 RFID consolidated report disabled. Skipping.");
            return;
        }
        try {
            LocalDate date = sender.today().minusDays(daysAgo);
            int result = sender.send(date, date, null, sender.configuredTo(), sender.configuredCc(), false);
            logger.info("RFID consolidated job finished for {} -> result={} (>0 rows sent, 0 no data, -1 no TO)",
                    date, result);
        } catch (Exception ex) {
            logger.error("❌ RFID consolidated scheduled report failed: {}", ex.getMessage(), ex);
        }
    }
}
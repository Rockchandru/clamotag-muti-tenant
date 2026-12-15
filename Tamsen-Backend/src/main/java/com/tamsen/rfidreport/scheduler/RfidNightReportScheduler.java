package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.RfidNightReportSender;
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
public class RfidNightReportScheduler {

    private static final Logger logger = LoggerFactory.getLogger(RfidNightReportScheduler.class);

    private final RfidNightReportSender sender;

    @Value("${rfid.night.enabled:true}")
    private boolean enabled;

    @Value("${rfid.night.daysAgo:1}")
    private int daysAgo;

    @Value("${rfid.night.cron:0 30 3 * * ?}")
    private String cron;

    public RfidNightReportScheduler(RfidNightReportSender sender) {
        this.sender = sender;
    }

    @PostConstruct
    public void init() {
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now());
        logger.info("✅ RFID night scheduler LOADED: enabled={} cron='{}' (server time) | NEXT RUN = {} server = {} IST | to={}",
                enabled, cron, next, next.withZoneSameInstant(ZoneId.of("Asia/Kolkata")), sender.configuredTo());
    }

    // Night = yesterday 10 PM -> today 6 AM. 9 AM IST is after 6 AM, so the window is complete.
    @Scheduled(cron = "${rfid.night.cron:0 30 3 * * ?}")
    public void sendReport() {
        logger.info("⏰ RFID night job TRIGGERED (enabled={})", enabled);
        if (!enabled) {
            logger.info("🟡 RFID night report disabled. Skipping.");
            return;
        }
        try {
            LocalDate date = sender.today().minusDays(daysAgo);
            int result = sender.send(date, null, sender.configuredTo(), sender.configuredCc(), false);
            logger.info("RFID night job finished for {} -> result={} (>0 rows sent, 0 no data, -1 no TO)", date, result);
        } catch (Exception ex) {
            logger.error("❌ RFID night scheduled report failed: {}", ex.getMessage(), ex);
        }
    }
}
package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.service.RfidStaffReportSender;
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
public class RfidStaffReportScheduler {

    private static final Logger logger = LoggerFactory.getLogger(RfidStaffReportScheduler.class);

    private final RfidStaffReportSender sender;

    // default FALSE: முதலில் send-now மூலம் test செய்து, பிறகு true ஆக்குங்கள்
    @Value("${rfid.staff.enabled:false}")
    private boolean enabled;

    @Value("${rfid.staff.daysAgo:1}")
    private int daysAgo;

    // Server time (UTC). 0 45 3 * * ?  =  9:15 AM IST
    @Value("${rfid.staff.cron:0 45 3 * * ?}")
    private String cron;

    public RfidStaffReportScheduler(RfidStaffReportSender sender) {
        this.sender = sender;
    }

    @PostConstruct
    public void init() {
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now());
        logger.info("✅ RFID staff scheduler LOADED: enabled={} cron='{}' (server time) | NEXT RUN = {} server = {} IST | to={}",
                enabled, cron, next, next.withZoneSameInstant(ZoneId.of("Asia/Kolkata")), sender.configuredTo());
    }

    @Scheduled(cron = "${rfid.staff.cron:0 45 3 * * ?}")
    public void sendReport() {
        logger.info("⏰ RFID staff job TRIGGERED (enabled={})", enabled);
        if (!enabled) {
            logger.info("🟡 RFID staff report disabled. Skipping.");
            return;
        }
        try {
            LocalDate date = sender.today().minusDays(daysAgo);
            int result = sender.send(date, date, null, sender.configuredTo(), sender.configuredCc(), false);
            logger.info("RFID staff job finished for {} -> result={} (>0 rows sent, 0 no data, -1 no TO)", date, result);
        } catch (Exception ex) {
            logger.error("❌ RFID staff scheduled report failed: {}", ex.getMessage(), ex);
        }
    }
}

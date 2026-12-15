package com.tamsen.rfidreport.scheduler;
import com.tamsen.rfidreport.service.RecurringDeliveryScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class RecurringDeliveryScheduler {

    private final RecurringDeliveryScheduleService scheduleService;

    @Scheduled(cron = "0 0 1 * * ?")
    public void processDailyRecurringDeliveries() {
        log.info("=== Recurring Delivery Scheduler Started ===");
        try {
            scheduleService.processRecurringDeliveries();
        } catch (Exception e) {
            log.error("Recurring scheduler failed: {}", e.getMessage(), e);
        }
        log.info("=== Recurring Delivery Scheduler Finished ===");
    }
}
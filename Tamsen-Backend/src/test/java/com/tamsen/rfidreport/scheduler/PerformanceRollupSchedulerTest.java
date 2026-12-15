package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.repository.PerformanceDailySummaryRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shared report-rollup gate verification.  The scheduler is gated on
 * `app.report-rollup.enabled` (same flag as DashboardDailyRollupScheduler
 * and NonPunchingRollupScheduler); with the flag off this test declares that
 * it must not write anything even when ApplicationReady fires. Wiring
 * (ShedLock names, crons, startup listener, gate) is asserted via
 * reflection so a later edit cannot silently break the contract.
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class PerformanceRollupSchedulerTest {

    @Autowired private PerformanceRollupScheduler        scheduler;
    @Autowired private PerformanceDailySummaryRepository summaryRepository;

    @Test
    void schedulerIsGatedAndGateKeepsDbClean() {
        assertFalse(scheduler.isEnabled(), "scheduler must be OFF when app.report-rollup.enabled=false");

        long before = summaryRepository.count();
        scheduler.onStartup(); // gate is OFF -> must return without building anything

        assertEquals(before, summaryRepository.count(), "disabled scheduler must not write rows");
        // Probe a FUTURE date: the Phase-6 backfill legitimately committed rows
        // through LocalDate.now(), but no scheduler job ever writes ahead of today.
        assertFalse(summaryRepository.existsByClientCodeAndPerformanceDate("1001", LocalDate.now().plusDays(45)),
                "disabled scheduler must not create future rows");
    }

    @Test
    void schedulerWiringHasSchedulerLocksAndCrons() throws Exception {
        assertHasSchedulerLock("onStartup", "performanceRollup_onStartup");
        assertHasEventListener("onStartup");
        assertHasScheduled("refreshWindowScheduled", "0 */5 * * * *");
        assertHasSchedulerLock("refreshWindowScheduled", "performanceRollup_refreshWindow");
        assertHasScheduled("cleanupOldRollups", "0 45 1 * * ?");
        assertHasSchedulerLock("cleanupOldRollups", "performanceRollup_cleanup");
        assertHasScheduled("onStartup", null); // startup uses ApplicationReadyEvent, not cron
    }

    private void assertHasSchedulerLock(String methodName, String lockName) throws Exception {
        Method m = PerformanceRollupScheduler.class.getDeclaredMethod(methodName);
        SchedulerLock ann = m.getAnnotation(SchedulerLock.class);
        assertTrue(ann != null, methodName + " must be @SchedulerLock-guarded");
        assertEquals(lockName, ann.name());
    }

    private void assertHasEventListener(String methodName) throws Exception {
        Method m = PerformanceRollupScheduler.class.getDeclaredMethod(methodName);
        assertTrue(m.getAnnotation(EventListener.class) != null, methodName + " must listen for ApplicationReadyEvent");
    }

    private void assertHasScheduled(String methodName, String expectedCron) throws Exception {
        Method m = PerformanceRollupScheduler.class.getDeclaredMethod(methodName);
        Scheduled ann = m.getAnnotation(Scheduled.class);
        if (expectedCron == null) {
            assertEquals(null, ann, methodName + " must not be @Scheduled");
            return;
        }
        assertTrue(ann != null, methodName + " must be @Scheduled");
        assertEquals(expectedCron, ann.cron());
    }
}
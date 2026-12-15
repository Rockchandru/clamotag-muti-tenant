package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.model.PerformanceDailySummary;
import com.tamsen.rfidreport.repository.PerformanceDailySummaryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 4 verification — idempotent, scoped persistence of performance_daily.
 *
 * The unique key (client_code, employee_no, performance_date) must make a
 * re-run safe: an existing row is updated, never duplicated. Row-count checks
 * use the same transaction (Spring test-managed); the tx rolls back afterward,
 * so the local DB is left clean. Only performance_daily rows for the scoped
 * (client, date) are touched — Main is read-only here (never modified).
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class PerformanceRollupPersistenceTest {

    @Autowired private PerformanceRollupService            rollupService;
    @Autowired private PerformanceDailySummaryRepository    summaryRepository;

    private static final String    CLIENT = "1001";
    private static final LocalDate DATE   = LocalDate.of(2026, 8, 13);

    @Test
    @Transactional
    void buildIsIdempotentScopedAndAccurate() {
        summaryRepository.deleteForClientAndDate(CLIENT, DATE);

        List<PerformanceDailySummary> first = rollupService.buildDailyRows(CLIENT, DATE, "MVL");
        assertFalse(first.isEmpty(), "expected rows for client 1001 / MVL / 2026-08-13");
        int afterFirst = summaryRepository.findByClientCodeAndPerformanceDateBetween(CLIENT, DATE, DATE).size();
        assertEquals(first.size(), afterFirst, "all computed rows must be persisted");

        // idempotency: second build updates, never duplicates
        List<PerformanceDailySummary> second = rollupService.buildDailyRows(CLIENT, DATE, "MVL");
        int afterSecond = summaryRepository.findByClientCodeAndPerformanceDateBetween(CLIENT, DATE, DATE).size();
        assertEquals(afterFirst, afterSecond, "second build must not create duplicate rows");
        assertEquals(first.size(), second.size());

        // a third build stays stable too (successive runs converge)
        rollupService.buildDailyRows(CLIENT, DATE, "MVL");
        int afterThird = summaryRepository.findByClientCodeAndPerformanceDateBetween(CLIENT, DATE, DATE).size();
        assertEquals(afterSecond, afterThird, "third build must also be idempotent");

        // spot-check a persisted row round-trips the computed values
        PerformanceDailySummary sample = first.get(0);
        Optional<PerformanceDailySummary> reload = summaryRepository
                .findByClientCodeAndEmployeeNoAndPerformanceDate(CLIENT, sample.getEmployeeNo(), DATE);
        assertTrue(reload.isPresent(), "persisted (client, employee, date) row must be findable");
        assertEquals(sample.getActualPunch(), reload.get().getActualPunch());
        assertEquals(sample.getExpectedPunch(), reload.get().getExpectedPunch());
        assertEquals(sample.isPresentFlag(), reload.get().isPresentFlag());
        assertEquals(sample.getIntervalMinutes(), reload.get().getIntervalMinutes());
        assertEquals(sample.getName(), reload.get().getName());
        assertEquals(sample.getDesignation(), reload.get().getDesignation());
    }

    @Test
    @Transactional
    void blankClientBuildsNothingButIsSafe() {
        List<PerformanceDailySummary> rows = rollupService.buildDailyRows("   ", DATE, null);
        assertTrue(rows.isEmpty(), "blank clientCode must not write anything");
    }
}
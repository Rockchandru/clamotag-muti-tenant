package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.model.ReportNonPunchDailySummary;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import com.tamsen.rfidreport.repository.ReportNonPunchDailySummaryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Non-Punching Report HTTP 500 fix — verification.
 *
 * Proven chain being fixed:
 * duplicate NameMapping rows (same employee_number + client_code + location)
 * → getNonPunchingEmployees returns the employee multiple times
 * → buildDailyRollup saves the same (client_code, location, employee_id, report_date)
 *   more than once
 * → unique constraint uq_report_nonpunch_daily_summary violated (SQL 1062)
 * → GET /api/nonpunching-summary returns HTTP 500.
 *
 * This test proves the repository query now returns each employee exactly once
 * (partition + rn=1 on client_code, location, employee_number) and that
 * buildDailyRollup persists no duplicate (client_code, location, employee_id,
 * report_date) key. Main and NameMapping are READ-ONLY here; only the derived
 * report_nonpunch_daily_summary table is touched by the service under test and
 * the Spring-managed transaction rolls back afterward (same pattern as the
 * Performance rollup persistence test).
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class NonPunchingRollupDedupTest {

    @Autowired private NameMappingRepository              nameMappingRepository;
    @Autowired private NonPunchingRollupService           rollupService;
    @Autowired private ReportNonPunchDailySummaryRepository rollupRepo;

    private static final String    CLIENT = "1001";
    private static final String    LOC    = "KKP";
    private static final LocalDate DATE   = LocalDate.of(2026, 9, 25);

    /** Toggled by the query test so the rollup test only asserts via the DB. */
    @Test
    void queryReturnsEachNonPunchingEmployeeExactlyOnce() {
        LocalDateTime start = DATE.atStartOfDay();
        LocalDateTime end   = start.plusDays(1);

        List<Object[]> rows = nameMappingRepository.getNonPunchingEmployees(start, end, LOC, CLIENT);
        assertNotNull(rows);
        assertTrue(rows.size() >= 3, "expected employees in result for KKP / 2026-09-25");

        Set<String> ids = new HashSet<>();
        int ae2166 = 0;
        int ae2168 = 0;
        for (Object[] row : rows) {
            String id = row[1].toString().trim();
            ids.add(id);
            if ("AE2166".equals(id)) ae2166++;
            if ("AE2168".equals(id)) ae2168++;
        }
        assertEquals(rows.size(), ids.size(), "getNonPunchingEmployees must not return duplicate employee ids");
        assertTrue(ae2166 >= 1, "AE2166 should still be a non-punching employee for KKP / 2026-09-25");
        assertEquals(1, ae2166, "AE2166 (duplicate NameMapping rows) must be returned exactly once");
        assertEquals(0, ae2168, "AE2168 punches for KKP / 2026-09-25 and must be excluded by NOT EXISTS");
    }

    @Test
    @Transactional
    void rollupBuildPersistsNoDuplicateRollupKey() {
        LocalDateTime start = DATE.atStartOfDay();
        LocalDateTime end   = start.plusDays(1);

        rollupService.buildDailyRollup(CLIENT, LOC, DATE);

        List<ReportNonPunchDailySummary> stored =
                rollupRepo.findInScopeByLocationAndReportDate(CLIENT, LOC, DATE);
        assertNotNull(stored);

        if (!stored.isEmpty()) {
            Set<String> keys = new HashSet<>();
            for (ReportNonPunchDailySummary r : stored) {
                keys.add(r.getClientCode() + "\u0000" + r.getLocation() + "\u0000" + r.getEmployeeId() + "\u0000" + r.getReportDate());
            }
            assertEquals(stored.size(), keys.size(),
                    "(client_code, location, employee_id, report_date) must be unique in the rollup");

            long ae2166 = stored.stream().filter(r -> "AE2166".equals(r.getEmployeeId())).count();
            long ae2168 = stored.stream().filter(r -> "AE2168".equals(r.getEmployeeId())).count();
            assertTrue(ae2166 <= 1, "AE2166 must appear at most once in the persisted rollup");
            assertTrue(ae2168 <= 1, "AE2168 must appear at most once in the persisted rollup");
        }
    }

    @Test
    @Transactional
    void rollupBuildSucceedsForPreviouslyFailingLocation() {
        LocalDateTime start = DATE.atStartOfDay();
        LocalDateTime end   = start.plusDays(1);

        // Proves the previously-failing KKP case no longer throws SQL 1062.
        rollupService.buildDailyRollup(CLIENT, LOC, DATE);

        List<ReportNonPunchDailySummary> stored =
                rollupRepo.findInScopeByLocationAndReportDate(CLIENT, LOC, DATE);
        assertNotNull(stored);
        assertTrue(stored.size() >= 3, "expected a populated KKP rollup for 2026-09-25");
    }
}
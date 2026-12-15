package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.model.PerformanceDailySummary;
import com.tamsen.rfidreport.repository.PerformanceDailySummaryRepository;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Phase 6 — local-only backfill of performance_daily for client 1001.
 *
 * NOT @Transactional: the rows are COMMITTED to the local DB. That committed
 * state IS the Phase-6 deliverable (the local copy of what Phase 7's reads
 * will serve). Verification performed:
 *
 *   1. Pass 1 — every calendar day of the client's data span is built via
 *      PerformanceRollupService.buildDailyRows(client, date, ALL locations);
 *      the saved row total is asserted against the DB, and the unique business
 *      key prevents duplicates.
 *   2. Pass 2 — a full re-run (simulated scheduler restart). Because the build
 *      is idempotent the total row count must not change.
 *   3. Windowed parity — the OLD PerformanceService.buildPerformanceList over
 *      the full client-1001 span (calendar range, ALL locations) is compared
 *      employee-by-employee against the NEW canonical windowed read path
 *      PerformanceRollupService.aggregateWindow() over the COMMITTED
 *      performance_daily rows: actualPunch, expectedPunch, presentDays, name /
 *      designation / location, and universe equality. aggregateWindow()
 *      reproduces OLD's windowed expected (expectedPerDay x windowDays for
 *      every universe employee), so this is exactly what Phase 7's cards serve.
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class PerformanceRollupBackfillTest {

    private static final Logger log = LoggerFactory.getLogger(PerformanceRollupBackfillTest.class);

    private static final String CLIENT = "1001";

    @Autowired private PerformanceRollupService         rollupService;
    @Autowired private PerformanceDailySummaryRepository summaryRepository;
    @Autowired private PerformanceService               performanceService;
    @Autowired private JdbcTemplate                     jdbcTemplate;

    @Test
    void localBackfillClient1001_isIdempotent_andWindowedParityExact() throws Exception {
        List<LocalDate> dataDates = jdbcTemplate.queryForList(
                "SELECT DISTINCT CAST(date AS DATE) AS d FROM main "
                        + "WHERE client_code = ? AND date IS NOT NULL ORDER BY 1",
                LocalDate.class, CLIENT);
        assertFalse(dataDates.isEmpty(), "client 1001 must have swipe dates in Main");

        // Start from a clean slate: this test REPRODUCES the committed Phase-6
        // deliverable, so any rows from a prior run are removed first (the
        // build is idempotent-update, which would otherwise keep the DB stale).
        jdbcTemplate.update("DELETE FROM performance_daily WHERE client_code = ?", CLIENT);

        LocalDate minDate = dataDates.get(0);
        LocalDate maxDate = dataDates.get(dataDates.size() - 1);
        List<LocalDate> calendarDays = allDaysInRange(minDate, maxDate);
        log.info("=== BACKFILL client=" + CLIENT + " span=" + minDate + ".." + maxDate
                + " dataDates=" + dataDates.size() + " calendarDays=" + calendarDays.size() + " ===");

        long baseline = countClientRows(CLIENT);

        long totalSavedPass1 = runBuildPass(calendarDays);
        long afterPass1 = countClientRows(CLIENT);
        assertEquals(baseline + totalSavedPass1, afterPass1,
                "pass-1 saved rows must all be present in the DB");

        Long distinctKeys = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT CONCAT(client_code,'|',employee_no,'|',performance_date)) "
                        + "FROM performance_daily WHERE client_code = ?", Long.class, CLIENT);
        assertEquals(afterPass1, distinctKeys.longValue(),
                "unique key (client, employee, date) must not be duplicated");

        long totalSavedPass2 = runBuildPass(calendarDays);
        long afterPass2 = countClientRows(CLIENT);
        assertEquals(afterPass1, afterPass2,
                "re-run (restart idempotency) must not add or remove rows");
        assertEquals(totalSavedPass1, totalSavedPass2,
                "re-run must compute/save the same employee set");

        long[] parity = compareWindowedOldVsNew(minDate, maxDate);
        long mismatch = parity[0], onlyOld = parity[1], onlyNew = parity[2],
                oldRows = parity[3], newRows = parity[4];
        log.info("=== WINDOWED PARITY client=" + CLIENT + " from=" + minDate + " to=" + maxDate
                + " OLD rows=" + oldRows + " NEW rows=" + newRows
                + " mismatch total=" + mismatch + " (ONLY-OLD=" + onlyOld + " ONLY-NEW=" + onlyNew + ") ===");
        assertEquals(0, mismatch, "windowed OLD vs NEW must have zero mismatches");
        assertEquals(oldRows, newRows, "OLD and NEW row universes must be equal");

        log.info("=== BACKFILL SUMMARY client=" + CLIENT + " days=" + calendarDays.size()
                + " rows=" + afterPass2 + " restart no-op verified, windowed parity mismatch=0 ===");
    }

    private long runBuildPass(List<LocalDate> calendarDays) {
        long savedTotal = 0;
        for (LocalDate day : calendarDays) {
            savedTotal += rollupService.buildDailyRows(CLIENT, day, null).size();
        }
        return savedTotal;
    }

    private long countClientRows(String clientCode) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM performance_daily WHERE client_code = ?", Long.class, clientCode);
    }

    /** OLD buildPerformanceList (full span, ALL locations) vs NEW aggregateWindow over persisted performance_daily rows. */
    private long[] compareWindowedOldVsNew(LocalDate minDate, LocalDate maxDate) throws Exception {
        Method m = PerformanceService.class.getDeclaredMethod(
                "buildPerformanceList", LocalDate.class, LocalDate.class, String.class, String.class);
        m.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<StaffPerformanceDTO> oldList = (List<StaffPerformanceDTO>)
                m.invoke(performanceService, minDate, maxDate, null, CLIENT);

        // NEW canonical windowed read path: aggregateWindow over the COMMITTED
        // performance_daily rows (this is exactly what Phase 7's cards will call).
        List<StaffPerformanceDTO> newList = rollupService.aggregateWindow(CLIENT, minDate, maxDate, null);

        Map<String, StaffPerformanceDTO> newByEmp = new LinkedHashMap<>();
        for (StaffPerformanceDTO d : newList) newByEmp.put(d.getEmployeeNo().trim(), d);

        long mismatch = 0, onlyOld = 0, onlyNew = 0;
        Set<String> newKeys = new TreeSet<>(newByEmp.keySet());

        for (StaffPerformanceDTO old : oldList) {
            String emp = old.getEmployeeNo().trim();
            StaffPerformanceDTO n = newByEmp.get(emp);
            if (n == null) {
                log.info("ONLY-OLD emp=" + emp + " oldActual=" + old.getActualPunch()
                        + " expected=" + old.getExpectedPunch() + " present=" + old.getPresentDays());
                onlyOld++;
                mismatch++;
                continue;
            }
            boolean bad = n.getActualPunch() != old.getActualPunch()
                    || n.getExpectedPunch() != old.getExpectedPunch()
                    || n.getPresentDays() != old.getPresentDays();
            if (!bad) {
                bad = !nvl(n.getName()).equals(nvl(old.getName()))
                        || !nvl(n.getDesignation()).equals(nvl(old.getDesignation()))
                        || !nvl(n.getLocation()).equals(nvl(old.getLocation()));
            }
            if (bad) {
                log.info("MISMATCH emp=" + emp
                        + " NEW{a=" + n.getActualPunch() + ",e=" + n.getExpectedPunch() + ",p=" + n.getPresentDays() + "}"
                        + " OLD{a=" + old.getActualPunch() + ",e=" + old.getExpectedPunch() + ",p=" + old.getPresentDays() + "}");
                mismatch++;
            }
        }

        for (String emp : newKeys) {
            if (!containsEmp(oldList, emp)) {
                StaffPerformanceDTO d = newByEmp.get(emp);
                log.info("ONLY-NEW emp=" + emp + " a=" + d.getActualPunch()
                        + " e=" + d.getExpectedPunch() + " p=" + d.getPresentDays());
                onlyNew++;
                mismatch++;
            }
        }

        return new long[]{mismatch, onlyOld, onlyNew, oldList.size(), newList.size()};
    }

    private boolean containsEmp(List<StaffPerformanceDTO> list, String emp) {
        for (StaffPerformanceDTO d : list) if (d.getEmployeeNo().trim().equals(emp)) return true;
        return false;
    }

    private List<LocalDate> allDaysInRange(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(d);
        return days;
    }

    private String nvl(String s) { return s == null ? "" : s; }
}
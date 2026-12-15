package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import com.tamsen.rfidreport.model.PerformanceDailySummary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 3 parity harness — proves the NEW per-date rollup math
 * (PerformanceRollupService.computeDay) is identical to the OLD
 * PerformanceService.buildPerformanceList for a single-date window.
 *
 * Scope: ONE client (1001) + ONE date (2026-08-13) + ALL locations and the
 * MVL location. Interval is resolved against the same date in both paths, so
 * with a single effective rule date the multi-date equivalence caveat does
 * not apply.
 *
 * Schedulers and startup backfills are disabled so the run measures ONLY the
 * parity computation (Main is read via the exact same indexed queries).
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class PerformanceRollupParityTest {

    @Autowired private PerformanceService       performanceService;
    @Autowired private PerformanceRollupService rollupService;

    private static final String     CLIENT = "1001";
    private static final LocalDate  DATE   = LocalDate.of(2026, 8, 13);

    @Test
    void paritySingleDayClient1001AllLocations() throws Exception {
        assertParity(null);
    }

    @Test
    void paritySingleDayClient1001LocationMvl() throws Exception {
        assertParity("MVL");
    }

    private void assertParity(String location) throws Exception {
        // ---- OLD path (via reflection into the private method) ----
        long t0 = System.nanoTime();
        List<StaffPerformanceDTO> oldRows = buildOld(DATE, DATE, location, CLIENT);
        long oldMs = (System.nanoTime() - t0) / 1_000_000;

        // ---- NEW path ----
        long t1 = System.nanoTime();
        List<PerformanceDailySummary> newRows = rollupService.computeDay(CLIENT, DATE, location);
        long newMs = (System.nanoTime() - t1) / 1_000_000;

        Map<String, StaffPerformanceDTO> oldByEmp = new LinkedHashMap<>();
        for (StaffPerformanceDTO d : oldRows) oldByEmp.put(d.getEmployeeNo(), d);

        Map<String, PerformanceDailySummary> newByEmp = new LinkedHashMap<>();
        for (PerformanceDailySummary r : newRows) newByEmp.put(r.getEmployeeNo(), r);

        List<String> mismatches = new ArrayList<>();

        // universe equality (both directions)
        for (String emp : oldByEmp.keySet()) {
            if (!newByEmp.containsKey(emp)) mismatches.add("ONLY-OLD emp=" + emp);
        }
        for (String emp : newByEmp.keySet()) {
            if (!oldByEmp.containsKey(emp)) mismatches.add("ONLY-NEW emp=" + emp);
        }

        // per-employee field parity
        for (String emp : oldByEmp.keySet()) {
            StaffPerformanceDTO     o = oldByEmp.get(emp);
            PerformanceDailySummary n = newByEmp.get(emp);
            if (n == null) continue;
            assertEq(mismatches, emp, "name", o.getName(), n.getName());
            assertEq(mismatches, emp, "designation", o.getDesignation(), n.getDesignation());
            assertEq(mismatches, emp, "location", o.getLocation(), n.getLocation());
            assertEq(mismatches, emp, "actualPunch", String.valueOf(o.getActualPunch()), String.valueOf(n.getActualPunch()));
            assertEq(mismatches, emp, "expectedPunch", String.valueOf(o.getExpectedPunch()), String.valueOf(n.getExpectedPunch()));
            assertEq(mismatches, emp, "presentDays", String.valueOf(o.getPresentDays()),
                    String.valueOf(n.isPresentFlag() ? 1L : 0L));
        }

        StringBuilder report = new StringBuilder();
        report.append("\n=== PARITY ").append("client=").append(CLIENT)
                .append(" location=").append(location == null ? "ALL" : location)
                .append(" date=").append(DATE).append(" ===\n");
        report.append("OLD rows=").append(oldRows.size())
                .append(" NEW rows=").append(newRows.size())
                .append(" | OLD ms=").append(oldMs)
                .append(" NEW ms=").append(newMs).append("\n");
        for (String m : mismatches.subList(0, Math.min(mismatches.size(), 50))) {
            report.append("MISMATCH: ").append(m).append("\n");
        }
        report.append("mismatch total=").append(mismatches.size()).append("\n");
        System.out.println(report);

        assertTrue(mismatches.isEmpty(), "Parity mismatches found: " + mismatches.size() + " (printed above)");
        assertEquals(oldRows.size(), newRows.size(), "row count must match");
    }

    private static void assertEq(List<String> out, String emp, String field, String o, String n) {
        if (!Objects.equals(String.valueOf(o), String.valueOf(n))) {
            out.add(emp + "." + field + " old=" + o + " new=" + n);
        }
    }

    private List<StaffPerformanceDTO> buildOld(
            LocalDate from, LocalDate to, String location, String client) throws Exception {
        Method m = PerformanceService.class.getDeclaredMethod(
                "buildPerformanceList", LocalDate.class, LocalDate.class, String.class, String.class);
        m.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<StaffPerformanceDTO> list = (List<StaffPerformanceDTO>) m.invoke(
                performanceService, from, to, location, client);
        return list;
    }
}
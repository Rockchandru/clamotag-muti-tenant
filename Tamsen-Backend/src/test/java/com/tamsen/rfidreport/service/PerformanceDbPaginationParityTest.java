package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.dto.PagedResponse;
import com.tamsen.rfidreport.dto.RoleComplianceDTO;
import com.tamsen.rfidreport.dto.StaffPerformanceDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Phase 8/9 parity harness — proves the DB-LEVEL PAGINATION path
 * (native SQL: GROUP BY window aggregation + ORDER BY + ROW_NUMBER + rn BETWEEN)
 * returns EXACTLY the same rows/ranks/totals/summaries as the Java pipeline
 * (aggregateWindow + in-memory filter/sort/paginate), with the same scoping guards.
 *
 * Scope: ONE client (1001), 54-day window (2026-08-01..2026-09-23), locations
 * ALL / KSV / case-insensitive "mvL", multiple pages + sizes + out-of-range page
 * + pageSize=0 (return-all).  Schedulers are disabled.
 */
@SpringBootTest(classes = TamsenRfidApplication.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.report-rollup.enabled=false",
        "app.scheduling.enabled=false",
        "assessment.email.scheduler.enabled=false"
})
class PerformanceDbPaginationParityTest {

    @Autowired private PerformanceService performanceService;

    private static final String    CLIENT = "1001";
    private static final LocalDate FROM   = LocalDate.of(2026, 8, 1);
    private static final LocalDate TO     = LocalDate.of(2026, 9, 23);

    // avg aggregation tolerance: per-employee scores are EXACT everywhere (assertStaffRow).
    // A compliance-role average can land exactly on a .xx5 2-dp display boundary; Java averages
    // IEEE-double (rounded) scores in encounter order while SQL accumulates exact DECIMAL values,
    // so the displayed 2-dp value may differ by one cent there (e.g. 4.16 vs 4.17 for avg 4.165).
    private static final double AVG_DELTA = 0.02;

    @AfterEach
    void restoreDefaults() {
        ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", true);
    }

    // ------------------------------------------------------------------ TOP

    @Test
    void topPageAndPageSizeParity_AllLocations() {
        assertTopParity(null);
    }

    @Test
    void topPageParity_SpecificKsv() {
        assertTopParity("KSV");
    }

    @Test
    void topPageParity_CaseInsensitiveLocation() {
        assertTopParity("mvL");
    }

    private void assertTopParity(String location) {
        for (Object[] pc : new Object[][]{{1, 10}, {2, 10}, {3, 50}, {5, 20}, {999, 10}, {1, 0}}) {
            int page = (int) pc[0], size = (int) pc[1];
            PagedResponse<StaffPerformanceDTO> java = javaTop(location, page, size);
            PagedResponse<StaffPerformanceDTO> db   = dbTop(location, page, size);
            assertEquals(java.getTotalRecords(), db.getTotalRecords(),
                    "TOP loc=" + location + " page=" + page + " size=" + size);
            assertEquals(java.getData().size(), db.getData().size(),
                    "TOP data size loc=" + location + " page=" + page + " size=" + size);
            for (int i = 0; i < java.getData().size(); i++) {
                assertStaffRow(java.getData().get(i), db.getData().get(i),
                        "TOP[" + i + "] loc=" + location + " page=" + page + " size=" + size);
            }
            assertSummary(java.getSummary(), db.getSummary(), "TOP loc=" + location + " page=" + page);
        }
    }

    // ------------------------------------------------------------------ LOW

    @Test
    void lowPageAndPageSizeParity_AllLocations() {
        assertLowParity(null);
    }

    @Test
    void lowPageParity_SpecificKsv() {
        assertLowParity("KSV");
    }

    private void assertLowParity(String location) {
        for (Object[] pc : new Object[][]{{1, 10}, {2, 10}, {3, 50}, {5, 20}, {999, 10}, {1, 0}}) {
            int page = (int) pc[0], size = (int) pc[1];
            PagedResponse<StaffPerformanceDTO> java = javaLow(location, page, size);
            PagedResponse<StaffPerformanceDTO> db   = dbLow(location, page, size);
            assertEquals(java.getTotalRecords(), db.getTotalRecords(),
                    "LOW loc=" + location + " page=" + page + " size=" + size);
            assertEquals(java.getData().size(), db.getData().size(),
                    "LOW data size loc=" + location + " page=" + page + " size=" + size);
            for (int i = 0; i < java.getData().size(); i++) {
                assertStaffRow(java.getData().get(i), db.getData().get(i),
                        "LOW[" + i + "] loc=" + location + " page=" + page + " size=" + size);
            }
            assertSummary(java.getSummary(), db.getSummary(), "LOW loc=" + location + " page=" + page);
        }
    }

    // -------------------------------------------------------------- COMPLIANCE

    @Test
    void compliancePageParity_AllLocations() {
        assertComplianceParity(null);
    }

    @Test
    void compliancePageParity_SpecificKsv() {
        assertComplianceParity("KSV");
    }

    private void assertComplianceParity(String location) {
        for (Object[] pc : new Object[][]{{1, 10}, {2, 20}, {3, 10}, {999, 10}, {1, 0}}) {
            int page = (int) pc[0], size = (int) pc[1];
            PagedResponse<RoleComplianceDTO> java = javaCompliance(location, page, size);
            PagedResponse<RoleComplianceDTO> db   = dbCompliance(location, page, size);
            assertEquals(java.getTotalRecords(), db.getTotalRecords(),
                    "COMPLIANCE loc=" + location + " page=" + page + " size=" + size);
            assertEquals(java.getData().size(), db.getData().size(),
                    "COMPLIANCE data size loc=" + location + " page=" + page + " size=" + size);
            for (int i = 0; i < java.getData().size(); i++) {
                assertComplianceRow(java.getData().get(i), db.getData().get(i),
                        "COMPLIANCE[" + i + "] loc=" + location + " page=" + page + " size=" + size);
            }
            assertSummary(java.getSummary(), db.getSummary(), "COMPLIANCE loc=" + location + " page=" + page);
        }
    }

    // ------------------------------------------------------------- RESPONSES

    private PagedResponse<StaffPerformanceDTO> javaTop(String loc, int page, int size) {
        ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", false);
        try {
            return performanceService.getTopPerformingStaff(FROM, TO, loc, CLIENT, page, size);
        } finally {
            ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", true);
        }
    }

    private PagedResponse<StaffPerformanceDTO> dbTop(String loc, int page, int size) {
        return performanceService.getTopPerformingStaff(FROM, TO, loc, CLIENT, page, size);
    }

    private PagedResponse<StaffPerformanceDTO> javaLow(String loc, int page, int size) {
        ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", false);
        try {
            return performanceService.getLowPerformingStaff(FROM, TO, loc, CLIENT, page, size);
        } finally {
            ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", true);
        }
    }

    private PagedResponse<StaffPerformanceDTO> dbLow(String loc, int page, int size) {
        return performanceService.getLowPerformingStaff(FROM, TO, loc, CLIENT, page, size);
    }

    private PagedResponse<RoleComplianceDTO> javaCompliance(String loc, int page, int size) {
        ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", false);
        try {
            return performanceService.getRoleCompliance(FROM, TO, loc, CLIENT, page, size);
        } finally {
            ReflectionTestUtils.setField(performanceService, "dbPaginationEnabled", true);
        }
    }

    private PagedResponse<RoleComplianceDTO> dbCompliance(String loc, int page, int size) {
        return performanceService.getRoleCompliance(FROM, TO, loc, CLIENT, page, size);
    }

    // -------------------------------------------------------------- ASSERTIONS

    private void assertStaffRow(StaffPerformanceDTO j, StaffPerformanceDTO d, String ctx) {
        assertEquals(j.getRank(), d.getRank(), ctx + " rank");
        assertEquals(j.getEmployeeNo(), d.getEmployeeNo(), ctx + " employeeNo");
        assertEquals(j.getName(), d.getName(), ctx + " name");
        assertEquals(j.getDesignation(), d.getDesignation(), ctx + " designation");
        assertEquals(j.getLocation(), d.getLocation(), ctx + " location");
        assertEquals(j.getPresentDays(), d.getPresentDays(), ctx + " presentDays");
        assertEquals(j.getTotalDays(), d.getTotalDays(), ctx + " totalDays");
        assertEquals(j.getActualPunch(), d.getActualPunch(), ctx + " actualPunch");
        assertEquals(j.getExpectedPunch(), d.getExpectedPunch(), ctx + " expectedPunch");
        assertEquals(j.getPerformanceScore(), d.getPerformanceScore(), ctx + " score");
    }

    private void assertComplianceRow(RoleComplianceDTO j, RoleComplianceDTO d, String ctx) {
        assertEquals(j.getDesignation(), d.getDesignation(), ctx + " designation");
        assertEquals(j.getTotalEmployees(), d.getTotalEmployees(), ctx + " total");
        assertEquals(j.getCompliantEmployees(), d.getCompliantEmployees(), ctx + " compliant");
        assertEquals(j.getNonCompliantEmployees(), d.getNonCompliantEmployees(), ctx + " nonCompliant");
        assertEquals(j.getCompliancePercent(), d.getCompliancePercent(), ctx + " compliancePercent");
        assertEquals(j.getAvgPerformanceScore(), d.getAvgPerformanceScore(), AVG_DELTA, ctx + " avgScore");
        assertEquals(j.getIntervalMinutes(), d.getIntervalMinutes(), ctx + " intervalMinutes");
    }

    private void assertSummary(PagedResponse.OverallSummary j, PagedResponse.OverallSummary d, String ctx) {
        if (j == null || d == null) {
            fail(ctx + " summary must not be null");
            return;
        }
        assertEquals(j.getTotalEmployees(), d.getTotalEmployees(), ctx + " totalEmployees");
        assertEquals(j.getActiveEmployees(), d.getActiveEmployees(), ctx + " activeEmployees");
        assertEquals(j.getAbsentEmployees(), d.getAbsentEmployees(), ctx + " absentEmployees");
        assertEquals(j.getTotalCompliant(), d.getTotalCompliant(), ctx + " totalCompliant");
        assertEquals(j.getTotalNonCompliant(), d.getTotalNonCompliant(), ctx + " totalNonCompliant");
        assertEquals(j.getAvgPerformanceScore(), d.getAvgPerformanceScore(), AVG_DELTA, ctx + " avgScore");
        assertEquals(j.getOverallCompliancePercent(), d.getOverallCompliancePercent(), AVG_DELTA,
                ctx + " overallCompliancePercent");
    }
}
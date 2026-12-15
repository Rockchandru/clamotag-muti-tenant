package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.service.AssessmentDashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Dashboard & Analytics API
 *
 * Base path: /api/dashboard
 */
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
@Slf4j
public class AssessmentDashboardController {

    private final AssessmentDashboardService dashboardService;

    /**
     * GET /api/dashboard/stats?fromDate=2026-01-01&toDate=2026-12-31
     * Returns admin dashboard card statistics.
     *
     * Date filter options (frontend):
     *   Today, Yesterday, Last 7 Days, Last 30 Days, Custom Range
     *
     * Response:
     * {
     *   "totalSessions": 10, "activeSessions": 3, "completedSessions": 5,
     *   "totalRegistrations": 500, "recentRegistrations": 45,
     *   "totalPresent": 430, "totalAbsent": 50,
     *   "totalAssessments": 10, "activeAssessments": 2,
     *   "totalPassed": 380, "totalFailed": 70,
     *   "totalCertificates": 380
     * }
     */
    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<AssessmentDashboardService.DashboardStats>> getStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        log.info("[API] GET /api/dashboard/stats fromDate={} toDate={}", fromDate, toDate);
        return ResponseEntity.ok(ApiResponse.success("Success.",
                dashboardService.getDashboardStats(fromDate, toDate)));
    }

    /**
     * GET /api/dashboard/assessments/{assessmentId}/analytics
     * Per-assessment analytics: pass/fail rate, average score, highest, lowest.
     *
     * Response:
     * {
     *   "assessmentId": 1, "totalAttempts": 50, "passed": 40, "failed": 10,
     *   "passRatePercent": 80.0, "failRatePercent": 20.0,
     *   "averageScore": 78.5, "highestScore": 98.0, "lowestScore": 42.0
     * }
     */
    @GetMapping("/assessments/{assessmentId}/analytics")
    public ResponseEntity<ApiResponse<AssessmentDashboardService.AssessmentAnalytics>> getAssessmentAnalytics(
            @PathVariable Long assessmentId) {
        return ResponseEntity.ok(ApiResponse.success("Success.",
                dashboardService.getAssessmentAnalytics(assessmentId)));
    }
}

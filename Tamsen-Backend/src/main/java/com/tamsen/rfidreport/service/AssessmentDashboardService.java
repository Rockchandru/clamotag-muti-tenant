package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.enums.AssessmentStatus;
import com.tamsen.rfidreport.enums.AttemptResult;
import com.tamsen.rfidreport.enums.AttendanceStatus;
import com.tamsen.rfidreport.enums.SessionStatus;
import com.tamsen.rfidreport.repository.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Dashboard analytics service.
 *
 * BUG FIX #5: All calls use count() from JpaRepository, not the removed countAll().
 * Supports optional fromDate / toDate filtering for date-range cards.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssessmentDashboardService {

    private final SessionRepository sessionRepository;
    private final RegistrationRepository registrationRepository;
    private final AttendanceRepository attendanceRepository;
    private final AssessmentRepository       assessmentRepository;
    private final AssessmentAttemptRepository attemptRepository;
    private final CertificateRepository certificateRepository;

    @Transactional(readOnly = true)
    public DashboardStats getDashboardStats(LocalDate fromDate, LocalDate toDate) {
        log.info("[DASHBOARD] Stats fromDate={} toDate={}", fromDate, toDate);

        LocalDateTime from = fromDate != null
                ? fromDate.atStartOfDay()
                : LocalDateTime.of(2020, 1, 1, 0, 0);
        LocalDateTime to = toDate != null
                ? toDate.atTime(LocalTime.MAX)
                : LocalDateTime.now();

        return DashboardStats.builder()
                // Sessions
                .totalSessions(sessionRepository.count())
                .activeSessions(sessionRepository.countBySessionStatus(SessionStatus.ACTIVE))
                .completedSessions(sessionRepository.countBySessionStatus(SessionStatus.COMPLETED))
                // Registrations — BUG FIX #5: use count() from JpaRepository
                .totalRegistrations(registrationRepository.count())
                .recentRegistrations(registrationRepository.countByDateRange(from, to))
                // Attendance
                .totalPresent(attendanceRepository.countByStatus(AttendanceStatus.PRESENT))
                .totalAbsent(attendanceRepository.countByStatus(AttendanceStatus.ABSENT))
                // Assessments
                .totalAssessments(assessmentRepository.count())
                .activeAssessments(assessmentRepository.countByAssessmentStatus(AssessmentStatus.ACTIVE))
                // Results
                .totalPassed(attemptRepository.countByResult(AttemptResult.PASS))
                .totalFailed(attemptRepository.countByResult(AttemptResult.FAIL))
                .recentPassed(attemptRepository.countByResultAndDateRange(AttemptResult.PASS, from, to))
                .recentFailed(attemptRepository.countByResultAndDateRange(AttemptResult.FAIL, from, to))
                // Certificates — BUG FIX #5: use count() from JpaRepository
                .totalCertificates(certificateRepository.count())
                .build();
    }

    @Transactional(readOnly = true)
    public AssessmentAnalytics getAssessmentAnalytics(Long assessmentId) {
        long passed  = attemptRepository.countPassedByAssessmentId(assessmentId);
        long failed  = attemptRepository.countFailedByAssessmentId(assessmentId);
        long total   = passed + failed;

        Double avg     = attemptRepository.findAverageScoreByAssessmentId(assessmentId);
        Double highest = attemptRepository.findHighestScoreByAssessmentId(assessmentId);
        Double lowest  = attemptRepository.findLowestScoreByAssessmentId(assessmentId);

        double passRate = total > 0 ? (double) passed / total * 100.0 : 0.0;
        double failRate = total > 0 ? (double) failed / total * 100.0 : 0.0;

        return AssessmentAnalytics.builder()
                .assessmentId(assessmentId)
                .totalAttempts(total)
                .passed(passed)
                .failed(failed)
                .passRatePercent(round(passRate))
                .failRatePercent(round(failRate))
                .averageScore(avg     != null ? round(avg)     : 0.0)
                .highestScore(highest != null ? round(highest) : 0.0)
                .lowestScore(lowest   != null ? round(lowest)  : 0.0)
                .build();
    }

    private double round(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    // ── Response DTOs ─────────────────────────────────────────────────────────

    @Getter @Builder
    public static class DashboardStats {
        private long totalSessions;
        private long activeSessions;
        private long completedSessions;
        private long totalRegistrations;
        private long recentRegistrations;
        private long totalPresent;
        private long totalAbsent;
        private long totalAssessments;
        private long activeAssessments;
        private long totalPassed;
        private long totalFailed;
        private long recentPassed;
        private long recentFailed;
        private long totalCertificates;
    }

    @Getter @Builder
    public static class AssessmentAnalytics {
        private long   assessmentId;
        private long   totalAttempts;
        private long   passed;
        private long   failed;
        private double passRatePercent;
        private double failRatePercent;
        private double averageScore;
        private double highestScore;
        private double lowestScore;
    }
}

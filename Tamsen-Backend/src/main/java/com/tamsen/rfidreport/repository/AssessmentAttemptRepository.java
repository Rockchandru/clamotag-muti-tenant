package com.tamsen.rfidreport.repository;



import com.tamsen.rfidreport.enums.AttemptResult;
import com.tamsen.rfidreport.model.AssessmentAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AssessmentAttemptRepository extends JpaRepository<AssessmentAttempt, Long> {

    List<AssessmentAttempt> findByStudentIdAndAssessmentId(Long studentId, Long assessmentId);

    // BUG FIX #6: returns Optional — used only for finding the single IN_PROGRESS attempt.
    // FAIL attempts are found by listing all and filtering — see EvaluationEngine.
    Optional<AssessmentAttempt> findByStudentIdAndAssessmentIdAndResult(
            Long studentId, Long assessmentId, AttemptResult result);

    // BUG FIX #4: use :#{#result.name()} to pass enum correctly in JPQL string comparison
    @Query("""
            SELECT COALESCE(MAX(a.attemptNumber), 0)
            FROM AssessmentAttempt a
            WHERE a.student.id = :studentId AND a.assessment.id = :assessmentId
            """)
    int findMaxAttemptNumber(@Param("studentId") Long studentId,
                             @Param("assessmentId") Long assessmentId);

    boolean existsByStudentIdAndAssessmentIdAndResult(Long studentId, Long assessmentId, AttemptResult result);

    Page<AssessmentAttempt> findByAssessmentId(Long assessmentId, Pageable pageable);

    List<AssessmentAttempt> findByAssessmentId(Long assessmentId);

    List<AssessmentAttempt> findByStudentIdOrderByAttemptNumberDesc(Long studentId);

    // ── Dashboard Analytics ───────────────────────────────────────────────────

    long countByResult(AttemptResult result);

    @Query("SELECT COUNT(a) FROM AssessmentAttempt a WHERE a.result = :result AND a.submittedAt BETWEEN :from AND :to")
    long countByResultAndDateRange(@Param("result") AttemptResult result,
                                   @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);

    @Query("SELECT AVG(a.percentage) FROM AssessmentAttempt a WHERE a.assessment.id = :assessmentId AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.IN_PROGRESS AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.PENDING")
    Double findAverageScoreByAssessmentId(@Param("assessmentId") Long assessmentId);

    @Query("SELECT MAX(a.percentage) FROM AssessmentAttempt a WHERE a.assessment.id = :assessmentId AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.IN_PROGRESS AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.PENDING")
    Double findHighestScoreByAssessmentId(@Param("assessmentId") Long assessmentId);

    @Query("SELECT MIN(a.percentage) FROM AssessmentAttempt a WHERE a.assessment.id = :assessmentId AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.IN_PROGRESS AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.PENDING")
    Double findLowestScoreByAssessmentId(@Param("assessmentId") Long assessmentId);

    @Query("SELECT COUNT(a) FROM AssessmentAttempt a WHERE a.assessment.id = :assessmentId AND a.passFlag = true")
    long countPassedByAssessmentId(@Param("assessmentId") Long assessmentId);

    @Query("SELECT COUNT(a) FROM AssessmentAttempt a WHERE a.assessment.id = :assessmentId AND a.passFlag = false AND a.result <> com.tamsen.rfidreport.enums.AttemptResult.IN_PROGRESS")
    long countFailedByAssessmentId(@Param("assessmentId") Long assessmentId);


    /**
     * NEW: Returns the latest attempt for a student on a specific assessment.
     * Used by the recurring assessment scheduler.
     */
    @Query("""
        SELECT a
        FROM AssessmentAttempt a
        WHERE a.assessment.id = :assessmentId
          AND a.student.id = :studentId
        ORDER BY a.startedAt DESC
        """)
    Optional<AssessmentAttempt> findTopByAssessmentIdAndStudentIdOrderByStartedAtDesc(
            @Param("assessmentId") Long assessmentId,
            @Param("studentId") Long studentId);

    /**
     * NEW: Counts the number of attempts for a student on a specific assessment.
     * Used by the recurring assessment scheduler.
     */
    long countByAssessmentIdAndStudentId(Long assessmentId, Long studentId);
}

package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.enums.AssessmentStatus;
import com.tamsen.rfidreport.model.Assessment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    /**
     * Returns any assessment for the session.
     * Used internally for version management.
     */
    Optional<Assessment> findBySessionId(Long sessionId);

    /**
     * Returns the current (latest active) assessment version.
     * Used for student-facing and normal application flow.
     */
    Optional<Assessment> findBySessionIdAndIsCurrentVersionTrue(Long sessionId);

    /**
     * Checks whether a current assessment exists.
     */
    boolean existsBySessionIdAndIsCurrentVersionTrue(Long sessionId);

    /**
     * Checks whether any assessment exists for the session.
     */
    boolean existsBySessionId(Long sessionId);

    /**
     * Finds an assessment by its secure token.
     */
    Optional<Assessment> findBySecureToken(String secureToken);

    /**
     * Counts assessments by status.
     */
    long countByAssessmentStatus(AssessmentStatus status);

    /**
     * Returns all assessment versions for a session.
     * Latest version first.
     */
    List<Assessment> findBySessionIdOrderByVersionDesc(Long sessionId);

    /**
     * Returns the latest assessment version.
     * Used to determine the next version number.
     */
    Optional<Assessment> findTopBySessionIdOrderByVersionDesc(Long sessionId);

    /**
     * Returns a specific assessment version.
     */
    Optional<Assessment> findBySessionIdAndVersion(Long sessionId, Integer version);
}
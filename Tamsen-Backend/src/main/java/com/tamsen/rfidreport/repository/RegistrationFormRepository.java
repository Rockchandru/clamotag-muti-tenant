package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.RegistrationForm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RegistrationFormRepository extends JpaRepository<RegistrationForm, Long> {

    Optional<RegistrationForm> findBySessionId(Long sessionId);

    Optional<RegistrationForm> findBySessionIdAndIsCurrentVersionTrue(Long sessionId);

    boolean existsBySessionId(Long sessionId);

    boolean existsBySessionIdAndIsCurrentVersionTrue(Long sessionId);

    List<RegistrationForm> findBySessionIdOrderByVersionDesc(Long sessionId);

    Optional<RegistrationForm> findTopBySessionIdOrderByVersionDesc(Long sessionId);

    Optional<RegistrationForm> findBySessionIdAndVersion(Long sessionId, Integer version);

    @Query("SELECT f FROM RegistrationForm f " +
            "LEFT JOIN FETCH f.formFields " +
            "WHERE f.session.id = :sessionId")
    Optional<RegistrationForm> findBySessionIdWithFields(@Param("sessionId") Long sessionId);

    @Query("SELECT f FROM RegistrationForm f " +
            "LEFT JOIN FETCH f.formFields " +
            "WHERE f.id = :formId")
    Optional<RegistrationForm> findByIdWithFields(@Param("formId") Long formId);

    /** NEW: current version with fields loaded — used by findBySessionId after versioning */
    @Query("SELECT f FROM RegistrationForm f " +
            "LEFT JOIN FETCH f.formFields " +
            "WHERE f.session.id = :sessionId AND f.isCurrentVersion = true")
    Optional<RegistrationForm> findCurrentVersionBySessionIdWithFields(@Param("sessionId") Long sessionId);
}
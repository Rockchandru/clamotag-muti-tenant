package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.model.CertificateTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CertificateTemplateRepository extends JpaRepository<CertificateTemplate, Long> {

    Optional<CertificateTemplate> findFirstByIsActiveTrueOrderByCreatedAtDesc();



    /** Active GLOBAL template (sessionId IS NULL). Used as the fallback. */
    Optional<CertificateTemplate> findFirstByIsActiveTrueAndSessionIdIsNullOrderByCreatedAtDesc();

    /** Active template scoped to one specific session. */
    Optional<CertificateTemplate> findFirstBySessionIdAndIsActiveTrueOrderByCreatedAtDesc(Long sessionId);

    /** All templates that belong to one session (for the management UI list). */
    List<CertificateTemplate> findBySessionIdOrderByCreatedAtDesc(Long sessionId);

    /** All global templates (for the management UI list). */
    List<CertificateTemplate> findBySessionIdIsNullOrderByCreatedAtDesc();


}

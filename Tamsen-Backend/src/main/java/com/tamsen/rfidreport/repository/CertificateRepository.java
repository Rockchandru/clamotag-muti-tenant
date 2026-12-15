package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Certificate;
import com.tamsen.rfidreport.model.CertificateTemplate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CertificateRepository extends JpaRepository<Certificate, Long> {

    Optional<Certificate> findByCertificateNumber(String certificateNumber);

    Optional<Certificate> findByAttemptId(Long attemptId);

    boolean existsByAttemptId(Long attemptId);

    // BUG FIX #1: removed invalid countAll() — use JpaRepository.count() directly

    /** Returns the most recently created certificate — used for sequential numbering */
    @Query("SELECT c FROM Certificate c ORDER BY c.id DESC")
    List<Certificate> findLatestCertificate(Pageable pageable);


}

package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.model.Registration;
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
public interface RegistrationRepository extends JpaRepository<Registration, Long> {

    Optional<Registration> findByStudentIdAndSessionId(Long studentId, Long sessionId);

    boolean existsByStudentIdAndSessionId(Long studentId, Long sessionId);

    // Used for duplicate email check during registration
    @Query("SELECT COUNT(r) > 0 FROM Registration r WHERE LOWER(r.student.email) = LOWER(:email) AND r.session.id = :sessionId")
    boolean existsByStudentEmailAndSessionId(@Param("email") String email, @Param("sessionId") Long sessionId);

    @Query("SELECT COUNT(r) FROM Registration r WHERE r.session.id = :sessionId")
    long countBySessionId(@Param("sessionId") Long sessionId);

    List<Registration> findBySessionId(Long sessionId);

    Page<Registration> findBySessionId(Long sessionId, Pageable pageable);

    // BUG FIX #2: removed invalid countAll() — use JpaRepository.count() directly

    // BUG FIX #13: DB-level employee ID duplicate check instead of in-memory scan
    @Query("""
            SELECT COUNT(r) > 0 FROM Registration r
            WHERE r.session.id = :sessionId
              AND JSON_UNQUOTE(JSON_EXTRACT(r.formDataJson, '$.employeeId')) = :employeeId
            """)
    boolean existsBySessionIdAndEmployeeId(@Param("sessionId") Long sessionId,
                                           @Param("employeeId") String employeeId);

    @Query("""
            SELECT COUNT(r) FROM Registration r
            WHERE r.registeredAt BETWEEN :from AND :to
            """)
    long countByDateRange(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}

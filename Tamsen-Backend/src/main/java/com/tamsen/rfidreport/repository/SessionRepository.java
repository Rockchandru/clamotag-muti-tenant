package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.enums.SessionStatus;
import com.tamsen.rfidreport.model.Session;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface SessionRepository extends JpaRepository<Session, Long> {

    Optional<Session> findBySessionCode(String sessionCode);

    boolean existsBySessionCode(String sessionCode);

    Page<Session> findBySessionStatus(SessionStatus status, Pageable pageable);

    @Query("""
            SELECT s FROM Session s
            WHERE (:status IS NULL OR s.sessionStatus = :status)
              AND (:fromDate IS NULL OR s.sessionDate >= :fromDate)
              AND (:toDate IS NULL OR s.sessionDate <= :toDate)
              AND (:keyword IS NULL OR LOWER(s.sessionName) LIKE LOWER(CONCAT('%',:keyword,'%'))
                   OR LOWER(s.sessionCode) LIKE LOWER(CONCAT('%',:keyword,'%')))
            """)
    Page<Session> searchSessions(@Param("status") SessionStatus status,
                                 @Param("fromDate") LocalDate fromDate,
                                 @Param("toDate") LocalDate toDate,
                                 @Param("keyword") String keyword,
                                 Pageable pageable);

    // ── Dashboard counts ──────────────────────────────────────────────────────

    long countBySessionStatus(SessionStatus status);

    @Query("SELECT COUNT(s) FROM Session s WHERE s.sessionDate BETWEEN :from AND :to")
    long countByDateRange(@Param("from") LocalDate from, @Param("to") LocalDate to);

    List<Session> findBySessionStatusIn(List<SessionStatus> statuses);
}

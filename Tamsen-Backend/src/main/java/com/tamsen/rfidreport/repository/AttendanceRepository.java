package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.enums.AttendanceStatus;
import com.tamsen.rfidreport.model.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByStudentIdAndSessionId(Long studentId, Long sessionId);

    boolean existsByStudentIdAndSessionId(Long studentId, Long sessionId);

    List<Attendance> findBySessionId(Long sessionId);

    List<Attendance> findBySessionIdAndAttendanceStatus(Long sessionId, AttendanceStatus status);

    @Query("SELECT COUNT(a) FROM Attendance a WHERE a.session.id = :sessionId AND a.attendanceStatus = :status")
    long countBySessionIdAndStatus(@Param("sessionId") Long sessionId,
                                   @Param("status") AttendanceStatus status);

    @Query("SELECT COUNT(a) FROM Attendance a WHERE a.attendanceStatus = :status")
    long countByStatus(@Param("status") AttendanceStatus status);

    /**
     * Used by assessment activation gate: all attendance must be marked.
     */
    @Query("""
            SELECT COUNT(r) FROM Registration r
            WHERE r.session.id = :sessionId
              AND r.student.id NOT IN (
                  SELECT a.student.id FROM Attendance a WHERE a.session.id = :sessionId
              )
            """)
    long countUnmarkedAttendance(@Param("sessionId") Long sessionId);
}

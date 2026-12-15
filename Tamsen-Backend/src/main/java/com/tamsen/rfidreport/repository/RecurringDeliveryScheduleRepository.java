package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.enums.ScheduleStatus;
import com.tamsen.rfidreport.model.RecurringDeliverySchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface RecurringDeliveryScheduleRepository extends JpaRepository<RecurringDeliverySchedule, Long> {

    List<RecurringDeliverySchedule> findByStatus(ScheduleStatus status);

    List<RecurringDeliverySchedule> findBySessionId(Long sessionId);

    Optional<RecurringDeliverySchedule> findBySessionIdAndStudentId(Long sessionId, Long studentId);

    boolean existsBySessionIdAndStudentId(Long sessionId, Long studentId);

    @Modifying
    @Query("UPDATE RecurringDeliverySchedule r SET r.status = 'STOPPED' WHERE r.sessionId = :sessionId AND r.status = 'ACTIVE'")
    void stopAllActiveForSession(@Param("sessionId") Long sessionId);

    long countBySessionIdAndStatus(Long sessionId, ScheduleStatus status);
}
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.dto.RoomRollupAggregateRow;
import com.tamsen.rfidreport.model.ReportRoomDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;

@Repository
public interface ReportRoomDailySummaryRepository extends JpaRepository<ReportRoomDailySummary, Long> {

    /** Single date, single location — fast path, matches original per-day room report. */
    List<ReportRoomDailySummary> findByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    /** Single date, all locations for client (location = "All"). */
    List<ReportRoomDailySummary> findByClientCodeAndReportDate(
            String clientCode, LocalDate reportDate);

    /** Scoped to one employee (used for the employee-filter search box). */
    List<ReportRoomDailySummary> findByClientCodeAndLocationAndEmployeeIdAndReportDate(
            String clientCode, String location, String employeeId, LocalDate reportDate);

    /**
     * Date-range aggregation for Room Report — GROUP BY employee+room, SUM
     * minutes/actualPunch, MIN/MAX punch times across every day in range.
     * One query regardless of how many days are requested.
     */
    @Query("SELECT new com.tamsen.rfidreport.dto.RoomRollupAggregateRow(" +
            "r.clientCode, r.employeeId, MAX(r.employeeName), MAX(r.designation), r.roomNo, " +
            "MIN(r.firstPunch), MAX(r.lastPunch), " +
            "MAX(r.allPunch), SUM(r.actualPunch), SUM(r.totalMinutes), " +
            "MAX(r.expectedPunch), MAX(r.intervalMinutes)) " +
            "FROM ReportRoomDailySummary r " +
            "WHERE r.clientCode = :clientCode " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND (:employeeId IS NULL OR r.employeeId = :employeeId) " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "GROUP BY r.clientCode, r.employeeId, r.roomNo")
    List<RoomRollupAggregateRow> aggregateRange(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("employeeId") String employeeId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    @Query("SELECT new com.tamsen.rfidreport.dto.RoomRollupAggregateRow(" +
            "r.clientCode, r.employeeId, MAX(r.employeeName), MAX(r.designation), r.roomNo, " +
            "MIN(r.firstPunch), MAX(r.lastPunch), " +
            "MAX(r.allPunch), SUM(r.actualPunch), SUM(r.totalMinutes), " +
            "MAX(r.expectedPunch), MAX(r.intervalMinutes)) " +
            "FROM ReportRoomDailySummary r " +
            "WHERE r.clientCode IN :clientCodes " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND (:employeeId IS NULL OR r.employeeId = :employeeId) " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "GROUP BY r.clientCode, r.employeeId, r.roomNo " +
            "ORDER BY r.clientCode, r.employeeId, r.roomNo")
    List<RoomRollupAggregateRow> aggregateRangePage(
            @Param("clientCodes") List<String> clientCodes,
            @Param("location") String location,
            @Param("employeeId") String employeeId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);

    @Query("SELECT COUNT(DISTINCT CONCAT(CONCAT(CONCAT(r.clientCode, '|'), r.employeeId), CONCAT('|', r.roomNo))) " +
            "FROM ReportRoomDailySummary r " +
            "WHERE r.clientCode IN :clientCodes " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND (:employeeId IS NULL OR r.employeeId = :employeeId) " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate")
    long countAggregateRange(
            @Param("clientCodes") List<String> clientCodes,
            @Param("location") String location,
            @Param("employeeId") String employeeId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    /**
     * Same aggregation, but filtered by a designation list — powers
     * Designation Room Report. Reuses the SAME table as Room Report.
     */
    @Query("SELECT new com.tamsen.rfidreport.dto.RoomRollupAggregateRow(" +
            "r.clientCode, r.employeeId, MAX(r.employeeName), MAX(r.designation), r.roomNo, " +
            "MIN(r.firstPunch), MAX(r.lastPunch), " +
            "MAX(r.allPunch), SUM(r.actualPunch), SUM(r.totalMinutes), " +
            "MAX(r.expectedPunch), MAX(r.intervalMinutes)) " +
            "FROM ReportRoomDailySummary r " +
            "WHERE r.clientCode = :clientCode " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND (:employeeId IS NULL OR r.employeeId = :employeeId) " +
            "  AND (:designationCsv IS NULL OR UPPER(r.designation) IN :designationList) " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "GROUP BY r.clientCode, r.employeeId, r.roomNo")
    List<RoomRollupAggregateRow> aggregateRangeByDesignation(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("employeeId") String employeeId,
            @Param("designationCsv") String designationCsv,
            @Param("designationList") List<String> designationList,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    /** Distinct designations already present in the rollup — powers the frontend filter dropdown. */
    @Query("SELECT DISTINCT r.designation FROM ReportRoomDailySummary r " +
            "WHERE r.clientCode = :clientCode AND r.designation IS NOT NULL AND r.designation <> ''")
    List<String> findDistinctDesignations(@Param("clientCode") String clientCode);

    boolean existsByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportRoomDailySummary r WHERE r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    void deleteExisting(@Param("clientCode") String clientCode,
                        @Param("location") String location,
                        @Param("reportDate") LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportRoomDailySummary r WHERE r.reportDate < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);
}

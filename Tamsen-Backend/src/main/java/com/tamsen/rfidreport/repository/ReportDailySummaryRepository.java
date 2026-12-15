package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.dto.RollupAggregateRow;
import com.tamsen.rfidreport.model.ReportDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface ReportDailySummaryRepository extends JpaRepository<ReportDailySummary, Long> {

    /** Single date, single location — fast path for "today" / single-day requests. */
    List<ReportDailySummary> findByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    /** Single date, ALL locations for this client (location = "All" case). */
    List<ReportDailySummary> findByClientCodeAndReportDate(
            String clientCode, LocalDate reportDate);

    /**
     * Date-range aggregation — GROUP BY employee, SUM across every day
     * in [fromDate, toDate]. No matter how many days are requested,
     * this is ONE indexed query. location = null means "all locations".
     */
    @Query("SELECT new com.tamsen.rfidreport.dto.RollupAggregateRow(" +
            "r.clientCode, r.employeeId, MAX(r.employeeName), MAX(r.designation), " +
            "SUM(r.towerA), SUM(r.towerB), SUM(r.towerC), SUM(r.towerD), SUM(r.towerE), " +
            "SUM(r.totalPunch), SUM(r.expectedPunch), SUM(r.missingPunch), SUM(r.rawCount)) " +
            "FROM ReportDailySummary r " +
            "WHERE r.clientCode = :clientCode " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "GROUP BY r.clientCode, r.employeeId")
    List<RollupAggregateRow> aggregateRange(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    /** Same as aggregateRange but scoped to one employee — used by /employee-report. */
    @Query("SELECT new com.tamsen.rfidreport.dto.RollupAggregateRow(" +
            "r.clientCode, r.employeeId, MAX(r.employeeName), MAX(r.designation), " +
            "SUM(r.towerA), SUM(r.towerB), SUM(r.towerC), SUM(r.towerD), SUM(r.towerE), " +
            "SUM(r.totalPunch), SUM(r.expectedPunch), SUM(r.missingPunch), SUM(r.rawCount)) " +
            "FROM ReportDailySummary r " +
            "WHERE r.clientCode = :clientCode " +
            "  AND (:location IS NULL OR r.location = :location) " +
            "  AND r.employeeId = :employeeId " +
            "  AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "GROUP BY r.clientCode, r.employeeId")
    List<RollupAggregateRow> aggregateRangeForEmployee(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("employeeId") String employeeId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    boolean existsByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportDailySummary r WHERE r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    void deleteExisting(@Param("clientCode") String clientCode,
                        @Param("location") String location,
                        @Param("reportDate") LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportDailySummary r WHERE r.reportDate < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);
}

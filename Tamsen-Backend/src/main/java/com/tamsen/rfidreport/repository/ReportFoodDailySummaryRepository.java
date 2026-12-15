package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.ReportFoodDailySummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface ReportFoodDailySummaryRepository extends JpaRepository<ReportFoodDailySummary, Long> {

    List<ReportFoodDailySummary> findByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Query("SELECT r FROM ReportFoodDailySummary r WHERE " +
            "r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    List<ReportFoodDailySummary> findInScopeByLocationAndReportDate(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("reportDate") LocalDate reportDate);

    List<ReportFoodDailySummary> findByClientCodeAndReportDate(
            String clientCode, LocalDate reportDate);

    @Query(value = "SELECT r FROM ReportFoodDailySummary r " +
            "WHERE r.clientCode IN :clientCodes " +
            "AND r.location = :location " +
            "AND r.reportDate BETWEEN :fromDate AND :toDate " +
            "AND r.reportDate = (SELECT MIN(r2.reportDate) FROM ReportFoodDailySummary r2 " +
            "  WHERE r2.clientCode = r.clientCode " +
            "  AND r2.location = r.location " +
            "  AND r2.employeeId = r.employeeId " +
            "  AND r2.reportDate BETWEEN :fromDate AND :toDate) " +
            "ORDER BY r.location, r.clientCode, r.employeeId",
            countQuery = "SELECT COUNT(r) FROM ReportFoodDailySummary r " +
                    "WHERE r.clientCode IN :clientCodes " +
                    "AND r.location = :location " +
                    "AND r.reportDate BETWEEN :fromDate AND :toDate " +
                    "AND r.reportDate = (SELECT MIN(r2.reportDate) FROM ReportFoodDailySummary r2 " +
                    "  WHERE r2.clientCode = r.clientCode " +
                    "  AND r2.location = r.location " +
                    "  AND r2.employeeId = r.employeeId " +
                    "  AND r2.reportDate BETWEEN :fromDate AND :toDate)")
    Page<ReportFoodDailySummary> findFirstInScopeByDateRange(
            @Param("clientCodes") List<String> clientCodes,
            @Param("location") String location,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);

    boolean existsByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportFoodDailySummary r WHERE r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    void deleteExisting(@Param("clientCode") String clientCode,
                        @Param("location") String location,
                        @Param("reportDate") LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportFoodDailySummary r WHERE r.reportDate < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);
}

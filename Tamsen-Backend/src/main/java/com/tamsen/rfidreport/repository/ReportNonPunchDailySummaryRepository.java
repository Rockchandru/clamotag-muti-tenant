package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.ReportNonPunchDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface ReportNonPunchDailySummaryRepository extends JpaRepository<ReportNonPunchDailySummary, Long> {

    /** Single date, single location — the normal lookup for the report page. */
    List<ReportNonPunchDailySummary> findByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Query("SELECT r FROM ReportNonPunchDailySummary r WHERE " +
            "r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    List<ReportNonPunchDailySummary> findInScopeByLocationAndReportDate(
            @Param("clientCode") String clientCode,
            @Param("location") String location,
            @Param("reportDate") LocalDate reportDate);

    /** Single date, ALL locations for client (location = "All" case). */
    List<ReportNonPunchDailySummary> findByClientCodeAndReportDate(
            String clientCode, LocalDate reportDate);

    boolean existsByClientCodeAndLocationAndReportDate(
            String clientCode, String location, LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportNonPunchDailySummary r WHERE r.clientCode = :clientCode " +
            "AND r.location = :location AND r.reportDate = :reportDate")
    void deleteExisting(@Param("clientCode") String clientCode,
                        @Param("location") String location,
                        @Param("reportDate") LocalDate reportDate);

    @Modifying
    @Transactional
    @Query("DELETE FROM ReportNonPunchDailySummary r WHERE r.reportDate < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);
}

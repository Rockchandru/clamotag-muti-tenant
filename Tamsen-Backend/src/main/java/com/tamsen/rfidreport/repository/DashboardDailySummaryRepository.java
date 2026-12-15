package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.DashboardDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface DashboardDailySummaryRepository extends JpaRepository<DashboardDailySummary, Long> {

    // single-day fast path (this row alone IS the "today" snapshot)
    Optional<DashboardDailySummary> findByClientCodeAndSummaryDate(String clientCode, LocalDate summaryDate);

    // cheap existence check used by the backfill loop so it doesn't
    // recompute days that are already built (Medium: "backfill rebuilding
    // existing rows")
    boolean existsByClientCodeAndSummaryDate(String clientCode, LocalDate summaryDate);

    // range path - all rows between start/end, ascending so "last" = latest day
    List<DashboardDailySummary> findByClientCodeAndSummaryDateBetweenOrderBySummaryDateAsc(
            String clientCode, LocalDate start, LocalDate end);

    // which dates already have a row, so the service can figure out what's
    // missing and backfill only those
    @Query("SELECT d.summaryDate FROM DashboardDailySummary d " +
            "WHERE d.clientCode = :clientCode AND d.summaryDate BETWEEN :start AND :end")
    List<LocalDate> findExistingDates(@Param("clientCode") String clientCode,
                                      @Param("start") LocalDate start,
                                      @Param("end") LocalDate end);

    // fast SUM of the additive columns for a range - a handful of indexed
    // rows in, a typed projection out (Medium: "Object[] projection")
    @Query("SELECT COALESCE(SUM(d.totalPunches), 0) as totalPunches, " +
            "       COALESCE(SUM(d.staffIn), 0) as staffIn, " +
            "       COALESCE(SUM(d.staffOut), 0) as staffOut, " +
            "       COALESCE(SUM(d.lateStaff), 0) as lateStaff, " +
            "       COUNT(d) as dayCount " +
            "FROM DashboardDailySummary d " +
            "WHERE d.clientCode = :clientCode AND d.summaryDate BETWEEN :start AND :end")
    RangeSumProjection sumRange(@Param("clientCode") String clientCode,
                                @Param("start") LocalDate start,
                                @Param("end") LocalDate end);
}
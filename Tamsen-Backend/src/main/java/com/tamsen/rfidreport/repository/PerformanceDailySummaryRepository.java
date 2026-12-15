package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.PerformanceDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface PerformanceDailySummaryRepository extends JpaRepository<PerformanceDailySummary, Long> {

    /** Window read used by the parity harness and (Phase 7+) the rollup-backed APIs. */
    List<PerformanceDailySummary> findByClientCodeAndPerformanceDateBetween(
            String clientCode, LocalDate from, LocalDate to);

    /** Scheduler idempotency: an existing (client, employee, date) row is updated, never duplicated. */
    Optional<PerformanceDailySummary> findByClientCodeAndEmployeeNoAndPerformanceDate(
            String clientCode, String employeeNo, LocalDate performanceDate);

    boolean existsByClientCodeAndEmployeeNoAndPerformanceDate(
            String clientCode, String employeeNo, LocalDate performanceDate);

    /** Startup backfill skip helper. */
    boolean existsByClientCodeAndPerformanceDate(String clientCode, LocalDate performanceDate);

    /** Race-safe upsert: re-fetch + update when the unique key is contended (mirrors DashboardDailyRollupService). */
    @Modifying
    @Query("DELETE FROM PerformanceDailySummary p WHERE p.clientCode = :clientCode " +
            "AND p.employeeNo = :employeeNo AND p.performanceDate = :performanceDate")
    void deleteExisting(@Param("clientCode") String clientCode,
                        @Param("employeeNo") String employeeNo,
                        @Param("performanceDate") LocalDate performanceDate);

    /** Clean rebuild helper: wipe a whole client+date before the refresh-window rebuild. */
    @Modifying
    @Query("DELETE FROM PerformanceDailySummary p WHERE p.clientCode = :clientCode " +
            "AND p.performanceDate = :performanceDate")
    int deleteForClientAndDate(@Param("clientCode") String clientCode,
                               @Param("performanceDate") LocalDate performanceDate);

    /** Retention cleanup (default 120 days). */
    @Modifying
    @Query("DELETE FROM PerformanceDailySummary p WHERE p.performanceDate < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);

    // ======================================================================
    //  PHASE 9 — DB-LEVEL PAGINATION (report.md §15.8)
    //  The DB does ORDER BY + ROW_NUMBER + rn BETWEEN.  Java never materialises
    //  the full employee list just to slice a page.
    // ======================================================================

    /**
     * Top Performing Staff page.  Columns:
     * [0]=employee_no [1]=name [2]=designation [3]=location
     * [4]=actual_punch [5]=present_days [6]=per_day_expected [7]=interval_minutes
     * [8]=score [9]=rank.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.*," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score" +
            "  FROM emp e" +
            ")," +
            "withNorm AS (" +
            "  SELECT s.employee_no, s.name, s.designation, s.location," +
            "         s.actual_punch, s.present_days, s.per_day_expected, s.interval_minutes, s.score," +
            "         CASE WHEN s.designation IS NULL OR TRIM(s.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(s.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM scored s" +
            ")," +
            "filtered AS (" +
            "  SELECT n.employee_no, n.name, n.designation, n.location," +
            "         n.actual_punch, n.present_days, n.per_day_expected, n.interval_minutes, n.score" +
            "  FROM withNorm n" +
            "  WHERE n.score >= 40.0" +
            "    AND n.norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')" +
            ")" +
            "SELECT x.employee_no, x.name, x.designation, x.location," +
            "       x.actual_punch, x.present_days, x.per_day_expected, x.interval_minutes, x.score," +
            "       x.rn AS `rank`" +
            " FROM (SELECT f.*, ROW_NUMBER() OVER (ORDER BY f.score DESC, LOWER(f.name) ASC, f.name ASC, f.employee_no ASC) AS rn" +
            "       FROM filtered f) x" +
            " WHERE x.rn BETWEEN :startRank AND :endRank" +
            " ORDER BY x.rn")
    List<Object[]> findTopPage(@Param("client") String client,
                               @Param("fromDate") LocalDate fromDate,
                               @Param("toDate") LocalDate toDate,
                               @Param("location") String location,
                               @Param("windowDays") int windowDays,
                               @Param("startRank") int startRank,
                               @Param("endRank") int endRank);

    /**
     * Low Performing Staff page.  Same columns as findTopPage.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.*," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score" +
            "  FROM emp e" +
            ")," +
            "withNorm AS (" +
            "  SELECT s.employee_no, s.name, s.designation, s.location," +
            "         s.actual_punch, s.present_days, s.per_day_expected, s.interval_minutes, s.score," +
            "         CASE WHEN s.designation IS NULL OR TRIM(s.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(s.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM scored s" +
            ")," +
            "filtered AS (" +
            "  SELECT n.employee_no, n.name, n.designation, n.location," +
            "         n.actual_punch, n.present_days, n.per_day_expected, n.interval_minutes, n.score" +
            "  FROM withNorm n" +
            "  WHERE n.score < 40.0" +
            "    AND n.norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')" +
            ")" +
            "SELECT x.employee_no, x.name, x.designation, x.location," +
            "       x.actual_punch, x.present_days, x.per_day_expected, x.interval_minutes, x.score," +
            "       x.rn AS `rank`" +
            " FROM (SELECT f.*, ROW_NUMBER() OVER (ORDER BY f.score ASC, LOWER(f.name) ASC, f.name ASC, f.employee_no ASC) AS rn" +
            "       FROM filtered f) x" +
            " WHERE x.rn BETWEEN :startRank AND :endRank" +
            " ORDER BY x.rn")
    List<Object[]> findLowPage(@Param("client") String client,
                               @Param("fromDate") LocalDate fromDate,
                               @Param("toDate") LocalDate toDate,
                               @Param("location") String location,
                               @Param("windowDays") int windowDays,
                               @Param("startRank") int startRank,
                               @Param("endRank") int endRank);

    /**
     * Top view summary over the FULL filtered set (not the page).
     * Columns: [0]=total [1]=active [2]=absent [3]=avg_score [4]=total_compliant.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.*," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score" +
            "  FROM emp e" +
            ")," +
            "withNorm AS (" +
            "  SELECT s.employee_no, s.name, s.designation, s.location," +
            "         s.actual_punch, s.present_days, s.per_day_expected, s.interval_minutes, s.score," +
            "         CASE WHEN s.designation IS NULL OR TRIM(s.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(s.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM scored s" +
            ")," +
            "filtered AS (" +
            "  SELECT n.actual_punch, n.score" +
            "  FROM withNorm n" +
            "  WHERE n.score >= 40.0" +
            "    AND n.norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')" +
            ")" +
            "SELECT COUNT(*) AS total_employees," +
            "       COALESCE(SUM(CASE WHEN actual_punch > 0 THEN 1 ELSE 0 END), 0) AS active_employees," +
            "       COALESCE(SUM(CASE WHEN actual_punch = 0 THEN 1 ELSE 0 END), 0) AS absent_employees," +
            "       CAST(AVG(CAST(score AS DECIMAL(18,4))) AS DOUBLE) AS avg_score," +
            "       COALESCE(SUM(CASE WHEN score >= 50.0 THEN 1 ELSE 0 END), 0) AS total_compliant" +
            " FROM filtered")
    List<Object[]> findTopSummary(@Param("client") String client,
                                  @Param("fromDate") LocalDate fromDate,
                                  @Param("toDate") LocalDate toDate,
                                  @Param("location") String location,
                                  @Param("windowDays") int windowDays);

    /**
     * Low view summary.  Same columns as findTopSummary.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.*," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score" +
            "  FROM emp e" +
            ")," +
            "withNorm AS (" +
            "  SELECT s.employee_no, s.name, s.designation, s.location," +
            "         s.actual_punch, s.present_days, s.per_day_expected, s.interval_minutes, s.score," +
            "         CASE WHEN s.designation IS NULL OR TRIM(s.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(s.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM scored s" +
            ")," +
            "filtered AS (" +
            "  SELECT n.actual_punch, n.score" +
            "  FROM withNorm n" +
            "  WHERE n.score < 40.0" +
            "    AND n.norm_designation NOT IN ('OUT SOURCE', 'OUTSOURCE')" +
            ")" +
            "SELECT COUNT(*) AS total_employees," +
            "       COALESCE(SUM(CASE WHEN actual_punch > 0 THEN 1 ELSE 0 END), 0) AS active_employees," +
            "       COALESCE(SUM(CASE WHEN actual_punch = 0 THEN 1 ELSE 0 END), 0) AS absent_employees," +
            "       CAST(AVG(CAST(score AS DECIMAL(18,4))) AS DOUBLE) AS avg_score," +
            "       COALESCE(SUM(CASE WHEN score >= 50.0 THEN 1 ELSE 0 END), 0) AS total_compliant" +
            " FROM filtered")
    List<Object[]> findLowSummary(@Param("client") String client,
                                  @Param("fromDate") LocalDate fromDate,
                                  @Param("toDate") LocalDate toDate,
                                  @Param("location") String location,
                                  @Param("windowDays") int windowDays);

    /**
     * Role Compliance page (all designations, including OutSource).
     * Columns: [0]=designation [1]=total [2]=compliant [3]=avg_score [4]=interval_minutes
     * [5]=compliance_percent [6]=rank.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.employee_no, e.name, e.designation, e.location, e.actual_punch, e.present_days," +
            "         e.per_day_expected, e.interval_minutes," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score," +
            "         CASE WHEN e.designation IS NULL OR TRIM(e.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(e.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM emp e" +
            ")," +
            "roles AS (" +
            "  SELECT s.norm_designation AS designation," +
            "         COUNT(*) AS total_employees," +
            "         COALESCE(SUM(CASE WHEN s.score >= 50.0 THEN 1 ELSE 0 END), 0) AS compliant_employees," +
            "         ROUND(AVG(CAST(s.score AS DECIMAL(18,4))), 2) AS avg_score," +
            "         MAX(s.interval_minutes) AS interval_minutes" +
            "  FROM scored s" +
            "  GROUP BY s.norm_designation" +
            ")" +
            "SELECT x.designation, x.total_employees, x.compliant_employees, x.avg_score, x.interval_minutes," +
            "       ROUND(LEAST(100.0, CAST(x.compliant_employees AS DOUBLE) * 100.0 / CAST(x.total_employees AS DOUBLE)), 2) AS compliance_percent," +
            "       x.rn AS `rank`" +
            " FROM (SELECT r.*, ROW_NUMBER() OVER (" +
            "         ORDER BY r.total_employees DESC," +
            "           ROUND(LEAST(100.0, CAST(r.compliant_employees AS DOUBLE) * 100.0 / CAST(r.total_employees AS DOUBLE)), 2) DESC," +
            "           r.designation ASC) AS rn" +
            "       FROM roles r) x" +
            " WHERE x.rn BETWEEN :startRank AND :endRank" +
            " ORDER BY x.rn")
    List<Object[]> findCompliancePage(@Param("client") String client,
                                      @Param("fromDate") LocalDate fromDate,
                                      @Param("toDate") LocalDate toDate,
                                      @Param("location") String location,
                                      @Param("windowDays") int windowDays,
                                      @Param("startRank") int startRank,
                                      @Param("endRank") int endRank);

    /**
     * Compliance summary over ALL roles.
     * Columns: [0]=total_employees [1]=compliant [2]=non_compliant [3]=avg_score.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.employee_no, e.name, e.designation, e.location, e.actual_punch, e.present_days," +
            "         e.per_day_expected, e.interval_minutes," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score," +
            "         CASE WHEN e.designation IS NULL OR TRIM(e.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(e.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM emp e" +
            ")," +
            "roles AS (" +
            "  SELECT s.norm_designation AS designation," +
            "         COUNT(*) AS total_employees," +
            "         COALESCE(SUM(CASE WHEN s.score >= 50.0 THEN 1 ELSE 0 END), 0) AS compliant_employees," +
            "         ROUND(AVG(CAST(s.score AS DECIMAL(18,4))), 2) AS avg_score," +
            "         MAX(s.interval_minutes) AS interval_minutes" +
            "  FROM scored s" +
            "  GROUP BY s.norm_designation" +
            ")" +
            "SELECT COALESCE(SUM(r.total_employees), 0) AS total_employees," +
            "       COALESCE(SUM(r.compliant_employees), 0) AS compliant_employees," +
            "       COALESCE(SUM(r.total_employees - r.compliant_employees), 0) AS non_compliant_employees," +
            "       CAST(AVG(r.avg_score) AS DOUBLE) AS avg_score" +
            " FROM roles r")
    List<Object[]> findComplianceSummary(@Param("client") String client,
                                         @Param("fromDate") LocalDate fromDate,
                                         @Param("toDate") LocalDate toDate,
                                         @Param("location") String location,
                                         @Param("windowDays") int windowDays);

    /**
     * Number of role rows for the compliance view (PagedResponse.totalRecords).
     * Columns: [0]=role_count.
     */
    @Query(nativeQuery = true, value =
            "WITH pre AS (" +
            "  SELECT pd.employee_no AS employee_no, pd.name AS name, pd.designation AS designation," +
            "         pd.location AS location, pd.actual_punch AS actual_punch," +
            "         CASE WHEN pd.present_flag THEN 1 ELSE 0 END AS present_mark," +
            "         pd.expected_punch AS expected_punch, pd.interval_minutes AS interval_minutes," +
            "         ROW_NUMBER() OVER (PARTITION BY pd.employee_no" +
            "                            ORDER BY pd.performance_date ASC, pd.id ASC) AS rn" +
            "  FROM performance_daily pd" +
            "  WHERE pd.client_code = :client AND pd.performance_date BETWEEN :fromDate AND :toDate" +
            "    AND (:location IS NULL OR :location = '' OR UPPER(TRIM(pd.location)) = UPPER(TRIM(:location)))" +
            ")," +
            "emp AS (" +
            "  SELECT employee_no, MAX(CASE WHEN rn = 1 THEN name END) AS name," +
            "         MAX(CASE WHEN rn = 1 THEN designation END) AS designation," +
            "         MAX(CASE WHEN rn = 1 THEN location END) AS location," +
            "         SUM(actual_punch) AS actual_punch, SUM(present_mark) AS present_days," +
            "         MAX(expected_punch) AS per_day_expected, MAX(interval_minutes) AS interval_minutes" +
            "  FROM pre" +
            "  GROUP BY employee_no" +
            ")," +
            "scored AS (" +
            "  SELECT e.employee_no, e.name, e.designation, e.location, e.actual_punch, e.present_days," +
            "         e.per_day_expected, e.interval_minutes," +
            "         ROUND(LEAST(100.0, CAST(e.actual_punch AS DOUBLE) * 100.0 / CAST(e.per_day_expected * :windowDays AS DOUBLE)), 2) AS score," +
            "         CASE WHEN e.designation IS NULL OR TRIM(e.designation) = '' THEN 'UNKNOWN'" +
            "              ELSE REPLACE(REPLACE(REPLACE(UPPER(TRIM(REPLACE(e.designation,'-',' '))),'  ',' '),'  ',' '),'  ',' ')" +
            "         END AS norm_designation" +
            "  FROM emp e" +
            ")" +
            "SELECT COUNT(DISTINCT s.norm_designation) AS role_count FROM scored s")
    List<Object[]> countComplianceView(@Param("client") String client,
                                       @Param("fromDate") LocalDate fromDate,
                                       @Param("toDate") LocalDate toDate,
                                       @Param("location") String location,
                                       @Param("windowDays") int windowDays);
}

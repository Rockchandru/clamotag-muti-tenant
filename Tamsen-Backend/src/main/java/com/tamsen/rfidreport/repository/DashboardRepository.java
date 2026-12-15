package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.EmployeeSwipe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

/**
 * DashboardRepository — FIXED + OPTIMISED
 *
 * KEY FIXES vs previous version:
 *
 *  1. findLocationOverview — now accepts :targetDate param.
 *     The CTE uses that date directly instead of MAX(date) per location,
 *     which was the root cause of 0-values for KKD / MVL / PVM.
 *     If caller passes NULL the query falls back to the overall latest date.
 *
 *  2. getTotalActiveDevices / getTotalDeployedLocations — now use a
 *     per-location latest snapshot (latest_per_loc sub-query) so adding a
 *     new location no longer resets the global answer to only that row's value.
 *
 *  3. getStaffInCount / getStaffOutCount / getLateStaffCount — accept a
 *     date range (:start … :end) in addition to the single-date variant so
 *     the front-end date picker is fully supported everywhere.
 *
 *  4. All CURDATE() / CURRENT_DATE usages replaced with :refDate parameters
 *     so test harnesses and custom date ranges work correctly.
 *
 * REQUIRED INDEXES (unchanged from previous version — add if not already done):
 *   CREATE INDEX idx_main_date_client        ON Main (client_code, date);
 *   CREATE INDEX idx_main_empno_date_client  ON Main (client_code, date, employee_no);
 *   CREATE INDEX idx_main_loc_date_client    ON Main (client_code, date, location);
 *   CREATE INDEX idx_main_time_from_device   ON Main (client_code, date, time_from_device);
 *   CREATE INDEX idx_nm_client_empno         ON NameMapping (client_code, employee_number);
 *   CREATE INDEX idx_nm_client_status        ON NameMapping (client_code, Status_of_the_emp);
 *   CREATE INDEX idx_nm_client_location      ON NameMapping (client_code, Location);
 *   CREATE INDEX idx_au_client_created       ON Activeunits_table (client_code, created_at);
 *   CREATE INDEX idx_au_client_location      ON Activeunits_table (client_code, location, created_at);
 */
@Repository
public interface DashboardRepository extends JpaRepository<EmployeeSwipe, Long> {

    // =========================================================================
    // TOTAL DEPLOYED LOCATIONS
    // FIX: use per-location latest snapshot so new locations don't wipe history
    // =========================================================================

    @Query(value =
            "SELECT COUNT(DISTINCT loc_latest.loc) " +
                    "FROM ( " +
                    "  SELECT TRIM(LOWER(COALESCE(au.location,''))) AS loc " +
                    "  FROM Activeunits_table au " +
                    "  INNER JOIN ( " +
                    "    SELECT TRIM(LOWER(COALESCE(a2.location,''))) AS loc2, MAX(DATE(a2.created_at)) AS max_dt " +
                    "    FROM Activeunits_table a2 " +
                    "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a2.client_code) = :clientCode) " +
                    "    GROUP BY TRIM(LOWER(COALESCE(a2.location,''))) " +
                    "  ) lp ON TRIM(LOWER(COALESCE(au.location,''))) = lp.loc2 " +
                    "       AND DATE(au.created_at) = lp.max_dt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = :clientCode) " +
                    "    AND TRIM(au.location) != '' " +
                    "    AND ( " +
                    "          :start IS NULL OR :end IS NULL " +
                    "          OR DATE(au.created_at) BETWEEN DATE(:start) AND DATE(:end) " +
                    "        ) " +
                    ") loc_latest",
            nativeQuery = true)
    Long getTotalDeployedLocations(@Param("start") LocalDate start,
                                   @Param("end") LocalDate end,
                                   @Param("clientCode") String clientCode);

    // =========================================================================
    // TOTAL ACTIVE DEVICES
    // FIX: sum across per-location latest rows, not one global max date
    // =========================================================================

    @Query(value =
            "SELECT IFNULL(SUM(au.no_of_devices), 0) " +
                    "FROM Activeunits_table au " +
                    "INNER JOIN ( " +
                    "  SELECT TRIM(LOWER(COALESCE(a2.location,''))) AS loc, MAX(DATE(a2.created_at)) AS max_dt " +
                    "  FROM Activeunits_table a2 " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a2.client_code) = :clientCode) " +
                    "    AND TRIM(COALESCE(a2.location,'')) != '' " +
                    "  GROUP BY TRIM(LOWER(COALESCE(a2.location,''))) " +
                    ") lp ON TRIM(LOWER(COALESCE(au.location,''))) = lp.loc " +
                    "     AND DATE(au.created_at) = lp.max_dt " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = :clientCode) " +
                    "  AND ( " +
                    "        :start IS NULL OR :end IS NULL " +
                    "        OR DATE(au.created_at) BETWEEN DATE(:start) AND DATE(:end) " +
                    "      )",
            nativeQuery = true)
    Long getTotalActiveDevices(@Param("start") LocalDate start,
                               @Param("end") LocalDate end,
                               @Param("clientCode") String clientCode);

    // =========================================================================
    // TOTAL PUNCHES
    // =========================================================================

    @Query(value =
            "SELECT COALESCE(COUNT(*), 0) FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:date)",
            nativeQuery = true)
    Long getTotalPunchesForDate(@Param("date") LocalDate date,
                                @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COALESCE(COUNT(*), 0) FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end)",
            nativeQuery = true)
    Long getTotalPunchesBetweenDates(@Param("start") LocalDate start,
                                     @Param("end") LocalDate end,
                                     @Param("clientCode") String clientCode);

    // =========================================================================
    // LATEST PUNCH DATE
    // =========================================================================

    @Query(value =
            "SELECT MAX(DATE(m.date)) FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode)",
            nativeQuery = true)
    LocalDate findLatestPunchDate(@Param("clientCode") String clientCode);

    // =========================================================================
    // OVERALL ACTIVE STAFF
    // =========================================================================

    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "FROM Main m " +
                    "LEFT JOIN NameMapping nm " +
                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:date) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) != 'RELIEVED')",
            nativeQuery = true)
    Long getOverallActiveStaffForDate(@Param("date") LocalDate date,
                                      @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "FROM Main m " +
                    "LEFT JOIN NameMapping nm " +
                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) != 'RELIEVED')",
            nativeQuery = true)
    Long getOverallActiveStaffBetween(@Param("start") LocalDate start,
                                      @Param("end") LocalDate end,
                                      @Param("clientCode") String clientCode);

    /*// =========================================================================
    // STAFF IN / OUT / LATE  — single date
    // =========================================================================

    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:date) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != ''",
            nativeQuery = true)
    Long getStaffInCount(@Param("date") LocalDate date,
                         @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) = DATE(:date) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING COUNT(*) > 1 " +
                    ") AS t",
            nativeQuery = true)
    Long getStaffOutCount(@Param("date") LocalDate date,
                          @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) = DATE(:date) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING MIN(m.time_from_device) > '09:00:00' " +
                    ") AS t",
            nativeQuery = true)
    Long getLateStaffCount(@Param("date") LocalDate date,
                           @Param("clientCode") String clientCode);

    // =========================================================================
    // STAFF IN / OUT / LATE  — date RANGE variants (for date-picker support)
    // =========================================================================

    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != ''",
            nativeQuery = true)
    Long getStaffInCountRange(@Param("start") LocalDate start,
                              @Param("end") LocalDate end,
                              @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING COUNT(*) > 1 " +
                    ") AS t",
            nativeQuery = true)
    Long getStaffOutCountRange(@Param("start") LocalDate start,
                               @Param("end") LocalDate end,
                               @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING MIN(m.time_from_device) > '09:00:00' " +
                    ") AS t",
            nativeQuery = true)
    Long getLateStaffCountRange(@Param("start") LocalDate start,
                                @Param("end") LocalDate end,
                                @Param("clientCode") String clientCode);*/

    // =========================================================================
    // DEVICE STATUS SUMMARY
    // =========================================================================

    @Query(value =
            "SELECT COALESCE(SUM(au.no_of_devices), 0) " +
                    "FROM Activeunits_table au " +
                    "INNER JOIN ( " +
                    "  SELECT TRIM(LOWER(COALESCE(a2.location,''))) AS loc, MAX(DATE(a2.created_at)) AS max_dt " +
                    "  FROM Activeunits_table a2 " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a2.client_code) = TRIM(:clientCode)) " +
                    "    AND TRIM(COALESCE(a2.location,'')) != '' " +
                    "  GROUP BY TRIM(LOWER(COALESCE(a2.location,''))) " +
                    ") lp ON TRIM(LOWER(COALESCE(au.location,''))) = lp.loc " +
                    "     AND DATE(au.created_at) = lp.max_dt " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode))",
            nativeQuery = true)
    Object getDeviceStatusSummary(@Param("clientCode") String clientCode);

    // =========================================================================
    // STAFF SUMMARY FOR DATE
    // =========================================================================

    @Query(value =
            "SELECT " +
                    "  (SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "   FROM Main m " +
                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "     AND DATE(m.date) = DATE(:date) " +
                    "     AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  ) AS present_count, " +
                    "  (SELECT COUNT(DISTINCT TRIM(nm.employee_number)) " +
                    "   FROM NameMapping nm " +
                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "     AND nm.employee_number IS NOT NULL AND TRIM(nm.employee_number) != '' " +
                    "     AND UPPER(TRIM(COALESCE(nm.Status_of_the_emp, ''))) NOT IN ('RELIEVED') " +
                    "     AND UPPER(TRIM(COALESCE(nm.Status_of_the_emp, ''))) NOT LIKE '%LEAVE%' " +
                    "     AND TRIM(nm.employee_number) NOT IN ( " +
                    "       SELECT DISTINCT TRIM(m2.employee_no) FROM Main m2 " +
                    "       WHERE DATE(m2.date) = DATE(:date) " +
                    "         AND (:clientCode IS NULL OR :clientCode = '' OR m2.client_code = :clientCode) " +
                    "         AND m2.employee_no IS NOT NULL AND TRIM(m2.employee_no) != '' " +
                    "     ) " +
                    "  ) AS absent_count, " +
                    "  (SELECT COUNT(DISTINCT TRIM(nm2.employee_number)) " +
                    "   FROM NameMapping nm2 " +
                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR nm2.client_code = :clientCode) " +
                    "     AND UPPER(TRIM(COALESCE(nm2.Status_of_the_emp, ''))) LIKE '%LEAVE%' " +
                    "     AND nm2.employee_number IS NOT NULL AND TRIM(nm2.employee_number) != '' " +
                    "  ) AS on_leave_count",
            nativeQuery = true)
    Object[] getStaffSummaryForDate(@Param("date") LocalDate date,
                                    @Param("clientCode") String clientCode);

    // =========================================================================
    // LOCATION OVERVIEW — FIXED
    //
    // ROOT CAUSE OF ZERO VALUES:
    //   Old query: CTE did MAX(date) PER LOCATION from Main.
    //   If the caller resolved a date (e.g. yesterday) that differed from the
    //   per-location MAX, the INNER JOIN in emp_agg found zero rows → all zeros.
    //
    // FIX:
    //   Accept an explicit :targetDate param.
    //   When targetDate IS NOT NULL → filter Main exactly on that date.
    //   When targetDate IS NULL     → use MAX(date) per location (original fallback).
    //   Activeunits_table join uses per-location latest snapshot so device
    //   counts are always correct regardless of when a location was added.
    // =========================================================================

  /*  @Query(value =
            "WITH " +
                    // Step 1: per-location latest device snapshot (FIX for device count bug)
                    "au_latest AS ( " +
                    "  SELECT " +
                    "    TRIM(au.location)          AS loc, " +
                    "    SUM(au.no_of_devices)      AS devices " +
                    "  FROM Activeunits_table au " +
                    "  INNER JOIN ( " +
                    "    SELECT TRIM(LOWER(COALESCE(a2.location,''))) AS loc2, MAX(DATE(a2.created_at)) AS max_dt " +
                    "    FROM Activeunits_table a2 " +
                    "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a2.client_code) = TRIM(:clientCode)) " +
                    "      AND TRIM(COALESCE(a2.location,'')) != '' " +
                    "    GROUP BY TRIM(LOWER(COALESCE(a2.location,''))) " +
                    "  ) lp ON TRIM(LOWER(au.location)) = lp.loc2 " +
                    "       AND DATE(au.created_at) = lp.max_dt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode)) " +
                    "    AND TRIM(COALESCE(au.location,'')) != '' " +
                    "  GROUP BY TRIM(au.location) " +
                    "), " +
                    // Step 2: resolve the effective date per location for punch data
                    // If :targetDate supplied → use it; else use per-location MAX(date) from Main
                    "effective_date AS ( " +
                    "  SELECT " +
                    "    TRIM(m.location)   AS loc, " +
                    "    CASE " +
                    "      WHEN :targetDate IS NOT NULL THEN DATE(:targetDate) " +
                    "      ELSE MAX(DATE(m.date)) " +
                    "    END AS eff_dt " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                    "    AND m.location IS NOT NULL AND TRIM(m.location) != '' " +
                    "  GROUP BY TRIM(m.location) " +
                    "), " +
                    // Step 3: one row per employee per location on the effective date
                    "emp_agg AS ( " +
                    "  SELECT " +
                    "    TRIM(m.location)        AS loc, " +
                    "    TRIM(m.employee_no)     AS emp, " +
                    "    COUNT(*)                AS punch_cnt, " +
                    "    MIN(m.time_from_device) AS first_t " +
                    "  FROM Main m " +
                    "  INNER JOIN effective_date ed " +
                    "          ON TRIM(m.location) = ed.loc " +
                    "         AND DATE(m.date)     = ed.eff_dt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.location), TRIM(m.employee_no) " +
                    "), " +
                    // Step 4: aggregate punch metrics per location
                    "punch_by_loc AS ( " +
                    "  SELECT " +
                    "    loc, " +
                    "    SUM(punch_cnt)                                              AS total_punches, " +
                    "    COUNT(DISTINCT emp)                                         AS present_count, " +
                    "    SUM(CASE WHEN punch_cnt > 1 THEN 1 ELSE 0 END)             AS multi_punch_emp, " +
                    "    SUM(CASE WHEN first_t > '09:00:00' THEN 1 ELSE 0 END)      AS late_emp " +
                    "  FROM emp_agg " +
                    "  GROUP BY loc " +
                    "), " +
                    // Step 5: total active staff per location from NameMapping
                    "nm_total AS ( " +
                    "  SELECT " +
                    "    TRIM(Location)                  AS loc, " +
                    "    COUNT(DISTINCT employee_number) AS total_count " +
                    "  FROM NameMapping " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) NOT IN ('RELIEVED') " +
                    "    AND employee_number IS NOT NULL AND TRIM(employee_number) != '' " +
                    "  GROUP BY TRIM(Location) " +
                    "), " +
                    // Step 6: on-leave count per location
                    "nm_leave AS ( " +
                    "  SELECT " +
                    "    TRIM(Location)                  AS loc, " +
                    "    COUNT(DISTINCT employee_number) AS leave_count " +
                    "  FROM NameMapping " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) LIKE '%LEAVE%' " +
                    "  GROUP BY TRIM(Location) " +
                    ") " +
                    // Final SELECT: join all CTEs on the canonical location list from au_latest
                    "SELECT " +
                    "  alu.loc                                                                       AS location, " +
                    "  'Active'                                                                      AS status, " +
                    "  'Online'                                                                      AS connection, " +
                    "  COALESCE(alu.devices, 0)                                                     AS activeDevices, " +
                    "  COALESCE(p.total_punches,   0)                                               AS checkIns, " +
                    "  COALESCE(p.multi_punch_emp, 0)                                               AS checkOuts, " +
                    "  COALESCE(p.late_emp,        0)                                               AS lateEntries, " +
                    "  COALESCE(p.present_count,   0)                                               AS presentStaff, " +
                    "  GREATEST(0, COALESCE(nm_total.total_count,0) - COALESCE(p.present_count,0)) AS absentStaff, " +
                    "  COALESCE(nm_leave.leave_count, 0)                                            AS onLeave " +
                    "FROM au_latest alu " +
                    "LEFT JOIN punch_by_loc p       ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(p.loc)) " +
                    "LEFT JOIN nm_total             ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(nm_total.loc)) " +
                    "LEFT JOIN nm_leave             ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(nm_leave.loc)) " +
                    "ORDER BY alu.loc",
            nativeQuery = true)
    List<Object[]> findLocationOverview(@Param("clientCode") String clientCode,
                                        @Param("targetDate") LocalDate targetDate);*/

    // =========================================================================
    // PUNCH DETAILS PER LOCATION FOR DATE
    // =========================================================================

    @Query(value =
            "SELECT " +
                    "  TRIM(m.location) AS location, " +
                    "  COUNT(*) AS totalPunch, " +
                    "  COUNT(DISTINCT TRIM(m.employee_no)) AS uniqueStaff " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:date) " +
                    "GROUP BY TRIM(m.location) " +
                    "ORDER BY COUNT(*) DESC",
            nativeQuery = true)
    List<Object[]> findPunchesByLocationForDate(@Param("date") LocalDate date,
                                                @Param("clientCode") String clientCode);

    // =========================================================================
    // ATTENDANCE TREND — uses :refDate param (no hardcoded CURDATE())
    // =========================================================================

    @Query(value =
            "SELECT DATE(m.date) AS punch_date, " +
                    "  COUNT(DISTINCT CASE WHEN nm.date_of_adding >= DATE_SUB(DATE(:refDate), INTERVAL 30 DAY) " +
                    "                      THEN TRIM(m.employee_no) END) AS new_staff, " +
                    "  COUNT(DISTINCT CASE WHEN nm.date_of_adding < DATE_SUB(DATE(:refDate), INTERVAL 30 DAY) " +
                    "                      THEN TRIM(m.employee_no) END) AS old_staff " +
                    "FROM Main m " +
                    "JOIN NameMapping nm " +
                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) >= DATE_SUB(DATE(:refDate), INTERVAL :days DAY) " +
                    "  AND DATE(m.date) <= DATE(:refDate) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "GROUP BY DATE(m.date) " +
                    "ORDER BY punch_date ASC",
            nativeQuery = true)
    List<Object[]> getAttendanceTrend(@Param("clientCode") String clientCode,
                                      @Param("days") int days,
                                      @Param("refDate") LocalDate refDate);

    // =========================================================================
    // STAFF LIST
    // =========================================================================

    @Query(value =
            "SELECT nm.SNo, nm.name, nm.designation, nm.Location, nm.Status_of_the_emp, nm.date_of_adding " +
                    "FROM NameMapping nm " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "  AND (:location IS NULL OR :location = '' OR TRIM(LOWER(nm.Location)) = TRIM(LOWER(:location))) " +
                    "  AND (:status IS NULL OR :status = '' OR UPPER(TRIM(nm.Status_of_the_emp)) = UPPER(:status)) " +
                    "  AND (:name IS NULL OR :name = '' OR nm.name LIKE CONCAT('%', :name, '%')) " +
                    "ORDER BY nm.name",
            nativeQuery = true)
    List<Object[]> findStaffList(@Param("clientCode") String clientCode,
                                 @Param("location") String location,
                                 @Param("status") String status,
                                 @Param("name") String name);

    // =========================================================================
    // HOURLY / WEEKLY PUNCH TRENDS  — :refDate replaces CURRENT_DATE
    // =========================================================================

    @Query(value =
            "SELECT HOUR(m.time_from_device) AS hr, COUNT(*) AS total " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:refDate) " +
                    "GROUP BY HOUR(m.time_from_device) " +
                    "ORDER BY hr",
            nativeQuery = true)
    List<Object[]> getTodayHourlyPunchTrend(@Param("clientCode") String clientCode,
                                            @Param("refDate") LocalDate refDate);

    @Query(value =
            "SELECT DATE(m.date) AS dt, COUNT(*) AS total " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) >= DATE_SUB(DATE(:refDate), INTERVAL 6 DAY) " +
                    "  AND DATE(m.date) <= DATE(:refDate) " +
                    "GROUP BY DATE(m.date) " +
                    "ORDER BY dt",
            nativeQuery = true)
    List<Object[]> getLast7DaysTotalPunches(@Param("clientCode") String clientCode,
                                            @Param("refDate") LocalDate refDate);

    @Query(value =
            "SELECT DATE(m.date) AS dt, HOUR(m.time_from_device) AS hr, COUNT(*) AS total " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) >= DATE_SUB(DATE(:refDate), INTERVAL 6 DAY) " +
                    "  AND DATE(m.date) <= DATE(:refDate) " +
                    "GROUP BY DATE(m.date), HOUR(m.time_from_device) " +
                    "ORDER BY dt, hr",
            nativeQuery = true)
    List<Object[]> getLast7DaysHourlyPunchTrend(@Param("clientCode") String clientCode,
                                                @Param("refDate") LocalDate refDate);


    // =========================================================================
// STAFF IN / OUT / LATE — single date
// =========================================================================

    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
                    "FROM Main m " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND DATE(m.date) = DATE(:date) " +
                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != ''",
            nativeQuery = true)
    Long getStaffInCount(@Param("date") LocalDate date,
                         @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) = DATE(:date) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING COUNT(*) > 1 " +
                    ") AS t",
            nativeQuery = true)
    Long getStaffOutCount(@Param("date") LocalDate date,
                          @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) = DATE(:date) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no) " +
                    "  HAVING MIN(m.time_from_device) > '09:00:00' " +
                    ") AS t",
            nativeQuery = true)
    Long getLateStaffCount(@Param("date") LocalDate date,
                           @Param("clientCode") String clientCode);

// =========================================================================
// STAFF IN / OUT / LATE — date range (FIXED: GROUP BY emp + date)
// =========================================================================

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp, DATE(m.date) AS punch_date " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no), DATE(m.date) " +
                    ") AS t",
            nativeQuery = true)
    Long getStaffInCountRange(@Param("start") LocalDate start,
                              @Param("end")   LocalDate end,
                              @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp, DATE(m.date) AS punch_date " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no), DATE(m.date) " +
                    "  HAVING COUNT(*) > 1 " +
                    ") AS t",
            nativeQuery = true)
    Long getStaffOutCountRange(@Param("start") LocalDate start,
                               @Param("end")   LocalDate end,
                               @Param("clientCode") String clientCode);

    @Query(value =
            "SELECT COUNT(*) FROM ( " +
                    "  SELECT TRIM(m.employee_no) AS emp, DATE(m.date) AS punch_date " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "    AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.employee_no), DATE(m.date) " +
                    "  HAVING MIN(m.time_from_device) > '09:00:00' " +
                    ") AS t",
            nativeQuery = true)
    Long getLateStaffCountRange(@Param("start") LocalDate start,
                                @Param("end")   LocalDate end,
                                @Param("clientCode") String clientCode);

// =========================================================================
// LOCATION OVERVIEW — FIXED (pass targetDate explicitly)
// =========================================================================

    @Query(value =
            "WITH " +
                    "au_latest AS ( " +
                    "  SELECT " +
                    "    TRIM(au.location)          AS loc, " +
                    "    SUM(au.no_of_devices)      AS devices " +
                    "  FROM Activeunits_table au " +
                    "  INNER JOIN ( " +
                    "    SELECT TRIM(LOWER(COALESCE(a2.location,''))) AS loc2, MAX(DATE(a2.created_at)) AS max_dt " +
                    "    FROM Activeunits_table a2 " +
                    "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a2.client_code) = TRIM(:clientCode)) " +
                    "      AND TRIM(COALESCE(a2.location,'')) != '' " +
                    "    GROUP BY TRIM(LOWER(COALESCE(a2.location,''))) " +
                    "  ) lp ON TRIM(LOWER(au.location)) = lp.loc2 " +
                    "       AND DATE(au.created_at) = lp.max_dt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode)) " +
                    "    AND TRIM(COALESCE(au.location,'')) != '' " +
                    "  GROUP BY TRIM(au.location) " +
                    "), " +
                    "effective_date AS ( " +
                    "  SELECT " +
                    "    TRIM(m.location)   AS loc, " +
                    "    CASE " +
                    "      WHEN :targetDate IS NOT NULL THEN DATE(:targetDate) " +
                    "      ELSE MAX(DATE(m.date)) " +
                    "    END AS eff_dt " +
                    "  FROM Main m " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                    "    AND m.location IS NOT NULL AND TRIM(m.location) != '' " +
                    "  GROUP BY TRIM(m.location) " +
                    "), " +
                    "emp_agg AS ( " +
                    "  SELECT " +
                    "    TRIM(m.location)        AS loc, " +
                    "    TRIM(m.employee_no)     AS emp, " +
                    "    COUNT(*)                AS punch_cnt, " +
                    "    MIN(m.time_from_device) AS first_t " +
                    "  FROM Main m " +
                    "  INNER JOIN effective_date ed " +
                    "          ON TRIM(m.location) = ed.loc " +
                    "         AND DATE(m.date)     = ed.eff_dt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
                    "  GROUP BY TRIM(m.location), TRIM(m.employee_no) " +
                    "), " +
                    "punch_by_loc AS ( " +
                    "  SELECT " +
                    "    loc, " +
                    "    SUM(punch_cnt)                                              AS total_punches, " +
                    "    COUNT(DISTINCT emp)                                         AS present_count, " +
                    "    SUM(CASE WHEN punch_cnt > 1 THEN 1 ELSE 0 END)             AS multi_punch_emp, " +
                    "    SUM(CASE WHEN first_t > '09:00:00' THEN 1 ELSE 0 END)      AS late_emp " +
                    "  FROM emp_agg " +
                    "  GROUP BY loc " +
                    "), " +
                    "nm_total AS ( " +
                    "  SELECT " +
                    "    TRIM(Location)                  AS loc, " +
                    "    COUNT(DISTINCT employee_number) AS total_count " +
                    "  FROM NameMapping " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) NOT IN ('RELIEVED') " +
                    "    AND employee_number IS NOT NULL AND TRIM(employee_number) != '' " +
                    "  GROUP BY TRIM(Location) " +
                    "), " +
                    "nm_leave AS ( " +
                    "  SELECT " +
                    "    TRIM(Location)                  AS loc, " +
                    "    COUNT(DISTINCT employee_number) AS leave_count " +
                    "  FROM NameMapping " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) LIKE '%LEAVE%' " +
                    "  GROUP BY TRIM(Location) " +
                    ") " +
                    "SELECT " +
                    "  alu.loc                                                                       AS location, " +
                    "  'Active'                                                                      AS status, " +
                    "  'Online'                                                                      AS connection, " +
                    "  COALESCE(alu.devices, 0)                                                     AS activeDevices, " +
                    "  COALESCE(p.total_punches,   0)                                               AS checkIns, " +
                    "  COALESCE(p.multi_punch_emp, 0)                                               AS checkOuts, " +
                    "  COALESCE(p.late_emp,        0)                                               AS lateEntries, " +
                    "  COALESCE(p.present_count,   0)                                               AS presentStaff, " +
                    "  GREATEST(0, COALESCE(nm_total.total_count,0) - COALESCE(p.present_count,0)) AS absentStaff, " +
                    "  COALESCE(nm_leave.leave_count, 0)                                            AS onLeave " +
                    "FROM au_latest alu " +
                    "LEFT JOIN punch_by_loc p       ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(p.loc)) " +
                    "LEFT JOIN nm_total             ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(nm_total.loc)) " +
                    "LEFT JOIN nm_leave             ON TRIM(LOWER(alu.loc)) = TRIM(LOWER(nm_leave.loc)) " +
                    "ORDER BY alu.loc",
            nativeQuery = true)
    List<Object[]> findLocationOverview(@Param("clientCode") String clientCode,
                                        @Param("targetDate") LocalDate targetDate);
}




































































//================================================================================================














//package com.tamsen.rfidreport.repository;
//
//import com.tamsen.rfidreport.model.EmployeeSwipe;
//import org.springframework.data.jpa.repository.JpaRepository;
//import org.springframework.data.jpa.repository.Query;
//import org.springframework.data.repository.query.Param;
//import org.springframework.stereotype.Repository;
//
//import java.time.LocalDate;
//import java.util.List;
//
///**
// * DashboardRepository — OPTIMISED
// *
// * KEY CHANGES FROM ORIGINAL:
// *  1. All slow sub-queries replaced with joins / covering indexes
// *  2. findLocationOverview — rewritten to avoid correlated per-location MAX(date) sub-queries
// *     (original ran one sub-query per location row → N+1 problem)
// *  3. getStaffSummaryForDate — absent count is now: NameMapping NOT RELIEVED, NOT ON LEAVE,
// *     whose employee_number is NOT IN today's Main punches → real absent staff count
// *  4. getAttendanceTrend — uses parameter :refDate so test dates work; no hardcoded CURDATE()
// *  5. Removed duplicated query methods (old countByClientCode* methods were redundant)
// *
// * REQUIRED INDEXES (run these DDL statements in MySQL):
// * ─────────────────────────────────────────────────────
// *  -- Main table (most critical for punch queries):
// *  CREATE INDEX idx_main_date_client        ON Main (client_code, date);
// *  CREATE INDEX idx_main_empno_date_client  ON Main (client_code, date, employee_no);
// *  CREATE INDEX idx_main_loc_date_client    ON Main (client_code, date, location);
// *  CREATE INDEX idx_main_time_from_device   ON Main (client_code, date, time_from_device);
// *
// *  -- NameMapping table:
// *  CREATE INDEX idx_nm_client_empno        ON NameMapping (client_code, employee_number);
// *  CREATE INDEX idx_nm_client_status       ON NameMapping (client_code, Status_of_the_emp);
// *  CREATE INDEX idx_nm_client_location     ON NameMapping (client_code, Location);
// *
// *  -- Activeunits_table:
// *  CREATE INDEX idx_au_client_created      ON Activeunits_table (client_code, created_at);
// *  CREATE INDEX idx_au_client_location     ON Activeunits_table (client_code, location, created_at);
// * ─────────────────────────────────────────────────────
// */
//@Repository
//public interface DashboardRepository extends JpaRepository<EmployeeSwipe, Long> {
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // TOTAL DEPLOYED LOCATIONS
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COUNT(DISTINCT TRIM(LOWER(COALESCE(au.location, '')))) " +
//                    "FROM Activeunits_table au " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = :clientCode) " +
//                    "  AND (:start IS NULL OR :end IS NULL " +
//                    "       OR (au.created_at IS NOT NULL AND DATE(au.created_at) BETWEEN DATE(:start) AND DATE(:end)))",
//            nativeQuery = true)
//    Long getTotalDeployedLocations(@Param("start") LocalDate start,
//                                   @Param("end") LocalDate end,
//                                   @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // TOTAL ACTIVE DEVICES
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT IFNULL(SUM(au.no_of_devices), 0) " +
//                    "FROM Activeunits_table au " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = :clientCode) " +
//                    "  AND (:start IS NULL OR :end IS NULL " +
//                    "       OR (au.created_at IS NOT NULL AND DATE(au.created_at) BETWEEN DATE(:start) AND DATE(:end)))",
//            nativeQuery = true)
//    Long getTotalActiveDevices(@Param("start") LocalDate start,
//                               @Param("end") LocalDate end,
//                               @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // OVERALL ACTIVE STAFF (range-based, card count)
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
//                    "FROM Main m " +
//                    "LEFT JOIN NameMapping nm " +
//                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
//                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
//                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) != 'RELIEVED')",
//            nativeQuery = true)
//    Long getOverallActiveStaff(@Param("start") LocalDate start,
//                               @Param("end") LocalDate end,
//                               @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // TOTAL PUNCHES
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COALESCE(COUNT(*), 0) FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) = DATE(:date)",
//            nativeQuery = true)
//    Long getTotalPunchesForDate(@Param("date") LocalDate date,
//                                @Param("clientCode") String clientCode);
//
//    @Query(value =
//            "SELECT COALESCE(COUNT(*), 0) FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end)",
//            nativeQuery = true)
//    Long getTotalPunchesBetweenDates(@Param("start") LocalDate start,
//                                     @Param("end") LocalDate end,
//                                     @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // LATEST PUNCH DATE
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT MAX(DATE(m.date)) FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode)",
//            nativeQuery = true)
//    LocalDate findLatestPunchDate(@Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // OVERALL ACTIVE STAFF FOR DATE
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
//                    "FROM Main m " +
//                    "LEFT JOIN NameMapping nm " +
//                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
//                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) = DATE(:date) " +
//                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) != 'RELIEVED')",
//            nativeQuery = true)
//    Long getOverallActiveStaffForDate(@Param("date") LocalDate date,
//                                      @Param("clientCode") String clientCode);
//
//    @Query(value =
//            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
//                    "FROM Main m " +
//                    "LEFT JOIN NameMapping nm " +
//                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
//                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) BETWEEN DATE(:start) AND DATE(:end) " +
//                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) != 'RELIEVED')",
//            nativeQuery = true)
//    Long getOverallActiveStaffBetween(@Param("start") LocalDate start,
//                                      @Param("end") LocalDate end,
//                                      @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // STAFF IN / OUT / LATE
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
//                    "FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) = DATE(:date) " +
//                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != ''",
//            nativeQuery = true)
//    Long getStaffInCount(@Param("date") LocalDate date,
//                         @Param("clientCode") String clientCode);
//
//    @Query(value =
//            "SELECT COUNT(*) FROM (" +
//                    "  SELECT TRIM(m.employee_no) AS emp " +
//                    "  FROM Main m " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "    AND DATE(m.date) = DATE(:date) " +
//                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  GROUP BY TRIM(m.employee_no) " +
//                    "  HAVING COUNT(*) > 1" +
//                    ") AS t",
//            nativeQuery = true)
//    Long getStaffOutCount(@Param("date") LocalDate date,
//                          @Param("clientCode") String clientCode);
//
//    @Query(value =
//            "SELECT COUNT(*) FROM (" +
//                    "  SELECT TRIM(m.employee_no) AS emp " +
//                    "  FROM Main m " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "    AND DATE(m.date) = DATE(:date) " +
//                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  GROUP BY TRIM(m.employee_no) " +
//                    "  HAVING MIN(m.time_from_device) > '09:00:00'" +
//                    ") AS t",
//            nativeQuery = true)
//    Long getLateStaffCount(@Param("date") LocalDate date,
//                           @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // DEVICE STATUS SUMMARY (total active devices as of latest date)
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT COALESCE(SUM(au.no_of_devices), 0) " +
//                    "FROM Activeunits_table au " +
//                    "INNER JOIN (" +
//                    "  SELECT MAX(DATE(created_at)) AS max_dt " +
//                    "  FROM Activeunits_table " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode))" +
//                    ") latest ON DATE(au.created_at) = latest.max_dt " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode))",
//            nativeQuery = true)
//    Object getDeviceStatusSummary(@Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // STAFF SUMMARY FOR DATE
//    // FIX: absent = NameMapping employees (not relieved, not on leave) who did NOT punch today
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT " +
//                    "  (SELECT COUNT(DISTINCT TRIM(m.employee_no)) " +
//                    "   FROM Main m " +
//                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "     AND DATE(m.date) = DATE(:date) " +
//                    "     AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  ) AS present_count, " +
//
//                    // FIXED absent: NameMapping active staff who have NO punch today
//                    "  (SELECT COUNT(DISTINCT TRIM(nm.employee_number)) " +
//                    "   FROM NameMapping nm " +
//                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "     AND nm.employee_number IS NOT NULL AND TRIM(nm.employee_number) != '' " +
//                    "     AND UPPER(TRIM(COALESCE(nm.Status_of_the_emp, ''))) NOT IN ('RELIEVED') " +
//                    "     AND UPPER(TRIM(COALESCE(nm.Status_of_the_emp, ''))) NOT LIKE '%LEAVE%' " +
//                    "     AND TRIM(nm.employee_number) NOT IN (" +
//                    "       SELECT DISTINCT TRIM(m2.employee_no) " +
//                    "       FROM Main m2 " +
//                    "       WHERE DATE(m2.date) = DATE(:date) " +
//                    "         AND (:clientCode IS NULL OR :clientCode = '' OR m2.client_code = :clientCode) " +
//                    "         AND m2.employee_no IS NOT NULL AND TRIM(m2.employee_no) != ''" +
//                    "     ) " +
//                    "  ) AS absent_count, " +
//
//                    "  (SELECT COUNT(DISTINCT TRIM(nm2.employee_number)) " +
//                    "   FROM NameMapping nm2 " +
//                    "   WHERE (:clientCode IS NULL OR :clientCode = '' OR nm2.client_code = :clientCode) " +
//                    "     AND UPPER(TRIM(COALESCE(nm2.Status_of_the_emp, ''))) LIKE '%LEAVE%' " +
//                    "     AND nm2.employee_number IS NOT NULL AND TRIM(nm2.employee_number) != '' " +
//                    "  ) AS on_leave_count",
//            nativeQuery = true)
//    Object[] getStaffSummaryForDate(@Param("date") LocalDate date,
//                                    @Param("clientCode") String clientCode);
//
//
//    /**
//     * OPTIMIZED findLocationOverview
//     *
//     * KEY CHANGES vs original:
//     *   1. latest_per_loc CTE computed ONCE (was repeated 3x → 3x full scans)
//     *   2. m.date = lp.latest_dt  (no DATE() wrapper → index on `date` column is used)
//     *   3. Two-step aggregation: emp_agg → punch_by_loc (cleaner, optimizer-friendly)
//     *   4. All TRIM/LOWER normalization happens at CTE level, not inside JOINs
//     *
//     * Method signature is IDENTICAL to the original — no change in DashboardService
//     * or DashboardController required.
//     */
//
//    // new method code for locationoverview table add the cache layer after the implemention .
//
//    @Query(value =
//            "WITH " +
//                    "latest_per_loc AS ( " +
//                    "  SELECT TRIM(location) AS loc, MAX(date) AS latest_dt " +
//                    "  FROM Main " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
//                    "    AND location IS NOT NULL AND TRIM(location) != '' " +
//                    "  GROUP BY TRIM(location) " +
//                    "), " +
//                    "emp_agg AS ( " +
//                    "  SELECT " +
//                    "    TRIM(m.location)          AS loc, " +
//                    "    TRIM(m.employee_no)       AS emp, " +
//                    "    COUNT(*)                  AS punch_cnt, " +
//                    "    MIN(m.time_from_device)   AS first_t " +
//                    "  FROM Main m " +
//                    "  INNER JOIN latest_per_loc lp " +
//                    "          ON TRIM(m.location) = lp.loc " +
//                    "         AND m.date           = lp.latest_dt " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
//                    "    AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "  GROUP BY TRIM(m.location), TRIM(m.employee_no) " +
//                    "), " +
//                    "punch_by_loc AS ( " +
//                    "  SELECT " +
//                    "    loc, " +
//                    "    COUNT(*)                                                    AS total_punches, " +
//                    "    COUNT(DISTINCT emp)                                         AS present_count, " +
//                    "    SUM(CASE WHEN punch_cnt > 1 THEN 1 ELSE 0 END)             AS multi_punch_emp, " +
//                    "    SUM(CASE WHEN first_t > '09:00:00' THEN 1 ELSE 0 END)      AS late_emp " +
//                    "  FROM emp_agg " +
//                    "  GROUP BY loc " +
//                    "), " +
//                    "nm_total AS ( " +
//                    "  SELECT " +
//                    "    TRIM(Location)                      AS loc, " +
//                    "    COUNT(DISTINCT employee_number)     AS total_count " +
//                    "  FROM NameMapping " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
//                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) NOT IN ('RELIEVED') " +
//                    "    AND employee_number IS NOT NULL AND TRIM(employee_number) != '' " +
//                    "  GROUP BY TRIM(Location) " +
//                    "), " +
//                    "nm_leave AS ( " +
//                    "  SELECT " +
//                    "    TRIM(Location)                      AS loc, " +
//                    "    COUNT(DISTINCT employee_number)     AS leave_count " +
//                    "  FROM NameMapping " +
//                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
//                    "    AND UPPER(TRIM(COALESCE(Status_of_the_emp,''))) LIKE '%LEAVE%' " +
//                    "  GROUP BY TRIM(Location) " +
//                    ") " +
//                    "SELECT " +
//                    "  au.location                                                            AS location, " +
//                    "  'Active'                                                               AS status, " +
//                    "  'Online'                                                               AS connection, " +
//                    "  COALESCE(au.no_of_devices, 0)                                         AS activeDevices, " +
//                    "  COALESCE(p.total_punches,   0)                                         AS checkIns, " +
//                    "  COALESCE(p.multi_punch_emp, 0)                                         AS checkOuts, " +
//                    "  COALESCE(p.late_emp,        0)                                         AS lateEntries, " +
//                    "  COALESCE(p.present_count,   0)                                         AS presentStaff, " +
//                    "  GREATEST(0, COALESCE(nm_total.total_count,0) - COALESCE(p.present_count,0)) AS absentStaff, " +
//                    "  COALESCE(nm_leave.leave_count, 0)                                      AS onLeave " +
//                    "FROM Activeunits_table au " +
//                    "LEFT JOIN punch_by_loc p " +
//                    "       ON TRIM(LOWER(au.location)) = TRIM(LOWER(p.loc)) " +
//                    "LEFT JOIN nm_total " +
//                    "       ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_total.loc)) " +
//                    "LEFT JOIN nm_leave " +
//                    "       ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_leave.loc)) " +
//                    "WHERE au.location IS NOT NULL " +
//                    "  AND TRIM(au.location) != '' " +
//                    "  AND (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode)) " +
//                    "ORDER BY au.location",
//            nativeQuery = true)
//    List<Object[]> findLocationOverview(@Param("clientCode") String clientCode);
//



//  this is blow the romab old code and issues so dont uncomment it

    /*
    // this the old locationoverview code . so please this is the backup code

   @Query(value =
            "SELECT " +
                    "  au.location                                   AS location, " +
                    "  'Active'                                       AS status, " +
                    "  'Online'                                       AS connection, " +
                    "  COALESCE(au.no_of_devices, 0)                 AS activeDevices, " +
                    "  COALESCE(p.total_punches,    0)               AS checkIns, " +
                    "  COALESCE(p.multi_punch_emp,  0)               AS checkOuts, " +
                    "  COALESCE(p.late_emp,         0)               AS lateEntries, " +
                    "  COALESCE(p.present_count,    0)               AS presentStaff, " +

                    // absent = total NameMapping at location - present
                    "  GREATEST(0, COALESCE(nm_total.total_count, 0) - COALESCE(p.present_count, 0)) AS absentStaff, " +
                    "  COALESCE(nm_leave.leave_count, 0)             AS onLeave " +

                    "FROM Activeunits_table au " +

                    // ── STEP 1: get the single latest date for this client ──────────────────
                    "CROSS JOIN (" +
                    "  SELECT DATE(MAX(m_latest.date)) AS latest_dt " +
                    "  FROM Main m_latest " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m_latest.client_code) = TRIM(:clientCode))" +
                    ") latest_date_cte " +

                    // ── STEP 2: aggregate punch data per location for that date ─────────────
                    "LEFT JOIN (" +
                    "  SELECT " +
                    "    TRIM(m.location)                                                 AS loc, " +
                    "    COUNT(*)                                                          AS total_punches, " +
                    "    COUNT(DISTINCT TRIM(m.employee_no))                              AS present_count, " +
                    "    SUM(CASE WHEN ec.cnt > 1 THEN 1 ELSE 0 END)                     AS multi_punch_emp, " +
                    "    SUM(CASE WHEN ec.first_t > '09:00:00' THEN 1 ELSE 0 END)        AS late_emp " +
                    "  FROM Main m " +
                    "  JOIN (" +
                    "    SELECT " +
                    "      TRIM(msub.employee_no) AS emp, " +
                    "      TRIM(msub.location)    AS loc2, " +
                    "      COUNT(*)               AS cnt, " +
                    "      MIN(msub.time_from_device) AS first_t " +
                    "    FROM Main msub " +
                    // Use latest_date_cte instead of correlated per-location MAX
                    "    JOIN (SELECT DATE(MAX(m2.date)) AS ldt FROM Main m2 " +
                    "          WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m2.client_code) = TRIM(:clientCode))" +
                    "    ) ldc ON DATE(msub.date) = ldc.ldt " +
                    "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(msub.client_code) = TRIM(:clientCode)) " +
                    "      AND msub.employee_no IS NOT NULL AND TRIM(msub.employee_no) != '' " +
                    "    GROUP BY TRIM(msub.employee_no), TRIM(msub.location) " +
                    "  ) ec ON TRIM(m.employee_no) = ec.emp AND TRIM(m.location) = ec.loc2 " +
                    "  JOIN (SELECT DATE(MAX(m3.date)) AS ldt FROM Main m3 " +
                    "        WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m3.client_code) = TRIM(:clientCode))" +
                    "  ) ldc2 ON DATE(m.date) = ldc2.ldt " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                    "  GROUP BY TRIM(m.location) " +
                    ") p ON TRIM(LOWER(au.location)) = TRIM(LOWER(p.loc)) " +

                    // ── STEP 3: total NameMapping per location (for absent calc) ──────────
                    "LEFT JOIN (" +
                    "  SELECT TRIM(nm.Location) AS loc, COUNT(DISTINCT nm.employee_number) AS total_count " +
                    "  FROM NameMapping nm " +
                    "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(nm.client_code) = TRIM(:clientCode)) " +
                    "    AND UPPER(TRIM(COALESCE(nm.Status_of_the_emp, ''))) NOT IN ('RELIEVED') " +
                    "    AND nm.employee_number IS NOT NULL AND TRIM(nm.employee_number) != '' " +
                    "  GROUP BY TRIM(nm.Location) " +
                    ") nm_total ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_total.loc)) " +

                    // ── STEP 4: on-leave per location ─────────────────────────────────────
                    "LEFT JOIN (" +
                    "  SELECT TRIM(nm2.Location) AS loc, COUNT(DISTINCT nm2.employee_number) AS leave_count " +
                    "  FROM NameMapping nm2 " +
                    "  WHERE UPPER(TRIM(COALESCE(nm2.Status_of_the_emp, ''))) LIKE '%LEAVE%' " +
                    "    AND (:clientCode IS NULL OR :clientCode = '' OR TRIM(nm2.client_code) = TRIM(:clientCode)) " +
                    "  GROUP BY TRIM(nm2.Location) " +
                    ") nm_leave ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_leave.loc)) " +

                    "WHERE au.location IS NOT NULL AND TRIM(au.location) != '' " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode)) " +

                    "GROUP BY au.location, au.no_of_devices, p.total_punches, p.multi_punch_emp, " +
                    "         p.late_emp, p.present_count, nm_total.total_count, nm_leave.leave_count " +
                    "ORDER BY au.location",
            nativeQuery = true)
    List<Object[]> findLocationOverview(@Param("clientCode") String clientCode);

*/

//=============================================================










//
//    // ═════════════════════════════════════════════════════════════════════════
//    // PUNCH DETAILS PER LOCATION FOR DATE
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT " +
//                    "  TRIM(m.location) AS location, " +
//                    "  COUNT(*) AS totalPunch, " +
//                    "  COUNT(DISTINCT TRIM(m.employee_no)) AS uniqueStaff " +
//                    "FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) = DATE(:date) " +
//                    "GROUP BY TRIM(m.location) " +
//                    "ORDER BY COUNT(*) DESC",
//            nativeQuery = true)
//    List<Object[]> findPunchesByLocationForDate(@Param("date") LocalDate date,
//                                                @Param("clientCode") String clientCode);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // ATTENDANCE TREND — uses :refDate param (no hardcoded CURDATE())
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT DATE(m.date) AS punch_date, " +
//                    "  COUNT(DISTINCT CASE WHEN nm.date_of_adding >= DATE_SUB(DATE(:refDate), INTERVAL 30 DAY) " +
//                    "                      THEN TRIM(m.employee_no) END) AS new_staff, " +
//                    "  COUNT(DISTINCT CASE WHEN nm.date_of_adding < DATE_SUB(DATE(:refDate), INTERVAL 30 DAY) " +
//                    "                      THEN TRIM(m.employee_no) END) AS old_staff " +
//                    "FROM Main m " +
//                    "JOIN NameMapping nm " +
//                    "  ON TRIM(nm.employee_number) = TRIM(m.employee_no) " +
//                    "  AND (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) >= DATE_SUB(DATE(:refDate), INTERVAL :days DAY) " +
//                    "  AND DATE(m.date) <= DATE(:refDate) " +
//                    "  AND m.employee_no IS NOT NULL AND TRIM(m.employee_no) != '' " +
//                    "GROUP BY DATE(m.date) " +
//                    "ORDER BY punch_date ASC",
//            nativeQuery = true)
//    List<Object[]> getAttendanceTrend(@Param("clientCode") String clientCode,
//                                      @Param("days") int days,
//                                      @Param("refDate") LocalDate refDate);
//
//    // ═════════════════════════════════════════════════════════════════════════
//    // STAFF LIST
//    // ═════════════════════════════════════════════════════════════════════════
//
//    @Query(value =
//            "SELECT nm.SNo, nm.name, nm.designation, nm.Location, nm.Status_of_the_emp, nm.date_of_adding " +
//                    "FROM NameMapping nm " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
//                    "  AND (:location IS NULL OR :location = '' OR TRIM(LOWER(nm.Location)) = TRIM(LOWER(:location))) " +
//                    "  AND (:status IS NULL OR :status = '' OR UPPER(TRIM(nm.Status_of_the_emp)) = UPPER(:status)) " +
//                    "  AND (:name IS NULL OR :name = '' OR nm.name LIKE CONCAT('%', :name, '%')) " +
//                    "ORDER BY nm.name",
//            nativeQuery = true)
//    List<Object[]> findStaffList(@Param("clientCode") String clientCode,
//                                 @Param("location") String location,
//                                 @Param("status") String status,
//                                 @Param("name") String name);
//
//
//
//
//
//// hourly based count dashboard was implemented with real data
//
//    @Query(value =
//            "SELECT HOUR(m.time_from_device) AS hr, COUNT(*) AS total " +
//                    "FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) = CURRENT_DATE " +
//                    "GROUP BY HOUR(m.time_from_device) " +
//                    "ORDER BY hr",
//            nativeQuery = true)
//    List<Object[]> getTodayHourlyPunchTrend(@Param("clientCode") String clientCode);
//
//
//    @Query(value =
//            "SELECT DATE(m.date) AS dt, COUNT(*) AS total " +
//                    "FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) >= DATE_SUB(CURRENT_DATE, INTERVAL 6 DAY) " +
//                    "GROUP BY DATE(m.date) " +
//                    "ORDER BY dt",
//            nativeQuery = true)
//    List<Object[]> getLast7DaysTotalPunches(@Param("clientCode") String clientCode);
//
//
//
//    @Query(value =
//            "SELECT DATE(m.date) AS dt, HOUR(m.time_from_device) AS hr, COUNT(*) AS total " +
//                    "FROM Main m " +
//                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
//                    "  AND DATE(m.date) >= DATE_SUB(CURRENT_DATE, INTERVAL 6 DAY) " +
//                    "GROUP BY DATE(m.date), HOUR(m.time_from_device) " +
//                    "ORDER BY dt, hr",
//            nativeQuery = true)
//    List<Object[]> getLast7DaysHourlyPunchTrend(@Param("clientCode") String clientCode);
//}
//
//
//





































                      // this is the implement the query optimization .
/*
@Query(value =
        "SELECT " +
                "  au.location AS location, " +
                "  'Active' AS status, " +
                "  'Online' AS connection, " +
                "  COALESCE(au.no_of_devices, 0) AS activeDevices, " +
                "  COALESCE(p.total_punches, 0) AS checkIns, " +
                "  COALESCE(p.multi_punch_emp, 0) AS checkOuts, " +
                "  COALESCE(p.late_emp, 0) AS lateEntries, " +
                "  COALESCE(p.present_count, 0) AS presentStaff, " +
                "  GREATEST(0, COALESCE(nm_total.total_count, 0) - COALESCE(p.present_count, 0)) AS absentStaff, " +
                "  COALESCE(nm_leave.leave_count, 0) AS onLeave " +

                "FROM Activeunits_table au " +

                // ✅ latest date per location (FIXED)
                "LEFT JOIN ( " +
                "  SELECT TRIM(location) AS loc, MAX(DATE(date)) AS latest_dt " +
                "  FROM Main " +
                "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                "  GROUP BY TRIM(location) " +
                ") latest ON TRIM(LOWER(au.location)) = TRIM(LOWER(latest.loc)) " +

                // ✅ punch aggregation using per-location latest date
                "LEFT JOIN ( " +
                "  SELECT " +
                "    TRIM(m.location) AS loc, " +
                "    COUNT(*) AS total_punches, " +
                "    COUNT(DISTINCT TRIM(m.employee_no)) AS present_count, " +
                "    SUM(CASE WHEN ec.cnt > 1 THEN 1 ELSE 0 END) AS multi_punch_emp, " +
                "    SUM(CASE WHEN ec.first_t > '09:00:00' THEN 1 ELSE 0 END) AS late_emp " +
                "  FROM Main m " +

                "  JOIN ( " +
                "    SELECT " +
                "      TRIM(msub.employee_no) AS emp, " +
                "      TRIM(msub.location) AS loc2, " +
                "      COUNT(*) AS cnt, " +
                "      MIN(msub.time_from_device) AS first_t " +
                "    FROM Main msub " +

                "    JOIN ( " +
                "      SELECT TRIM(location) AS loc, MAX(DATE(date)) AS latest_dt " +
                "      FROM Main " +
                "      WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                "      GROUP BY TRIM(location) " +
                "    ) lp " +
                "    ON TRIM(msub.location) = lp.loc AND DATE(msub.date) = lp.latest_dt " +

                "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(msub.client_code) = TRIM(:clientCode)) " +
                "      AND msub.employee_no IS NOT NULL AND TRIM(msub.employee_no) != '' " +
                "    GROUP BY TRIM(msub.employee_no), TRIM(msub.location) " +
                "  ) ec " +
                "  ON TRIM(m.employee_no) = ec.emp AND TRIM(m.location) = ec.loc2 " +

                "  JOIN ( " +
                "    SELECT TRIM(location) AS loc, MAX(DATE(date)) AS latest_dt " +
                "    FROM Main " +
                "    WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                "    GROUP BY TRIM(location) " +
                "  ) lp2 " +
                "  ON TRIM(m.location) = lp2.loc AND DATE(m.date) = lp2.latest_dt " +

                "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(m.client_code) = TRIM(:clientCode)) " +
                "  GROUP BY TRIM(m.location) " +
                ") p ON TRIM(LOWER(au.location)) = TRIM(LOWER(p.loc)) " +

                // ✅ total employees
                "LEFT JOIN ( " +
                "  SELECT TRIM(Location) AS loc, COUNT(DISTINCT employee_number) AS total_count " +
                "  FROM NameMapping " +
                "  WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                "    AND UPPER(TRIM(COALESCE(Status_of_the_emp, ''))) NOT IN ('RELIEVED') " +
                "  GROUP BY TRIM(Location) " +
                ") nm_total ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_total.loc)) " +

                // ✅ leave employees
                "LEFT JOIN ( " +
                "  SELECT TRIM(Location) AS loc, COUNT(DISTINCT employee_number) AS leave_count " +
                "  FROM NameMapping " +
                "  WHERE UPPER(TRIM(COALESCE(Status_of_the_emp, ''))) LIKE '%LEAVE%' " +
                "    AND (:clientCode IS NULL OR :clientCode = '' OR TRIM(client_code) = TRIM(:clientCode)) " +
                "  GROUP BY TRIM(Location) " +
                ") nm_leave ON TRIM(LOWER(au.location)) = TRIM(LOWER(nm_leave.loc)) " +

                "WHERE au.location IS NOT NULL " +
                "  AND TRIM(au.location) != '' " +
                "  AND (:clientCode IS NULL OR :clientCode = '' OR TRIM(au.client_code) = TRIM(:clientCode)) " +

                "ORDER BY au.location",
        nativeQuery = true)
List<Object[]> findLocationOverview(@Param("clientCode") String clientCode);*/

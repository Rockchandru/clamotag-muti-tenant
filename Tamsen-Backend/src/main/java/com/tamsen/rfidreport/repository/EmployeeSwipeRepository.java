
package com.tamsen.rfidreport.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.tamsen.rfidreport.model.EmployeeSwipe;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;


@Repository
public interface EmployeeSwipeRepository extends JpaRepository<EmployeeSwipe, Long> {

    // Per-employee swipe list: returns full datetime built from date + time_from_device
    @Query(value =
            "SELECT " +
                    "STR_TO_DATE(CONCAT(e.date, ' ', e.time_from_device), '%Y-%m-%d %H:%i:%s') AS full_time, " +
                    "TRIM(UPPER(e.tower)) AS tower " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "AND TRIM(UPPER(e.location)) = UPPER(:location) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "AND e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ") " +
                    "ORDER BY full_time",
            nativeQuery = true)
    List<Object[]> getTowerSwipeRecordsNative(@Param("employeeId") String employeeId,
                                              @Param("start") LocalDateTime start,
                                              @Param("end") LocalDateTime end,
                                              @Param("location") String location,
                                              @Param("clientCode") String clientCode);

    // Summary header data (employee list)
    @Query(value =
            "SELECT " +
                    "ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo, " +
                    "e.employee_no AS employeeId, " +
                    "e.name AS employeeName, " +
                    "e.designation AS designation " +
                    "FROM Main e " +
                    "WHERE e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ") " +
                    "AND TRIM(UPPER(e.location)) = UPPER(:location) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "GROUP BY e.employee_no, e.name, e.designation " +
                    "ORDER BY e.employee_no",
            nativeQuery = true)
    List<Object[]> getEmployeeHeaderData(@Param("start") LocalDateTime start,
                                         @Param("end") LocalDateTime end,
                                         @Param("location") String location,
                                         @Param("clientCode") String clientCode);

    @Query(value = """
    SELECT date, time_from_device, room_number, card_number, location, tower,
           place_type, floor_number, name, employee_no, client_code, designation
    FROM Main WHERE date >= :fromDate AND date<= :toDate
    """,
            countQuery = """
    SELECT COUNT(*) FROM Main
    WHERE date BETWEEN :fromDate AND :toDate
    """,
            nativeQuery = true)
    Page<Object[]> findByDateRange(LocalDate fromDate, LocalDate toDate, Pageable pageable);

    // Raw count for audit only (full datetime)
    @Query(value =
            "SELECT COUNT(*) " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "AND TRIM(UPPER(e.location)) = UPPER(:location) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "AND e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ")",
            nativeQuery = true)
    Long getRawSwipeCountNative(@Param("employeeId") String employeeId,
                                @Param("start") LocalDateTime start,
                                @Param("end") LocalDateTime end,
                                @Param("location") String location,
                                @Param("clientCode") String clientCode);

    // Tower-wise report
    @Query(value =
            "SELECT " +
                    "ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo, " +
                    "e.employee_no AS employeeId, " +
                    "e.name AS employeeName, " +
                    "e.designation AS designation, " +
                    "TRIM(UPPER(e.tower)) AS tower, " +
                    "COUNT(*) AS punchCount " +
                    "FROM Main e " +
                    "WHERE e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ") " +
                    "AND TRIM(UPPER(e.location)) = UPPER(:location) " +
                    "AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower)) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "AND (:name IS NULL OR LOWER(e.name) LIKE LOWER(CONCAT('%', :name, '%'))) " +
                    "GROUP BY e.employee_no, e.name, e.designation, e.tower " +
                    "ORDER BY e.employee_no",
            nativeQuery = true)
    List<Object[]> getTowerWiseData(@Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end,
                                    @Param("location") String location,
                                    @Param("tower") String tower,
                                    @Param("name") String name,
                                    @Param("clientCode") String clientCode);


    // Employee-specific report
    @Query(value =
            "SELECT " +
                    "ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo, " +
                    "e.employee_no AS employeeId, " +
                    "e.name AS employeeName, " +
                    "e.designation AS designation, " +
                    "TRIM(UPPER(e.tower)) AS tower, " +
                    "COUNT(*) AS punchCount " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "AND e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ") " +
                    "AND TRIM(UPPER(e.location)) = UPPER(:location) " +
                    "AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower)) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "GROUP BY e.employee_no, e.name, e.designation, e.tower",
            nativeQuery = true)
    List<Object[]> getEmployeeTowerData(@Param("employeeId") String employeeId,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end,
                                        @Param("location") String location,
                                        @Param("tower") String tower,
                                        @Param("clientCode") String clientCode);

    // Timing report: raw swipes
    @Query(value =
            "SELECT " +
                    "STR_TO_DATE(CONCAT(e.date, ' ', e.time_from_device), '%Y-%m-%d %H:%i:%s') AS full_time, " +
                    "TRIM(UPPER(e.tower)) AS tower " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "AND e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "AND ( " +
                    "(e.date = DATE(:start) AND e.time_from_device >= TIME(:start)) " +
                    "OR (e.date = DATE(:end) AND e.time_from_device <= TIME(:end)) " +
                    "OR (e.date > DATE(:start) AND e.date < DATE(:end)) " +
                    ") " +
"AND (:location = 'All' OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower)) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "ORDER BY full_time",
            nativeQuery = true)
    List<Object[]> getTimingReportRaw(@Param("employeeId") String employeeId,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end,
                                      @Param("location") String location,
                                      @Param("tower") String tower,
                                      @Param("clientCode") String clientCode);

    // Search within a specific location
    @Query(value =
            "SELECT DISTINCT " +
                    "e.employee_no AS employeeId, " +
                    "e.name AS employeeName, " +
                    "e.location AS location " +
                    "FROM Main e " +
                    "WHERE LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) " +
                    "AND e.location = :location " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "ORDER BY CASE WHEN LOWER(e.name) = LOWER(:q) THEN 0 " +
                    "WHEN LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) THEN 1 " +
                    "ELSE 2 END, e.name " +
                    "LIMIT :limit",
            nativeQuery = true)
    List<Object[]> searchEmployeesByNameAndLocation(@Param("q") String q,
                                                    @Param("location") String location,
                                                    @Param("limit") int limit,
                                                    @Param("clientCode") String clientCode);

    // Search across all locations
    @Query(value =
            "SELECT DISTINCT " +
                    "e.employee_no AS employeeId, " +
                    "e.name AS employeeName, " +
                    "e.location AS location " +
                    "FROM Main e " +
                    "WHERE LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "ORDER BY CASE WHEN LOWER(e.name) = LOWER(:q) THEN 0 " +
                    "WHEN LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) THEN 1 " +
                    "ELSE 2 END, e.name " +
                    "LIMIT :limit",
            nativeQuery = true)
    List<Object[]> searchEmployeesByNameAcrossAll(@Param("q") String q,
                                                  @Param("limit") int limit,
                                                  @Param("clientCode") String clientCode);


    // Find employee details by id (used by GET /employees/{id})
    @Query(value =
            "SELECT e.employee_no, e.name, e.designation, e.location, e.client_code " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "  AND (:location IS NULL OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "LIMIT 1",
            nativeQuery = true)
    Object[] findEmployeeById(@Param("employeeId") String employeeId,
                              @Param("location") String location,
                              @Param("clientCode") String clientCode);


    // Optional: fast header lookup by id (used as fast path in /summary)
    @Query(value =
            "SELECT 1 AS sNo, e.employee_no AS employeeId, e.name AS employeeName, e.designation AS designation " +
                    "FROM Main e " +
                    "WHERE e.employee_no = :employeeId " +
                    "  AND (:location IS NULL OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "LIMIT 1",
            nativeQuery = true)
    // in repository

    // Object[] findEmployeeHeaderById(@Param("employeeId") String employeeId, @Param("location") String location);

    List<Object[]> findEmployeeHeaderById(@Param("employeeId") String employeeId,
                                          @Param("location") String location,
                                          @Param("clientCode") String clientCode);


    //  dynamic location wish filter client based report the page
    @Query(value = "SELECT DISTINCT e.location " +
            "FROM Main e " +
            "WHERE (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)",
            nativeQuery = true)
    List<String> findLocationsByClientCode(@Param("clientCode") String clientCode);


    // dynamic tower with filter by the client code based report

    @Query(value = "SELECT DISTINCT e.tower " +
            "FROM Main e " +
            "WHERE (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)",
            nativeQuery = true)
    List<String> findTowersByClientCode(@Param("clientCode") String clientCode);


// this below the code was room report query newly add this logic


    /**
     * Fetch designation rules effective on or before the given date.
     * Ordered so the latest effective_date appears first per normalized designation.
     */


    @Query(value =
            "SELECT rule_id, designation, interval_minutes, effective_date, updated_by, updated_at " +
                    "FROM designation_interval_rules " +
                    "WHERE effective_date <= :asOfDate " +
                    "ORDER BY TRIM(UPPER(designation)), effective_date DESC",
            nativeQuery = true)
    List<Object[]> findRulesEffectiveOn(@Param("asOfDate") LocalDate asOfDate);

    /**
     * Fetch swipes for a specific report date. Returns:
     * [room_number_or_location, employee_no, name, designation, date_col, time_col, tower]
     * <p>
     * NOTE: adjust column names if your schema differs.
     */


    @Query(value =
            "SELECT " +
                    "  COALESCE(e.room_number, e.location) AS room_number, " +
                    "  e.employee_no AS employee_no, " +
                    "  TRIM(e.name) AS name, " +
                    "  TRIM(e.designation) AS designation, " +
                    "  e.date AS date_col, " +
                    "  e.time_from_device AS time_col, " +
                    "  TRIM(UPPER(e.tower)) AS tower " +
             "FROM Main e " +                    //   -- use actual table name 'Main'
            "WHERE e.date = :reportDate " +
            "  AND (:location IS NULL OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
            "  AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
            "ORDER BY e.employee_no, date_col, time_col",
    nativeQuery = true)
    List<Object[]> fetchSwipesForDate(@Param("reportDate") java.sql.Date reportDate,
                                      @Param("location") String location,
                                      @Param("clientCode") String clientCode);

    // Fetch swipes in a date-time range (use LocalDateTime if your entity uses LocalDateTime)
    @Query("SELECT s FROM EmployeeSwipe s " +
            "WHERE s.swipeTime >= :start AND s.swipeTime < :end " +
            "AND (:location IS NULL OR s.location = :location) " +
            "ORDER BY s.employeeNo, s.location, s.swipeTime")
    List<EmployeeSwipe> findSwipesBetween(@Param("start") LocalDateTime start,
                                          @Param("end") LocalDateTime end,
                                          @Param("location") String location);


// new methods
// Get the latest time_of_sheet_update for the filtered rows (MySQL)

    @Query(value =
            "SELECT MAX(e.time_of_sheet_update) " +
                    "FROM Main e " +
                    "WHERE DATE(e.date) = DATE(:reportDate) " +
                    "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(e.location)) = UPPER(TRIM(:location))) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)",
            nativeQuery = true)
    Timestamp findMaxTimeOfSheetUpdate(@Param("reportDate") Date reportDate,
                                       @Param("location") String location,
                                       @Param("clientCode") String clientCode);


/**
 * IMPORTANT: return full device timestamp (date + time) as device_ts (TIMESTAMP).
 * Column order expected by service:
 * 0: room_number
 * 1: employee_no
 * 2: name
 * 3: designation
 * 4: date_col (DATE)
 * 5: device_ts (TIMESTAMP)  <-- full timestamp
 * 6: tower
 */

@Query(value =
        "SELECT " +
                "  COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), '')) AS room_number, " +
                "  e.employee_no AS employee_no, " +
                "  TRIM(e.name) AS name, " +
                "  TRIM(e.designation) AS designation, " +
                "  DATE(e.date) AS date_col, " +
                "  e.time_from_device AS device_ts, " +
                "  TRIM(UPPER(e.tower)) AS tower " +
                "FROM Main e " +
                "WHERE DATE(e.date) = DATE(:reportDate) " +
                "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(e.location)) = UPPER(TRIM(:location))) " +
                "  AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                "ORDER BY e.employee_no, e.time_from_device",
        nativeQuery = true)
List<Object[]> fetchSwipesForDate(@Param("reportDate") Date reportDate,
                                  @Param("location") String location,
                                  @Param("clientCode") String clientCode);


// add latest punch count get from main table


    @Query(value = "SELECT MAX(DATE(m.time_from_device)) FROM Main m WHERE (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode)", nativeQuery = true)
    LocalDate findLatestPunchDate(@Param("clientCode") String clientCode);








    // delete the record from main dp used from date to delte the to date wish remove but last three month not delete for example apr , march , feb, jan

    @Modifying
    @Transactional
    @Query(value = """
    DELETE FROM Main
    WHERE `date` BETWEEN :fromDate AND :toDate
""", nativeQuery = true)
    int deleteByDateRange(@Param("fromDate") LocalDate fromDate,
                          @Param("toDate") LocalDate toDate);


    //  retun the find month is previous and last year only

    @Query(value = """
    SELECT DATE_FORMAT(MIN(`date`), '%Y/%m/01') AS month
    FROM Main
    WHERE YEAR(`date`) IN (YEAR(CURDATE()), YEAR(CURDATE()) - 1)
      AND `date` <= CURDATE()
    GROUP BY YEAR(`date`), MONTH(`date`)
    ORDER BY YEAR(`date`), MONTH(`date`)
""", nativeQuery = true)
    List<String> findAvailableMonths();




    // ─────────────────────────────────────────────────────────────────────────
    // NEW METHODS — Designation Room Report (3 methods added below)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Designation Room Report — room-wise punch rollup.
     *
     * Returns one row per unique (designation + employee + room) combination
     * within the date range. A single doctor who visited 3 different rooms
     * will produce 3 rows here.
     *
     * Columns returned (in order, matching buildDesignationRoomSummaries):
     *   0 = designation
     *   1 = employeeId
     *   2 = employeeName
     *   3 = roomNumber   (room_number if present, else location)
     *   4 = tower
     *   5 = location
     *   6 = punchCount   (total swipes in that room for that employee)
     *   7 = firstPunch   (earliest time_from_device in the period)
     *   8 = lastPunch    (latest  time_from_device in the period)
     *
     * Filters:
     *   - client_code   : always applied  (multi-tenant safety)
     *   - location      : optional, pass '' to skip
     *   - employeeId    : optional, pass '' to skip
     *   - designationCsv: comma-separated UPPER-cased designations
     *                     e.g. "DUTY MEDICAL OFFICER,CHIEF MEDICAL OFFICER"
     *                     pass null or '' for all designations
     *
     * Ordered by designation → employee → room so the result is already
     * grouped by designation when rendered — no client-side sorting needed.
     */
    @Query(value =
            "SELECT " +
                    "  TRIM(e.designation)                                                              AS designation, " +
                    "  e.employee_no                                                                    AS employeeId, " +
                    "  TRIM(e.name)                                                                     AS employeeName, " +
                    "  COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''))         AS roomNumber, " +
                    "  TRIM(UPPER(e.tower))                                                             AS tower, " +
                    "  e.location                                                                       AS location, " +
                    "  COUNT(*)                                                                         AS punchCount, " +
                    "  MIN(e.time_from_device)                                                          AS firstPunch, " +
                    "  MAX(e.time_from_device)                                                          AS lastPunch " +
                    "FROM Main e " +
                    "WHERE e.date BETWEEN DATE(:start) AND DATE(:end) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "  AND (:location IS NULL OR :location = '' " +
                    "       OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "  AND (:employeeId IS NULL OR :employeeId = '' " +
                    "       OR e.employee_no = :employeeId) " +
                    "  AND (:designationCsv IS NULL OR :designationCsv = '' " +
                    "       OR FIND_IN_SET(TRIM(UPPER(e.designation)), :designationCsv) > 0) " +
                    "GROUP BY e.designation, e.employee_no, e.name, roomNumber, tower, e.location " +
                    "ORDER BY e.designation, e.employee_no, roomNumber",
            countQuery =
                    "SELECT COUNT(*) FROM ( " +
                            "  SELECT 1 FROM Main e " +
                            "  WHERE e.date BETWEEN DATE(:start) AND DATE(:end) " +
                            "    AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                            "    AND (:location IS NULL OR :location = '' " +
                            "         OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                            "    AND (:employeeId IS NULL OR :employeeId = '' " +
                            "         OR e.employee_no = :employeeId) " +
                            "    AND (:designationCsv IS NULL OR :designationCsv = '' " +
                            "         OR FIND_IN_SET(TRIM(UPPER(e.designation)), :designationCsv) > 0) " +
                            "  GROUP BY e.designation, e.employee_no, e.name, " +
                            "           COALESCE(NULLIF(TRIM(e.room_number),''), NULLIF(TRIM(e.location),'')), " +
                            "           TRIM(UPPER(e.tower)), e.location " +
                            ") x",
            nativeQuery = true)
    Page<Object[]> findDesignationRoomSummary(@Param("start") LocalDate start,
                                              @Param("end") LocalDate end,
                                              @Param("location") String location,
                                              @Param("employeeId") String employeeId,
                                              @Param("designationCsv") String designationCsv,
                                              @Param("clientCode") String clientCode,
                                              Pageable pageable);

    /**
     * Employee name starts-with search, optionally scoped to one or more
     * designations (e.g. only doctors).
     *
     * Mirrors the ordering of your existing searchEmployeesByNameAndLocation
     * (exact match first → starts-with → rest), but with a designation filter
     * so typing "Dr" only shows doctor-designation employees.
     *
     * Columns returned:
     *   0 = employeeId
     *   1 = employeeName
     *   2 = designation
     *   3 = location
     */
    @Query(value =
            "SELECT DISTINCT " +
                    "  e.employee_no   AS employeeId, " +
                    "  e.name          AS employeeName, " +
                    "  e.designation   AS designation, " +
                    "  e.location      AS location " +
                    "FROM Main e " +
                    "WHERE LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "  AND (:location IS NULL OR :location = '' " +
                    "       OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "  AND (:designationCsv IS NULL OR :designationCsv = '' " +
                    "       OR FIND_IN_SET(TRIM(UPPER(e.designation)), :designationCsv) > 0) " +
                    "ORDER BY " +
                    "  CASE WHEN LOWER(e.name) = LOWER(:q)                      THEN 0 " +
                    "       WHEN LOWER(e.name) LIKE LOWER(CONCAT(:q, '%'))      THEN 1 " +
                    "       ELSE 2 END, " +
                    "  e.name " +
                    "LIMIT :limit",
            nativeQuery = true)
    List<Object[]> searchEmployeesByNameAndDesignation(@Param("q") String q,
                                                       @Param("location") String location,
                                                       @Param("designationCsv") String designationCsv,
                                                       @Param("limit") int limit,
                                                       @Param("clientCode") String clientCode);

    /**
     * All distinct designation values for this client.
     * Used by GET /api/designation-summary/designations to populate
     * the filter dropdown on the frontend.
     * Excludes null and blank designation rows.
     */
    @Query(value =
            "SELECT DISTINCT TRIM(e.designation) " +
                    "FROM Main e " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode) " +
                    "  AND e.designation IS NOT NULL " +
                    "  AND TRIM(e.designation) <> '' " +
                    "ORDER BY TRIM(e.designation)",
            nativeQuery = true)
    List<String> findDistinctDesignations(@Param("clientCode") String clientCode);







}




















































































/*
@Repository


public interface EmployeeSwipeRepository extends JpaRepository<EmployeeSwipe, Long> {

    // Per-employee swipe list: returns full datetime built from date + time_from_device
    @Query(value = """
        SELECT 
            CAST(CONCAT(e.date, ' ', e.time_from_device) AS DATETIME) AS full_time,
            TRIM(UPPER(e.tower)) AS tower
        FROM Main e
        WHERE e.employee_no = :employeeId
          AND TRIM(UPPER(e.location)) = UPPER(:location)
           AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
          AND CAST(CONCAT(e.date, ' ', e.time_from_device) AS DATETIME)
              BETWEEN :start AND :end
        ORDER BY full_time
    """, nativeQuery = true)
    List<Object[]> getTowerSwipeRecordsNative(@Param("employeeId") String employeeId,
                                              @Param("start") LocalDateTime start,
                                              @Param("end") LocalDateTime end,
                                              @Param("location") String location,
                                              @Param("clientCode") String clientCode);

    // Summary header data (employee list). No counting here—just basic identity fields.
    // Summary header data (employee list). Fixed S.No

    @Query(value = """
    SELECT 
        ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo,
        e.employee_no AS employeeId,
        e.name AS employeeName,
        e.designation AS designation
    FROM Main e
    WHERE CAST(CONCAT(e.date, ' ', e.time_from_device) AS DATETIME)
          BETWEEN :start AND :end
      AND TRIM(UPPER(e.location)) = UPPER(:location)
      AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
    GROUP BY e.employee_no, e.name, e.designation
    ORDER BY e.employee_no
""", nativeQuery = true)
    List<Object[]> getEmployeeHeaderData(@Param("start") LocalDateTime start,
                                         @Param("end") LocalDateTime end,
                                         @Param("location") String location,
                                         @Param("clientCode") String clientCode);



    // Raw count for audit only (full datetime)
    @Query(value = """
        SELECT COUNT(*)
        FROM Main e
        WHERE e.employee_no = :employeeId
          AND TRIM(UPPER(e.location)) = UPPER(:location)
           AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
          AND CAST(CONCAT(e.date, ' ', e.time_from_device) AS DATETIME)
              BETWEEN :start AND :end
    """, nativeQuery = true)
    Long getRawSwipeCountNative(@Param("employeeId") String employeeId,
                                @Param("start") LocalDateTime start,
                                @Param("end") LocalDateTime end,
                                @Param("location") String location,
                                @Param("clientCode") String clientCode);


    // Tower-wise report
    @Query(value = """
            SELECT 
                ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo,
                e.employee_no AS employeeId,
                e.name AS employeeName,
                e.designation AS designation,
                TRIM(UPPER(e.tower)) AS tower,
                COUNT(*) AS punchCount
            FROM Main e
            WHERE TIMESTAMP(e.date, e.time_from_device) BETWEEN :start AND :end
              AND TRIM(UPPER(e.location)) = UPPER(:location)
              AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower))
               AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
              AND (:name IS NULL OR LOWER(e.name) LIKE LOWER(CONCAT('%', :name, '%')))
            GROUP BY e.employee_no, e.name, e.designation, e.tower
            ORDER BY e.employee_no
        """, nativeQuery = true)
    List<Object[]> getTowerWiseData(@Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end,
                                    @Param("location") String location,
                                    @Param("tower") String tower,
                                    @Param("name") String name,
                                    @Param("clientCode") String clientCode);

    // Employee-specific report
    @Query(value = """
            SELECT 
                ROW_NUMBER() OVER (ORDER BY e.employee_no) AS sNo,
                e.employee_no AS employeeId,
                e.name AS employeeName,
                e.designation AS designation,
                TRIM(UPPER(e.tower)) AS tower,
                COUNT(*) AS punchCount
            FROM Main e
            WHERE e.employee_no = :employeeId
              AND TIMESTAMP(e.date, e.time_from_device) BETWEEN :start AND :end
              AND TRIM(UPPER(e.location)) = UPPER(:location)
               AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
              AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower))
            GROUP BY e.employee_no, e.name, e.designation, e.tower
        """, nativeQuery = true)
    List<Object[]> getEmployeeTowerData(@Param("employeeId") String employeeId,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end,
                                        @Param("location") String location,
                                        @Param("tower") String tower,
                                        @Param("clientCode") String clientCode);

    // Timing report: raw swipes
    @Query(value = """
            SELECT 
                TIMESTAMP(e.date, e.time_from_device) AS full_time,
                TRIM(UPPER(e.tower)) AS tower
            FROM Main e
WHERE e.employee_no = :employeeId
              AND TIMESTAMP(e.date, e.time_from_device) BETWEEN :start AND :end
              AND (:location = 'All' OR TRIM(UPPER(e.location)) = UPPER(:location))
               AND (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
              AND (:tower = 'All' OR TRIM(UPPER(e.tower)) = UPPER(:tower))
            ORDER BY full_time
        """, nativeQuery = true)
    List<Object[]> getTimingReportRaw(@Param("employeeId") String employeeId,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end,
                                      @Param("location") String location,
                                      @Param("tower") String tower,
                                      @Param("clientCode") String clientCode);


    // Search within a specific location
    @Query(value = """
    SELECT DISTINCT
        e.employee_no AS employeeId,
        e.name AS employeeName,
        e.location AS location
    FROM Main e
    WHERE LOWER(e.name) LIKE LOWER(CONCAT(:q, '%'))
      AND e.location = :location
    ORDER BY CASE WHEN LOWER(e.name) = LOWER(:q) THEN 0
                  WHEN LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) THEN 1
                  ELSE 2 END,
             e.name
    LIMIT :limit
""", nativeQuery = true)
    List<Object[]> searchEmployeesByNameAndLocation(@Param("q") String q,
                                                    @Param("location") String location,
                                                    @Param("limit") int limit);

    // Search across all locations
    @Query(value = """
    SELECT DISTINCT
        e.employee_no AS employeeId,
        e.name AS employeeName,
        e.location AS location
    FROM Main e
    WHERE LOWER(e.name) LIKE LOWER(CONCAT(:q, '%'))
    ORDER BY CASE WHEN LOWER(e.name) = LOWER(:q) THEN 0
                  WHEN LOWER(e.name) LIKE LOWER(CONCAT(:q, '%')) THEN 1
                  ELSE 2 END,
             e.name
    LIMIT :limit
""", nativeQuery = true)
    List<Object[]> searchEmployeesByNameAcrossAll(@Param("q") String q,
                                                  @Param("limit") int limit);

}

*/





package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.tamsen.rfidreport.model.EmployeeSwipe;

import jakarta.persistence.QueryHint;
import java.time.LocalDate;
import java.util.List;

/**
 * PerformanceRepository  (optimized)
 * -------------------------------------------------------
 * PERFORMANCE CHANGES (no logic changed):
 *
 *  1. fetchRawSwipesForDateRange:
 *     - Removed unused column: tower (was col[6], never read in service)
 *     - Added @QueryHints READ_ONLY + FETCH_SIZE for streaming large result sets
 *       → JDBC fetches rows in chunks (500) instead of loading all into memory at once
 *     - ORDER BY now uses indexed columns (employee_no, date, time_from_device)
 *       which matches the recommended composite index:
 *       CREATE INDEX idx_main_perf ON Main(date, client_code, location, employee_no, time_from_device)
 *
 *  2. fetchActiveRoster:
 *     - Added @QueryHints READ_ONLY hint (no dirty-check overhead on roster rows)
 *     - Roster is typically small (< 5000 rows) so no fetch-size hint needed
 *
 * -------------------------------------------------------
 * RECOMMENDED DB INDEXES (run once — huge impact):
 *
 *   CREATE INDEX idx_main_perf
 *     ON Main (date, client_code, location, employee_no, time_from_device);
 *
 *   CREATE INDEX idx_namemapping_perf
 *     ON NameMapping (client_code, location, Status_of_the_emp);
 *
 * Without these indexes both queries do full table scans.
 * -------------------------------------------------------
 */
@Repository
public interface PerformanceRepository extends JpaRepository<EmployeeSwipe, Long> {

    /**
     * Fetch raw swipe rows for the date window.
     *
     * Columns returned (by index) — UNCHANGED from original:
     *   0  employee_no
     *   1  name
     *   2  designation
     *   3  location
     *   4  date
     *   5  time_from_device
     *
     * CHANGE: tower column (was index 6) removed — it was fetched but
     * never read anywhere in PerformanceService. Removing it reduces
     * data transfer from DB and memory allocation per row.
     *
     * FETCH_SIZE 500: tells the JDBC driver to stream rows in batches
     * of 500 instead of loading all rows into a single ResultSet in memory.
     * Critical for large date ranges (e.g. 30 days × 1000 employees).
     */
    @QueryHints(value = {
            @QueryHint(name  = org.hibernate.jpa.HibernateHints.HINT_READ_ONLY,
                    value = "true"),
            @QueryHint(name  = org.hibernate.jpa.HibernateHints.HINT_FETCH_SIZE,
                    value = "500")
    })
    @Query(value =
            "SELECT " +
                    "  m.employee_no, " +
                    "  m.name, " +
                    "  m.designation, " +
                    "  m.location, " +
                    "  m.date, " +
                    "  m.time_from_device " +
                    "FROM Main m " +
                    "WHERE m.date BETWEEN :fromDate AND :toDate " +
                    "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(m.location)) = UPPER(TRIM(:location))) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND m.employee_no IS NOT NULL " +
                    "  AND TRIM(m.employee_no) <> '' " +
                    "ORDER BY m.employee_no, m.date, m.time_from_device",
            nativeQuery = true)
    List<Object[]> fetchRawSwipesForDateRange(@Param("fromDate")   LocalDate fromDate,
                                              @Param("toDate")     LocalDate toDate,
                                              @Param("location")   String    location,
                                              @Param("clientCode") String    clientCode);

    /**
     * Fetch active roster from NameMapping.
     *
     * Columns returned (by index) — UNCHANGED:
     *   0  employee_number
     *   1  name
     *   2  designation
     *   3  location
     *
     * READ_ONLY hint: Hibernate skips dirty-check snapshotting on these
     * entities — safe because we only read them, never write back.
     */
    @QueryHints(value = {
            @QueryHint(name  = org.hibernate.jpa.HibernateHints.HINT_READ_ONLY,
                    value = "true")
    })
    @Query(value =
            "SELECT " +
                    "  nm.employee_number, " +
                    "  nm.name, " +
                    "  nm.designation, " +
                    "  nm.location " +
                    "FROM NameMapping nm " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(nm.location)) = UPPER(TRIM(:location))) " +
                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) <> 'RELIEVED')",
            nativeQuery = true)
    List<Object[]> fetchActiveRoster(@Param("clientCode") String clientCode,
                                     @Param("location")   String location);
}

































// old backup code

/*
package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.tamsen.rfidreport.model.EmployeeSwipe;

import java.time.LocalDate;
import java.util.List;

*/
/**
 * Repository for performance analytics.
 * -------------------------------------------------------
 * CONSTRAINT: Only plain data-fetch queries here.
 * NO aggregation, NO business logic, NO ranking.
 * All calculations happen in PerformanceService.
 * -------------------------------------------------------
 *//*

@Repository
public interface PerformanceRepository extends JpaRepository<EmployeeSwipe, Long> {

    */
/**
     * Fetch every raw swipe row for the given date window, location, and client.
     * Returns columns (by index):
     *   0  employee_no
     *   1  name
     *   2  designation
     *   3  location
     *   4  date          (LocalDate / java.sql.Date)
     *   5  time_from_device  (LocalTime / java.sql.Time)
     *   6  tower
     *
     * All filtering is done here; all calculations are done in the service.
     *//*

    @Query(value =
            "SELECT " +
                    "  m.employee_no, " +
                    "  m.name, " +
                    "  m.designation, " +
                    "  m.location, " +
                    "  m.date, " +
                    "  m.time_from_device, " +
                    "  TRIM(UPPER(m.tower)) AS tower " +
                    "FROM Main m " +
                    "WHERE m.date BETWEEN :fromDate AND :toDate " +
                    "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(m.location)) = UPPER(TRIM(:location))) " +
                    "  AND (:clientCode IS NULL OR :clientCode = '' OR m.client_code = :clientCode) " +
                    "  AND m.employee_no IS NOT NULL " +
                    "  AND TRIM(m.employee_no) <> '' " +
                    "ORDER BY m.employee_no, m.date, m.time_from_device",
            nativeQuery = true)
    List<Object[]> fetchRawSwipesForDateRange(@Param("fromDate") LocalDate fromDate,
                                              @Param("toDate")   LocalDate toDate,
                                              @Param("location") String location,
                                              @Param("clientCode") String clientCode);

    */
/**
     * Fetch all non-relieved employees from NameMapping for the given client / location.
     * Returns columns (by index):
     *   0  employee_number
     *   1  name              ← actual column name in NameMapping table (not display_name)
     *   2  designation
     *   3  location
     *
     * Used to build the "full roster" so employees with zero punches appear
     * as low-performers rather than being invisible.
     *//*

   @Query(value =
            "SELECT " +
                    "  nm.employee_number, " +
                    "  nm.name, " +              // ← fixed: was nm.display_name (column does not exist)
                    "  nm.designation, " +
                    "  nm.location " +
                    "FROM NameMapping nm " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
                    "  AND (:location IS NULL OR :location = '' OR UPPER(TRIM(nm.location)) = UPPER(TRIM(:location))) " +
                    "  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) <> 'RELIEVED')",
            nativeQuery = true)
    List<Object[]> fetchActiveRoster(@Param("clientCode") String clientCode,
                                     @Param("location")   String location);
}*/

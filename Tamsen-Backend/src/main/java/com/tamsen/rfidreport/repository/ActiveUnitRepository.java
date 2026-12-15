package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.ActiveUnit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ActiveUnitRepository extends JpaRepository<ActiveUnit, Long> {


    /**
     * Find all units by location (case-sensitive, must match DB value exactly)
     * Find all units by tower
     * Find all units matching both location and tower
     * Native query fallback — fetches everything directly from table
     */


    List<ActiveUnit> findByLocation(String location);
    List<ActiveUnit> findByTower(String tower);
    List<ActiveUnit> findByLocationAndTower(String location, String tower);

    @Query("SELECT a FROM ActiveUnit a WHERE a.clientCode IN :clientCodes " +
            "AND (:location IS NULL OR a.location = :location) " +
            "AND (:tower IS NULL OR a.tower = :tower) ORDER BY a.clientCode, a.location, a.tower")
    List<ActiveUnit> findReportRows(@Param("clientCodes") List<String> clientCodes,
                                    @Param("location") String location,
                                    @Param("tower") String tower);
    @Query(value = "SELECT * FROM Activeunits_table", nativeQuery = true)
    List<ActiveUnit> findAllUnits();



    // Count distinct locations in a date range (deployed locations)
    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(LOWER(COALESCE(a.location, '')))) " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND ( :start IS NULL OR :end IS NULL OR DATE(a.created_at) BETWEEN DATE(:start) AND DATE(:end) )",
            nativeQuery = true)
    Long getTotalDeployedLocations(@Param("start") LocalDate start,
                                   @Param("end") LocalDate end,
                                   @Param("clientCode") String clientCode);

    // Count distinct locations for a specific date
    @Query(value =
            "SELECT COUNT(DISTINCT TRIM(LOWER(COALESCE(a.location, '')))) " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) = DATE(:date)",
            nativeQuery = true)
    Long getDeployedLocationsForDate(@Param("date") LocalDate date,
                                     @Param("clientCode") String clientCode);

    // Sum of devices in a date range (active devices)
    @Query(value =
            "SELECT COALESCE(SUM(a.no_of_devices),0) " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND ( :start IS NULL OR :end IS NULL OR DATE(a.created_at) BETWEEN DATE(:start) AND DATE(:end) )",
            nativeQuery = true)
    Long getTotalActiveDevices(@Param("start") LocalDate start,
                               @Param("end") LocalDate end,
                               @Param("clientCode") String clientCode);

    // Sum of devices for a specific date
    @Query(value =
            "SELECT COALESCE(SUM(a.no_of_devices),0) " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) = DATE(:date)",
            nativeQuery = true)
    Long getActiveDevicesForDate(@Param("date") LocalDate date,
                                 @Param("clientCode") String clientCode);

    // Latest snapshot date for client (any date)
    @Query(value =
            "SELECT MAX(DATE(a.created_at)) FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode)",
            nativeQuery = true)
    LocalDate getLatestDateForClient(@Param("clientCode") String clientCode);

    // Latest snapshot date on or before given date
    @Query(value =
            "SELECT MAX(DATE(a.created_at)) FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) <= DATE(:date)",
            nativeQuery = true)
    LocalDate getLatestDateForClientBeforeOrEqual(@Param("clientCode") String clientCode,
                                                  @Param("date") LocalDate date);


    // hover concept below the code



    // Location list for a single date (distinct locations)
    @Query(value =
            "SELECT TRIM(a.location) AS location, DATE(a.created_at) AS dt " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) = DATE(:date) " +
                    "GROUP BY TRIM(a.location), DATE(a.created_at) " +
                    "ORDER BY TRIM(a.location)",
            nativeQuery = true)
    List<Object[]> findLocationRowsForDate(@Param("date") LocalDate date, @Param("clientCode") String clientCode);

    // Location list for a range (returns distinct locations across range)
    @Query(value =
            "SELECT TRIM(a.location) AS location, MIN(DATE(a.created_at)) AS dt " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) BETWEEN DATE(:start) AND DATE(:end) " +
                    "GROUP BY TRIM(a.location) " +
                    "ORDER BY TRIM(a.location)",
            nativeQuery = true)
    List<Object[]> findLocationRowsForRange(@Param("start") LocalDate start, @Param("end") LocalDate end, @Param("clientCode") String clientCode);




    // Active devices per location for a date (aggregated)
    @Query(value =
            "SELECT TRIM(a.location) AS location, COALESCE(SUM(a.no_of_devices),0) AS devices " +
                    "FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) = DATE(:date) " +
                    "GROUP BY TRIM(a.location) " +
                    "ORDER BY COALESCE(SUM(a.no_of_devices),0) DESC",
            nativeQuery = true)
    List<Object[]> findActiveDevicesByLocationForDate(@Param("date") LocalDate date, @Param("clientCode") String clientCode);

    // Sum of active devices across top locations for a date (optional)
    @Query(value =
            "SELECT COALESCE(SUM(a.no_of_devices),0) FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode) " +
                    "  AND DATE(a.created_at) = DATE(:date)",
            nativeQuery = true)
    Long sumActiveDevicesForDate(@Param("date") LocalDate date, @Param("clientCode") String clientCode);

    // Devices detail rows (if you have a devices table)
    @Query(value =
            "SELECT TRIM(d.location) AS location, d.device_id AS deviceId, d.device_status AS status, d.device_model AS model " +
                    "FROM Activeunits_devices d " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(d.client_code) = :clientCode) " +
                    "  AND DATE(d.deployed_at) = DATE(:date) " +
                    "  AND (:location IS NULL OR TRIM(d.location) = :location) " +
                    "ORDER BY d.device_id",
            nativeQuery = true)
    List<Object[]> findDevicesByLocationAndDate(@Param("date") LocalDate date, @Param("clientCode") String clientCode, @Param("location") String location);


    // active unite table not return the regulary update the values but return the latest deployed details .

    // ActiveUnitRepository (add this method)
    @Query(value =
            "SELECT MAX(DATE(a.created_at)) FROM Activeunits_table a " +
                    "WHERE (:clientCode IS NULL OR :clientCode = '' OR TRIM(a.client_code) = :clientCode OR CAST(a.client_code AS CHAR) = :clientCode)",
            nativeQuery = true)
    LocalDate findLatestCreatedDateForClient(@Param("clientCode") String clientCode);




}

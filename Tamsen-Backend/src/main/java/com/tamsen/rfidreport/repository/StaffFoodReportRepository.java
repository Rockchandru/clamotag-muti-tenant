package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.EmployeeSwipe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface StaffFoodReportRepository extends JpaRepository<EmployeeSwipe, Long> {

    /**
     * Staff food report for a specific date.
     * Use DATE(:reportDate) to match your DB date column.
     */
    @Query(value =
            "SELECT " +
                    "e.employee_no AS employee_no, " +
                    "e.name AS name, " +
                    "e.location AS location, " +
                    "e.designation AS designation, " +
                    "e.place_type AS place_type, " +
                    "MAX(CASE WHEN e.time_from_device BETWEEN '06:00:00' AND '10:00:00' THEN 'Y' ELSE 'N' END) AS breakfast, " +
                    "MAX(CASE WHEN e.time_from_device BETWEEN '12:00:00' AND '15:00:00' THEN 'Y' ELSE 'N' END) AS lunch, " +
                    "MAX(CASE WHEN e.time_from_device BETWEEN '19:00:00' AND '22:00:00' THEN 'Y' ELSE 'N' END) AS dinner " +
                    "FROM Main e " +
                    "WHERE e.date = DATE(:reportDate) " +
                    "AND (:location IS NULL OR TRIM(UPPER(e.location)) = UPPER(:location)) " +
                    "AND (:clientCode IS NULL OR e.client_code = :clientCode) " +
                    "AND e.place_type LIKE '%Dinning%' " +
                    "GROUP BY e.employee_no, e.name, e.location, e.designation, e.place_type " +
                    "ORDER BY e.location, e.employee_no",
            nativeQuery = true)
    List<Object[]> fetchStaffFoodReportByDate(@Param("reportDate") LocalDate reportDate,
                                              @Param("location") String location,
                                              @Param("clientCode") String clientCode);
}

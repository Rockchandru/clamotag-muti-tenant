package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.EmployeeSwipe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ClientFoodReportRepository extends JpaRepository<EmployeeSwipe, Long> {

    @Query(value =
            "SELECT " +
                    "c.employee_no AS employee_no, " +
                    "c.name AS name, " +
                    "c.location AS location, " +
                    "c.place_type AS place_type, " +
                    "c.designation AS designation, " +
                    "MAX(CASE WHEN TIME(c.time_from_device) BETWEEN '06:00:00' AND '10:00:00' THEN 'Y' ELSE 'N' END) AS breakfast, " +
                    "MAX(CASE WHEN TIME(c.time_from_device) BETWEEN '12:00:00' AND '15:00:00' THEN 'Y' ELSE 'N' END) AS lunch, " +
                    "MAX(CASE WHEN TIME(c.time_from_device) BETWEEN '19:00:00' AND '22:00:00' THEN 'Y' ELSE 'N' END) AS dinner " +
                    "FROM Main c " +
                    "WHERE c.date = DATE(:reportDate) " +
                    "AND (:location IS NULL OR TRIM(UPPER(c.location)) = UPPER(:location)) " +
                    "AND (:clientCode IS NULL OR c.client_code = :clientCode) " +
                    "AND (:designation IS NULL OR TRIM(LOWER(c.designation)) = LOWER(:designation)) " +
                    "AND (:placeType IS NULL OR c.place_type LIKE CONCAT('%', :placeType, '%')) " +
                    "AND c.room_number REGEXP '^[A-Z]+[0-9]+$' " +
                    "GROUP BY c.employee_no, c.name, c.location, c.place_type, c.designation " +
                    "ORDER BY c.location, c.employee_no",
            nativeQuery = true)
    List<Object[]> fetchClientFoodReportByDate(@Param("reportDate") LocalDate reportDate,
                                               @Param("location") String location,
                                               @Param("clientCode") String clientCode,
                                               @Param("designation") String designation,
                                               @Param("placeType") String placeType);

}
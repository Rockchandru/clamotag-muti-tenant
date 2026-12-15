package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.tamsen.rfidreport.model.EmployeeSwipe;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface OfflineReportRepository extends JpaRepository<EmployeeSwipe, Integer> {

    // --- Legacy method (kept for compatibility) ---
    @Query(value = """
        SELECT DISTINCT e.room_number,
                        e.location,
                        e.floor_number
        FROM RFID.Main e
        WHERE (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
          AND e.location = :location
          AND NOT EXISTS (
              SELECT 1
              FROM RFID.Main m
              WHERE m.client_code = e.client_code
                AND m.location = e.location
                AND m.room_number = e.room_number
                AND DATE(m.time_of_sheet_update) = :reportDate
          )
        ORDER BY e.room_number
        """, nativeQuery = true)
    List<Object[]> getOfflineRooms(@Param("location") String location,
                                   @Param("clientCode") String clientCode,
                                   @Param("reportDate") LocalDate reportDate);

    // --- Safer replacement: normalize location and use timestamp range ---
    @Query(value = """
        SELECT DISTINCT e.room_number,
                        e.location,
                        e.floor_number
        FROM RFID.Main e
        WHERE (:clientCode IS NULL OR :clientCode = '' OR e.client_code = :clientCode)
          AND TRIM(UPPER(e.location)) = TRIM(UPPER(:location))
          AND NOT EXISTS (
              SELECT 1
              FROM RFID.Main m
              WHERE m.client_code = e.client_code
                AND TRIM(UPPER(m.location)) = TRIM(UPPER(e.location))
                AND m.room_number = e.room_number
                AND m.time_of_sheet_update BETWEEN :startTs AND :endTs
          )
        ORDER BY e.room_number
        """, nativeQuery = true)
    List<Object[]> getOfflineRoomsByRange(@Param("location") String location,
                                         @Param("clientCode") String clientCode,
                                         @Param("startTs") Timestamp startTs,
                                         @Param("endTs") Timestamp endTs);

    // --- Counts (legacy) ---
    @Query(value = """
        SELECT COUNT(DISTINCT room_number)
        FROM RFID.Main
        WHERE (:clientCode IS NULL OR :clientCode = '' OR client_code = :clientCode)
          AND location = :location
        """, nativeQuery = true)
    int countTotalRooms(@Param("location") String location,
                        @Param("clientCode") String clientCode);

    @Query(value = """
        SELECT COUNT(DISTINCT room_number)
        FROM RFID.Main
        WHERE (:clientCode IS NULL OR :clientCode = '' OR client_code = :clientCode)
          AND location = :location
          AND DATE(time_of_sheet_update) = :reportDate
        """, nativeQuery = true)
    int countReportedRooms(@Param("location") String location,
                           @Param("clientCode") String clientCode,
                           @Param("reportDate") LocalDate reportDate);

    // --- Safer reported count using timestamp range (recommended) ---
    @Query(value = """
        SELECT COUNT(DISTINCT room_number)
        FROM RFID.Main
        WHERE (:clientCode IS NULL OR :clientCode = '' OR client_code = :clientCode)
          AND TRIM(UPPER(location)) = TRIM(UPPER(:location))
          AND time_of_sheet_update BETWEEN :startTs AND :endTs
        """, nativeQuery = true)
    int countReportedRoomsByRange(@Param("location") String location,
                                  @Param("clientCode") String clientCode,
                                  @Param("startTs") Timestamp startTs,
                                  @Param("endTs") Timestamp endTs);
}













//package com.tamsen.rfidreport.repository;
//import org.springframework.data.jpa.repository.Query;
//import org.springframework.data.repository.query.Param;
//import org.springframework.stereotype.Repository;
//import com.tamsen.rfidreport.model.EmployeeSwipe;
//import org.springframework.data.jpa.repository.JpaRepository;
//
//import java.time.LocalDate;
//import java.util.List;
//
//@Repository
//public interface OfflineReportRepository extends JpaRepository<EmployeeSwipe, Integer> {
//
//    // Rooms/devices that have NOT reported in the last :minutes (location + clientCode aware)
//	
//	
//	    // Offline rooms (baseline minus reported yesterday)
//	@Query(value = """
//		    SELECT DISTINCT e.room_number,
//		                    e.location,
//		                    e.floor_number
//		    FROM RFID.Main e
//		    WHERE e.client_code = :clientCode
//		      AND e.location = :location
//		      AND NOT EXISTS (
//		          SELECT 1
//		          FROM RFID.Main m
//		          WHERE m.client_code = e.client_code
//		            AND m.location = e.location
//		            AND m.room_number = e.room_number
//		            AND DATE(m.time_of_sheet_update) = :reportDate
//		      )
//		    ORDER BY e.room_number
//		    """, nativeQuery = true)
//		List<Object[]> getOfflineRooms(@Param("location") String location,
//		                               @Param("clientCode") String clientCode,
//		                               @Param("reportDate") LocalDate reportDate);
//
//
//
//	    // Total rooms baseline
//	    @Query(value = """
//	        SELECT COUNT(DISTINCT room_number)
//	        FROM RFID.Main
//	        WHERE client_code = :clientCode
//	          AND location = :location
//	        """, nativeQuery = true)
//	    int countTotalRooms(@Param("location") String location,
//	                        @Param("clientCode") String clientCode);
//
//	    // Rooms reported yesterday
//	    @Query(value = """
//	        SELECT COUNT(DISTINCT room_number)
//	        FROM RFID.Main
//	        WHERE client_code = :clientCode
//	          AND location = :location
//	          AND DATE(time_of_sheet_update) = :reportDate
//	        """, nativeQuery = true)
//	    int countReportedRooms(@Param("location") String location,
//	                           @Param("clientCode") String clientCode,
//	                           @Param("reportDate") LocalDate reportDate);
//	}

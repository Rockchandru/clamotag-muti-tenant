package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.NameMapping;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import org.springframework.data.domain.Pageable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface NameMappingRepository extends JpaRepository<NameMapping, Integer> {

	// now the direclty use the namemapping table to update and delte and added staff
		/* ── single lookups ── */
		Optional<NameMapping> findByEmployeeNumber(String employeeNumber);

		Optional<NameMapping> findByCardNumber(String cardNumber);

		/* ── existence checks ── */
		boolean existsByEmployeeNumber(String employeeNumber);

		boolean existsByCardNumber(String cardNumber);

		/* ── delete ── */
		void deleteByEmployeeNumber(String employeeNumber);

		/* ── paginated full list ── */
		//Page<NameMapping> findAll( String clientCode, Pageable pageable);


	// Add these two methods to your existing NameMappingRepository interface

	Page<NameMapping> findByClientCode(String clientCode, Pageable pageable);

	long countByClientCode(String clientCode);

		/**
		 * Flexible search using only the available columns.
		 * All params are optional; pass null to skip that filter.
		 *
		 * @param employeeNumber exact match
		 * @param location       case-insensitive match
		 * @param status         "" for Active, "Relived" for Inactive, null for all
		 */
		@Query("""
				    SELECT n FROM NameMapping n
				    WHERE (:employeeNumber IS NULL OR n.employeeNumber = :employeeNumber)
				      AND (:location       IS NULL OR UPPER(n.location) = UPPER(:location))
				      AND (:status         IS NULL OR n.statusOfTheEmp  = :status)
				""")
		List<NameMapping> search(
				@Param("employeeNumber") String employeeNumber,
				@Param("location") String location,
				@Param("status") String status);

		/* ── name autocomplete (existing native queries – kept) ── */
		@Query(value = """
				SELECT nm.employee_number AS employeeId,
				       nm.name            AS employeeName,
				       nm.Location        AS location
				FROM NameMapping nm
				WHERE LOWER(nm.name) LIKE LOWER(CONCAT(:q, '%'))
				ORDER BY nm.name
				LIMIT :limit
				""", nativeQuery = true)
		List<Object[]> searchByDisplayNameAcrossAll(@Param("q") String q,
													@Param("limit") int limit);

		@Query(value = """
				SELECT nm.employee_number AS employeeId,
				       nm.name            AS employeeName,
				       nm.Location        AS location
				FROM NameMapping nm
				WHERE LOWER(nm.name) LIKE LOWER(CONCAT(:q, '%'))
				  AND nm.Location = :location
				ORDER BY nm.name
				LIMIT :limit
				""", nativeQuery = true)
		List<Object[]> searchByDisplayNameAndLocation(@Param("q") String q,
													  @Param("location") String location,
													  @Param("limit") int limit);

/*
  recenly  update the code current code
	void deleteByEmployeeNumber(String employeeNumber);

	void deleteByCardNumber(String cardNumber);

	Optional<NameMapping> findByEmployeeNumber(String employeeNumber);

	Optional<NameMapping> findByCardNumber(String cardNumber);

	boolean existsByEmployeeNumber(String employeeNumber);

	boolean existsByCardNumber(String cardNumber);

	@Query(value = "SELECT nm.employee_no AS employeeId, nm.display_name AS employeeName, nm.location AS location FROM name_mapping nm WHERE LOWER(nm.display_name) LIKE LOWER(CONCAT(:q, '%')) ORDER BY nm.display_name LIMIT :limit", nativeQuery = true)
	List<Object[]> searchByDisplayNameAcrossAll(@Param("q") String q, @Param("limit") int limit);

	@Query(value = "SELECT nm.employee_no AS employeeId, nm.display_name AS employeeName, nm.location AS location FROM name_mapping nm WHERE LOWER(nm.display_name) LIKE LOWER(CONCAT(:q, '%')) AND nm.location = :location ORDER BY nm.display_name LIMIT :limit", nativeQuery = true)
	List<Object[]> searchByDisplayNameAndLocation(@Param("q") String q, @Param("location") String location, @Param("limit") int limit);

*/

   /*   too old code
    void deleteByEmployeeNumber(String employeeNumber);
    void deleteByCardNumber(String cardNumber);

    // match column name employee_number
    Optional<NameMapping> findByEmployeeNumber(String employeeNumber);

    // match column name card_number
    Optional<NameMapping> findByCardNumber(String cardNumber);
 */
		// custom query for non-punching employees

		@Query(value = """
				    SELECT
				        ROW_NUMBER() OVER (ORDER BY deduped.employeeId) AS sNo,
				        deduped.employeeId,
				        deduped.employeeName,
				        deduped.designation,
				        deduped.clientCode,
				        deduped.location
				    FROM (
				        SELECT
				            n.employee_number AS employeeId,
				            n.name            AS employeeName,
				            n.designation     AS designation,
				            n.client_code     AS clientCode,
				            n.location        AS location,
				            ROW_NUMBER() OVER (
				                PARTITION BY n.client_code, TRIM(UPPER(n.location)), TRIM(n.employee_number)
				                ORDER BY n.date_of_adding DESC, n.SNo DESC
				            ) AS rn
				        FROM NameMapping n
				        WHERE (:clientCode IS NULL OR :clientCode = '' OR n.client_code = :clientCode)
				          AND TRIM(UPPER(n.location)) = UPPER(:location)
				          AND (n.Status_of_the_emp IS NULL OR TRIM(UPPER(n.Status_of_the_emp)) != 'RELIEVED')
				          AND NOT EXISTS (
				              SELECT 1
				              FROM Main m
				              WHERE m.employee_no = n.employee_number
				                AND m.client_code = n.client_code
				                AND TRIM(UPPER(m.location)) = UPPER(n.location)
				                AND TIMESTAMP(m.date, m.time_from_device) BETWEEN :start AND :end
				          )
				    ) deduped
				    WHERE deduped.rn = 1
				    ORDER BY deduped.employeeId
				""", nativeQuery = true)
		List<Object[]> getNonPunchingEmployees(@Param("start") LocalDateTime start,
											   @Param("end") LocalDateTime end,
											   @Param("location") String location,
											   @Param("clientCode") String clientCode);


// dashboard implementation

		@Query(value =
				"SELECT COUNT(DISTINCT COALESCE(NULLIF(TRIM(nm.employee_number),''), NULLIF(TRIM(nm.card_number),''))) " +
						"FROM Main me " +
						"JOIN NameMapping nm ON TRIM(nm.card_number) = TRIM(me.card_number) " +
						"WHERE (:clientCode IS NULL OR :clientCode = '' OR me.client_code = :clientCode) " +
						"  AND DATE(me.date) BETWEEN DATE(:start) AND DATE(:end) " +
						"  AND me.card_number IS NOT NULL " +
						"  AND TRIM(me.card_number) <> '' " +
						"  AND (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) <> 'RELIEVED')",
				nativeQuery = true)
		Long getOverallActiveStaff(@Param("start") LocalDate start,
								   @Param("end") LocalDate end,
								   @Param("clientCode") String clientCode);

// hover concept below the code

		@Query(value =
				"SELECT TRIM(nm.location) AS location, COALESCE(COUNT(DISTINCT NULLIF(TRIM(nm.employee_number),'')),0) AS activeStaff " +
						"FROM NameMapping nm " +
						"WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
						"  AND (:activeOnly = false OR (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) <> 'RELIEVED')) " +
						"  AND (:location IS NULL OR TRIM(nm.location) = :location) " +
						"GROUP BY TRIM(nm.location) " +
						"ORDER BY COALESCE(COUNT(DISTINCT NULLIF(TRIM(nm.employee_number),'')),0) DESC",
				nativeQuery = true)
		List<Object[]> findActiveStaffByLocation(@Param("clientCode") String clientCode, @Param("location") String location, @Param("activeOnly") boolean activeOnly);

		@Query(value =
				"SELECT COALESCE(COUNT(DISTINCT NULLIF(TRIM(nm.employee_number),'')),0) FROM NameMapping nm " +
						"WHERE (:clientCode IS NULL OR :clientCode = '' OR nm.client_code = :clientCode) " +
						"  AND (:activeOnly = false OR (nm.Status_of_the_emp IS NULL OR UPPER(TRIM(nm.Status_of_the_emp)) <> 'RELIEVED')) " +
						"  AND (:location IS NULL OR TRIM(nm.location) = :location)",
				nativeQuery = true)
		Long sumActiveStaffByLocation(@Param("clientCode") String clientCode, @Param("location") String location, @Param("activeOnly") boolean activeOnly);
	}

  


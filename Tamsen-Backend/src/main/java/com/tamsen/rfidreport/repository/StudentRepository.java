package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.model.Student;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StudentRepository extends JpaRepository<Student, Long> {

    Optional<Student> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByEmployeeId(String employeeId);

    @Query("""
            SELECT s FROM Student s
            WHERE (:keyword IS NULL
                   OR LOWER(s.fullName) LIKE LOWER(CONCAT('%',:keyword,'%'))
                   OR LOWER(s.email) LIKE LOWER(CONCAT('%',:keyword,'%'))
                   OR LOWER(s.employeeId) LIKE LOWER(CONCAT('%',:keyword,'%')))
            """)
    Page<Student> searchStudents(@Param("keyword") String keyword, Pageable pageable);
}

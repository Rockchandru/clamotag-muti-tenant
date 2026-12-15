// ================================================================
// FILE: repository/StaffRepository.java  — keep existing
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Staff;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface StaffRepository extends JpaRepository<Staff, Long> {
    Optional<Staff> findByUserId(Long userId);

    // Dependency check (tenant delete via clientCode)
    @Query("SELECT COUNT(s) FROM Staff s WHERE s.clientCode = :clientCode")
    long countByClientCode(@Param("clientCode") String clientCode);
}



















/*
package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tamsen.rfidreport.model.Staff;

import java.util.Optional;

public interface StaffRepository extends JpaRepository<Staff,Long> {

    //  add the new  enhancemnt like clientcode based login

    Optional<Staff> findByUserId(Long userId);
}
*/

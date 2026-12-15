package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.tamsen.rfidreport.model.Department;
import com.tamsen.rfidreport.model.Role;

import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department,Long> {

    Optional<Role> findByDepartmentName(String roleName);

    @Query(value = "select department_name from department",nativeQuery = true)
    List<String> findDepartmentNames();
}

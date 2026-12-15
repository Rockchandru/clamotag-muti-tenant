// ================================================================
// FILE: repository/PermissionRepository.java  — keep existing
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.dto.PermissionType;
import com.tamsen.rfidreport.model.Permission;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PermissionRepository extends JpaRepository<Permission, Long> {
    Optional<Permission> findByPermissionName(String permissionName);
    boolean existsByPermissionNameAndRfidModule_Id(String permissionName, Long moduleId);
    List<Permission> findByRfidModule_Id(Long moduleId);


    boolean existsByRfidModule_IdAndPermissionType(
            Long moduleId,
            PermissionType permissionType
    );
}





























/*
package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.tamsen.rfidreport.model.Permission;

import java.util.List;
import java.util.Optional;

public interface PermissionRepository extends JpaRepository<Permission,Long> {

    Optional<Permission> findByPermissionName(String permissionName);
    // ✅ Fixed derived query method
    boolean existsByPermissionNameAndRfidModule_Id(String permissionName, Long moduleId);
   // @Query(value = "select permissionName from permission",nativeQuery = true)


    List<Permission> findByRfidModule_Id(Long moduleId);

    //List<Permission> findByRfidModule_Id(Long moduleId);

   // List<String> findAllPermissionNames();

    // Check if permission exists for a module
   // boolean existsByPermissionNameAndModuleId(String permissionName, Long moduleId);
}


*/

// ================================================================
// FILE: repository/RolePermissionRepository.java  — keep existing
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {
    List<RolePermission> findByRole_Id(Long roleId);
    Optional<RolePermission> findByRole_IdAndPermission_Id(Long roleId, Long permissionId);
    void deleteByRole_IdAndPermission_Id(Long roleId, Long permissionId);
}


















/*
package com.tamsen.rfidreport.repository;


import com.tamsen.rfidreport.model.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {
        List<RolePermission> findByRole_Id(Long roleId);
        Optional<RolePermission> findByRole_IdAndPermission_Id(Long roleId, Long permissionId);
        void deleteByRole_IdAndPermission_Id(Long roleId, Long permissionId);
    }


*/

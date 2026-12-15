package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tamsen.rfidreport.model.UserPermission;

public interface UserPermissionRepository extends JpaRepository<UserPermission,Long> {
}

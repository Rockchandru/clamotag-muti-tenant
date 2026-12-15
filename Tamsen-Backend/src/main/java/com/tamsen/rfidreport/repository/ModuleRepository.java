// ================================================================
// FILE: repository/ModuleRepository.java  — keep existing
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.RfidModule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface ModuleRepository extends JpaRepository<RfidModule, Long> {
    Optional<RfidModule> findByModuleName(String moduleName);

    @Query("SELECT DISTINCT m FROM RfidModule m LEFT JOIN FETCH m.permissions")
    List<RfidModule> findAllWithPermissions();
}


























/*
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.RfidModule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ModuleRepository extends JpaRepository<RfidModule,Long> {

    Optional<RfidModule> findByModuleName(String module_name);
    @EntityGraph(attributePaths = {
            "permissions"
    })
   // @Query("select m from Module m")
    // Explicit JPQL query with JOIN FETCH
   // @EntityGraph(attributePaths = {"permissions"})
    @Query("SELECT DISTINCT m FROM RfidModule m LEFT JOIN FETCH m.permissions")
    List<RfidModule> findAllWithPermissions();


}
*/

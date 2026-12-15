package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.ClientLocationMaster;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClientLocationMasterRepository
        extends JpaRepository<ClientLocationMaster, Long> {

    /**
     * All active locations for a client, alphabetically sorted.
     * Hits index: idx_clm_client + is_active filter.
     */
    @Query("SELECT m.location FROM ClientLocationMaster m " +
            "WHERE m.clientCode = :clientCode AND m.isActive = true " +
            "ORDER BY m.location ASC")
    List<String> findActiveLocationsByClientCode(@Param("clientCode") String clientCode);

    @Query("SELECT DISTINCT m.location FROM ClientLocationMaster m " +
            "WHERE m.isActive = true ORDER BY m.location ASC")
    List<String> findAllActiveLocations();

    boolean existsByClientCodeAndLocation(String clientCode, String location);

    boolean existsByLocation(String location);
}

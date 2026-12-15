package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.ClientLocationTowerMaster;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClientLocationTowerMasterRepository
        extends JpaRepository<ClientLocationTowerMaster, Long> {

    /**
     * All active towers for a client (no location filter = "All" case).
     * Hits index: idx_cltm_client + is_active.
     */
    @Query("SELECT DISTINCT m.tower FROM ClientLocationTowerMaster m " +
            "WHERE m.clientCode = :clientCode AND m.isActive = true " +
            "ORDER BY m.tower ASC")
    List<String> findActiveTowersByClientCode(@Param("clientCode") String clientCode);

    @Query("SELECT DISTINCT m.tower FROM ClientLocationTowerMaster m " +
            "WHERE m.isActive = true ORDER BY m.tower ASC")
    List<String> findAllActiveTowers();

    /**
     * Active towers for a specific location (location filter applied).
     * Hits index: idx_cltm_client_location + is_active.
     */
    @Query("SELECT m.tower FROM ClientLocationTowerMaster m " +
            "WHERE m.clientCode = :clientCode " +
            "  AND m.location   = :location " +
            "  AND m.isActive   = true " +
            "ORDER BY m.tower ASC")
    List<String> findActiveTowersByClientCodeAndLocation(
            @Param("clientCode") String clientCode,
            @Param("location")   String location);

    @Query("SELECT DISTINCT m.tower FROM ClientLocationTowerMaster m " +
            "WHERE m.location = :location AND m.isActive = true ORDER BY m.tower ASC")
    List<String> findAllActiveTowersByLocation(@Param("location") String location);

    boolean existsByClientCodeAndLocationAndTower(
            String clientCode, String location, String tower);
}

package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.ActiveUnit;
import com.tamsen.rfidreport.model.Client;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClientRepository extends JpaRepository<Client, Long> {
    Optional<Client> findByClientId(String clientId);

    List<Client> findByStatus(String status);  // needed for /api/auth/clients endpoint
}
package com.tamsen.rfidreport.repository;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tamsen.rfidreport.model.ReportJobSummary;



public interface ReportJobSummaryRepository extends JpaRepository<ReportJobSummary, Integer> {
    Optional<ReportJobSummary> findTopByNameOrderByTimestampDesc(String name);
}

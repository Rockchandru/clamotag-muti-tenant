package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.DesignationIntervalRules;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface DesignationIntervalRulesRepository extends JpaRepository<DesignationIntervalRules, Long> {

    Optional<DesignationIntervalRules> findFirstByDesignationIgnoreCaseAndEffectiveDateLessThanEqualOrderByEffectiveDateDesc(
            String designation, LocalDate date);
}
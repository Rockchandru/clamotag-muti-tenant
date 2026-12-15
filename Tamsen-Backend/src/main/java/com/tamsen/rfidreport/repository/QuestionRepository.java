package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface QuestionRepository extends JpaRepository<Question, Long> {

    /** FIXED: was findByAssessmentIdOrderByDisplayOrderAsc */
    List<Question> findByAssessment_IdOrderByDisplayOrderAsc(Long assessmentId);

    /** FIXED: was countByAssessmentId */
    long countByAssessment_Id(Long assessmentId);

    /** FIXED: was findByAssessmentIdAndDisplayOrder */
    Optional<Question> findByAssessment_IdAndDisplayOrder(Long assessmentId, Integer displayOrder);
}
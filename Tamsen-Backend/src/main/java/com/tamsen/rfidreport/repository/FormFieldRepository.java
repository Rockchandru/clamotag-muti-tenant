package com.tamsen.rfidreport.repository;
import com.tamsen.rfidreport.model.FormField;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface FormFieldRepository extends JpaRepository<FormField, Long> {

    List<FormField> findByRegistrationForm_IdOrderByDisplayOrderAsc(Long registrationFormId);

    long countByRegistrationForm_Id(Long registrationFormId);

    Optional<FormField> findByRegistrationForm_IdAndFieldKey(Long registrationFormId, String fieldKey);
}
package com.tamsen.rfidreport.service;
import com.tamsen.rfidreport.model.Assessment;
import com.tamsen.rfidreport.model.FormField;
import com.tamsen.rfidreport.model.Question;
import com.tamsen.rfidreport.model.RegistrationForm;
import com.tamsen.rfidreport.repository.AssessmentRepository;
import com.tamsen.rfidreport.repository.FormFieldRepository;
import com.tamsen.rfidreport.repository.QuestionRepository;
import com.tamsen.rfidreport.repository.RegistrationFormRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class VersioningService {

    private final RegistrationFormRepository formRepository;
    private final FormFieldRepository formFieldRepository;
    private final AssessmentRepository assessmentRepository;
    private final QuestionRepository questionRepository;

    // ═══════════════════════════════════════════════════════════════
    // REGISTRATION FORM VERSIONING
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public RegistrationForm ensureEditableForm(RegistrationForm form) {
        if (!Boolean.TRUE.equals(form.getIsPublished())) {
            return form;
        }
        if (!Boolean.TRUE.equals(form.getIsCurrentVersion())) {
            throw new RuntimeException("Cannot edit a historical form version. Use the current version.");
        }
        return cloneForm(form);
    }

    private RegistrationForm cloneForm(RegistrationForm original) {
        log.info("[VERSIONING] Cloning registration form id={} v{} → v{}",
                original.getId(), original.getVersion(), original.getVersion() + 1);

        original.setIsCurrentVersion(false);
        formRepository.save(original);

        RegistrationForm v2 = RegistrationForm.builder()
                .session(original.getSession())
                .formTitle(original.getFormTitle())
                .isPublished(true)
                .version(original.getVersion() + 1)
                .isCurrentVersion(true)
                .effectiveFrom(LocalDateTime.now())
                .previousVersionId(original.getId())
                .build();
        v2 = formRepository.save(v2);

        for (FormField f : formFieldRepository.findByRegistrationForm_IdOrderByDisplayOrderAsc(original.getId())) {
            FormField clone = FormField.builder()
                    .registrationForm(v2)
                    .fieldLabel(f.getFieldLabel())
                    .fieldKey(f.getFieldKey())
                    .fieldType(f.getFieldType())
                    .optionsJson(f.getOptionsJson())
                    .isRequired(f.getIsRequired())
                    .placeholder(f.getPlaceholder())
                    .displayOrder(f.getDisplayOrder())
                    .build();
            formFieldRepository.save(clone);
        }

        // FIXED: reload v2 with fields so the in-memory formFields collection is populated
        // This is critical because RegistrationFormService uses
        // form.getFormFields().add(field) with cascade save
        v2 = formRepository.findByIdWithFields(v2.getId()).orElse(v2);

        log.info("[VERSIONING] Created form v{} id={}", v2.getVersion(), v2.getId());
        return v2;
    }

    // ═══════════════════════════════════════════════════════════════
    // ASSESSMENT VERSIONING
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public Assessment ensureEditableAssessment(Assessment assessment) {
        if (!Boolean.TRUE.equals(assessment.getQuestionsLocked())) {
            return assessment;
        }
        if (!Boolean.TRUE.equals(assessment.getIsCurrentVersion())) {
            throw new RuntimeException("Cannot edit a historical assessment version. Use the current version.");
        }
        return cloneAssessment(assessment);
    }

    private Assessment cloneAssessment(Assessment original) {
        log.info("[VERSIONING] Cloning assessment id={} v{} → v{}",
                original.getId(), original.getVersion(), original.getVersion() + 1);

        original.setIsCurrentVersion(false);
        assessmentRepository.save(original);

        Assessment v2 = Assessment.builder()
                .session(original.getSession())
                .title(original.getTitle())
                .totalQuestions(original.getTotalQuestions())
                .questionsToDisplay(original.getQuestionsToDisplay())
                .totalMarks(original.getTotalMarks())
                .passPercentage(original.getPassPercentage())
                .durationMinutes(original.getDurationMinutes())
                .assessmentStatus(original.getAssessmentStatus())
                .questionsLocked(true)
                .secureToken(java.util.UUID.randomUUID().toString().replace("-", ""))
                .activatedAt(null)
                .createdBy(original.getCreatedBy())
                .version(original.getVersion() + 1)
                .isCurrentVersion(true)
                .effectiveFrom(LocalDateTime.now())
                .previousVersionId(original.getId())
                .build();
        v2 = assessmentRepository.save(v2);

        for (Question q : questionRepository.findByAssessment_IdOrderByDisplayOrderAsc(original.getId())) {
            Question clone = Question.builder()
                    .assessment(v2)
                    .questionText(q.getQuestionText())
                    .questionType(q.getQuestionType())
                    .optionsJson(q.getOptionsJson())
                    .correctAnswer(q.getCorrectAnswer())
                    .marks(q.getMarks())
                    .difficultyLevel(q.getDifficultyLevel())
                    .displayOrder(q.getDisplayOrder())
                    .isMandatory(q.getIsMandatory())
                    .build();
            questionRepository.save(clone);
        }

        log.info("[VERSIONING] Created assessment v{} id={}", v2.getVersion(), v2.getId());
        return v2;
    }

    // ═══════════════════════════════════════════════════════════════
    // VERSION HISTORY
    // ═══════════════════════════════════════════════════════════════
/*
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getFormVersions(Long formId) {
        RegistrationForm form = formRepository.findById(formId)
                .orElseThrow(() -> new RuntimeException("Form not found: " + formId));
        return formRepository.findBySessionIdOrderByVersionDesc(form.getSession().getId()).stream()
                .map(f -> Map.<String, Object>of(
                        "id", f.getId(),
                        "version", f.getVersion(),
                        "isCurrentVersion", f.getIsCurrentVersion(),
                        "effectiveFrom", f.getEffectiveFrom(),
                        "previousVersionId", f.getPreviousVersionId(),
                        "formTitle", f.getFormTitle(),
                        "isPublished", f.getIsPublished(),
                        // FIXED: countByFormId → countByRegistrationForm_Id
                        "fieldCount", formFieldRepository.countByRegistrationForm_Id(f.getId())
                ))
                .toList();
    }*/

  /*  @Transactional(readOnly = true)
    public List<Map<String, Object>> getAssessmentVersions(Long assessmentId) {
        Assessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new RuntimeException("Assessment not found with id: " + assessmentId));
        return assessmentRepository.findBySessionIdOrderByVersionDesc(assessment.getSession().getId()).stream()
                .map(a -> Map.<String, Object>of(
                        "id", a.getId(),
                        "version", a.getVersion(),
                        "isCurrentVersion", a.getIsCurrentVersion(),
                        "effectiveFrom", a.getEffectiveFrom(),
                        "previousVersionId", a.getPreviousVersionId(),
                        "title", a.getTitle(),
                        "assessmentStatus", a.getAssessmentStatus().name(),
                        // FIXED: countByAssessmentId → countByAssessment_Id
                        "questionCount", questionRepository.countByAssessment_Id(a.getId())
                ))
                .toList();
    }*/

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getFormVersions(Long formId) {
        RegistrationForm form = formRepository.findById(formId)
                .orElseThrow(() -> new RuntimeException("Form not found: " + formId));

        return formRepository.findBySessionIdOrderByVersionDesc(form.getSession().getId()).stream()
                .map(f -> {
                    Map<String, Object> version = new LinkedHashMap<>();
                    version.put("id", f.getId());
                    version.put("version", f.getVersion());
                    version.put("isCurrentVersion", f.getIsCurrentVersion());
                    version.put("effectiveFrom", f.getEffectiveFrom());
                    version.put("previousVersionId", f.getPreviousVersionId()); // null for v1 — fine here
                    version.put("formTitle", f.getFormTitle());
                    version.put("isPublished", f.getIsPublished());
                    version.put("fieldCount", formFieldRepository.countByRegistrationForm_Id(f.getId()));
                    return version;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAssessmentVersions(Long assessmentId) {
        Assessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new RuntimeException("Assessment not found with id: " + assessmentId));

        return assessmentRepository.findBySessionIdOrderByVersionDesc(assessment.getSession().getId()).stream()
                .map(a -> {
                    Map<String, Object> version = new LinkedHashMap<>();
                    version.put("id", a.getId());
                    version.put("version", a.getVersion());
                    version.put("isCurrentVersion", a.getIsCurrentVersion());
                    version.put("effectiveFrom", a.getEffectiveFrom());
                    version.put("previousVersionId", a.getPreviousVersionId()); // null for v1 — fine here
                    version.put("title", a.getTitle());
                    version.put("assessmentStatus", a.getAssessmentStatus().name());
                    version.put("questionCount", questionRepository.countByAssessment_Id(a.getId()));
                    return version;
                })
                .toList();
    }
}
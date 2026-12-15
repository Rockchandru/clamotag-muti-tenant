package com.tamsen.rfidreport.service;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamsen.rfidreport.dto.FormFieldRequest;
import com.tamsen.rfidreport.exception.SessionNotFoundException;
import com.tamsen.rfidreport.model.FormField;
import com.tamsen.rfidreport.model.RegistrationForm;
import com.tamsen.rfidreport.model.Session;
import com.tamsen.rfidreport.repository.RegistrationFormRepository;
import com.tamsen.rfidreport.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class RegistrationFormService {

    private final RegistrationFormRepository formRepository;
    private final SessionRepository sessionRepository;
    private final ObjectMapper objectMapper;
    private final VersioningService versioningService;

    // ── Create form for session ───────────────────────────────────────────────

    @Transactional
    public RegistrationForm createForm(Long sessionId, String formTitle) {
        Session session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException(sessionId));

        // CHANGED: check CURRENT version only
        if (formRepository.existsBySessionIdAndIsCurrentVersionTrue(sessionId)) {
            throw new IllegalArgumentException("A registration form already exists for this session.");
        }

        RegistrationForm form = RegistrationForm.builder()
                .session(session)
                .formTitle(formTitle != null ? formTitle : "Registration Form")
                .isPublished(false)
                .version(1)
                .isCurrentVersion(true)
                .effectiveFrom(java.time.LocalDateTime.now())
                .previousVersionId(null)
                .build();

        form = formRepository.save(form);
        log.info("[FORM] Created form id={} for session id={}", form.getId(), sessionId);
        return form;
    }

    // ── Add field ─────────────────────────────────────────────────────────────

    @Transactional
    public RegistrationForm addField(Long formId, FormFieldRequest req) {
        // CHANGED: instead of blocking published forms, transparently clone to v2
        RegistrationForm form = findFormById(formId);
        form = versioningService.ensureEditableForm(form);

        // Reload with fields so the in-memory collection is populated (v2 clone)
        form = formRepository.findByIdWithFields(form.getId()).orElse(form);
        ensureFieldsNotNull(form);

        FormField field = buildField(form, req);
        form.getFormFields().add(field);

        form = formRepository.save(form);
        log.info("[FORM] Added field '{}' to form id={} (v{})",
                req.getFieldLabel(), form.getId(), form.getVersion());
        return form;
    }

    // ── Edit field ────────────────────────────────────────────────────────────

    @Transactional
    public RegistrationForm editField(Long formId, Long fieldId, FormFieldRequest req) {
        // CHANGED: instead of blocking published forms, transparently clone to v2
        RegistrationForm form = findFormById(formId);
        form = versioningService.ensureEditableForm(form);

        // Reload with fields so the in-memory collection is populated
        form = formRepository.findByIdWithFields(form.getId()).orElse(form);
        ensureFieldsNotNull(form);

        // Find the field — handle v1→v2 field remapping
        FormField field = findFieldInFormOrRemap(form, fieldId, req.getFieldKey());

        field.setFieldLabel(req.getFieldLabel());
        field.setFieldKey(req.getFieldKey());
        field.setFieldType(req.getFieldType());
        field.setOptionsJson(serialiseOptions(req.getOptions()));
        field.setIsRequired(req.getIsRequired());
        field.setPlaceholder(req.getPlaceholder());
        if (req.getDisplayOrder() != null) field.setDisplayOrder(req.getDisplayOrder());

        form = formRepository.save(form);
        log.info("[FORM] Edited field id={} in form id={} (v{})",
                field.getId(), formId, form.getVersion());
        return form;
    }

    // ── Delete field ──────────────────────────────────────────────────────────

    @Transactional
    public RegistrationForm deleteField(Long formId, Long fieldId) {
        // CHANGED: instead of blocking published forms, transparently clone to v2
        RegistrationForm form = findFormById(formId);
        form = versioningService.ensureEditableForm(form);

        // Reload with fields so the in-memory collection is populated
        form = formRepository.findByIdWithFields(form.getId()).orElse(form);
        ensureFieldsNotNull(form);

        // Find the field — handle v1→v2 field remapping
        FormField field = findFieldInFormOrRemap(form, fieldId, null);

        boolean removed = form.getFormFields().remove(field);
        if (!removed) throw new IllegalArgumentException("Field not found: " + fieldId);

        form = formRepository.save(form);
        log.info("[FORM] Deleted field id={} from form id={} (v{})",
                fieldId, formId, form.getVersion());
        return form;
    }

    // ── Reorder fields ────────────────────────────────────────────────────────

    @Transactional
    public RegistrationForm reorderFields(Long formId, List<Long> orderedFieldIds) {
        RegistrationForm form = findFormById(formId);

        // Versioning: reorder doesn't need to clone (display order is cosmetic)
        // but we keep the same guard for consistency
        form = formRepository.findByIdWithFields(formId).orElse(form);
        ensureFieldsNotNull(form);

        for (int i = 0; i < orderedFieldIds.size(); i++) {
            Long fid = orderedFieldIds.get(i);
            int finalI = i;
            form.getFormFields().stream()
                    .filter(f -> f.getId().equals(fid))
                    .findFirst()
                    .ifPresent(f -> f.setDisplayOrder(finalI));
        }

        form = formRepository.save(form);
        log.info("[FORM] Reordered {} fields in form id={}", orderedFieldIds.size(), formId);
        return form;
    }

    // ── Publish ───────────────────────────────────────────────────────────────

    @Transactional
    public RegistrationForm publishForm(Long formId) {
        RegistrationForm form = findFormById(formId);
        form = formRepository.findByIdWithFields(formId).orElse(form);
        ensureFieldsNotNull(form);

        if (form.getFormFields().isEmpty()) {
            throw new IllegalArgumentException("Cannot publish a form with no fields.");
        }
        form.setIsPublished(true);
        form = formRepository.save(form);
        log.info("[FORM] Published form id={} (v{})", formId, form.getVersion());
        return form;
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * CHANGED: now returns the CURRENT version with fields loaded.
     */
    @Transactional(readOnly = true)
    public RegistrationForm findBySessionId(Long sessionId) {
        RegistrationForm form = formRepository.findCurrentVersionBySessionIdWithFields(sessionId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No registration form found for session id: " + sessionId));
        return ensureFieldsNotNull(form);
    }

    @Transactional(readOnly = true)
    public RegistrationForm findFormById(Long formId) {
        RegistrationForm form = formRepository.findByIdWithFields(formId)
                .orElseThrow(() -> new IllegalArgumentException("Form not found: " + formId));
        return ensureFieldsNotNull(form);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Finds a field by ID. If the ID belongs to an old version (v1) but we're
     * now on v2, find the corresponding field in v2 by fieldKey.
     */
    private FormField findFieldInFormOrRemap(RegistrationForm form, Long fieldId, String fieldKeyHint) {
        // First, try direct ID match (field belongs to current version)
        for (FormField f : form.getFormFields()) {
            if (f.getId().equals(fieldId)) {
                return f;
            }
        }

        // If not found, the fieldId is from an old version — remap by fieldKey
        if (fieldKeyHint != null) {
            for (FormField f : form.getFormFields()) {
                if (fieldKeyHint.equals(f.getFieldKey())) {
                    log.info("[FORM] Remapped field id={} to id={} by fieldKey='{}'",
                            fieldId, f.getId(), fieldKeyHint);
                    return f;
                }
            }
        }

        throw new IllegalArgumentException("Field not found: " + fieldId);
    }

    private RegistrationForm ensureFieldsNotNull(RegistrationForm form) {
        if (form.getFormFields() == null) {
            form.setFormFields(new ArrayList<>());
        }
        return form;
    }

    private FormField buildField(RegistrationForm form, FormFieldRequest req) {
        return FormField.builder()
                .registrationForm(form)
                .fieldLabel(req.getFieldLabel())
                .fieldKey(req.getFieldKey())
                .fieldType(req.getFieldType())
                .optionsJson(serialiseOptions(req.getOptions()))
                .isRequired(req.getIsRequired())
                .placeholder(req.getPlaceholder())
                .displayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0)
                .build();
    }

    private String serialiseOptions(List<String> options) {
        if (options == null || options.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(options);
        } catch (JsonProcessingException e) {
            log.warn("[FORM] Could not serialise options: {}", e.getMessage());
            return null;
        }
    }

    public List<String> deserialiseOptions(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (JsonProcessingException e) {
            log.warn("[FORM] Could not deserialise options: {}", e.getMessage());
            return new ArrayList<>();
        }
    }
}
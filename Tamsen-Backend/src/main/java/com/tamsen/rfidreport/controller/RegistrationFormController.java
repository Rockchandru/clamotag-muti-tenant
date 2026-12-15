package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.dto.FormFieldRequest;
import com.tamsen.rfidreport.model.RegistrationForm;
import com.tamsen.rfidreport.service.RegistrationFormService;
import com.tamsen.rfidreport.service.VersioningService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Dynamic Registration Form Builder API
 * Base path: /api/registration-forms
 *
 * BUG FIX #9: createForm now accepts JSON body instead of @RequestParam
 * so frontend clients that send application/json don't get 400 errors.
 */
@RestController
@RequestMapping("/api/registration-forms")
@RequiredArgsConstructor
@Slf4j
public class RegistrationFormController {

    private final RegistrationFormService formService;
    private final VersioningService  versioningService;


    /**
     * POST /api/registration-forms
     * Create a registration form for a session.
     *
     * Request body:
     * { "sessionId": 1, "formTitle": "Safety Training Registration Form" }
     */
    @PostMapping
    public ResponseEntity<ApiResponse<RegistrationForm>> createForm(
            @RequestBody CreateFormRequest request) {
        log.info("[API] POST /api/registration-forms sessionId={}", request.getSessionId());
        RegistrationForm form = formService.createForm(
                request.getSessionId(),
                request.getFormTitle() != null ? request.getFormTitle() : "Registration Form");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Registration form created.", form));
    }

    /**
     * GET /api/registration-forms/session/{sessionId}
     * Get the form for a session including all its fields.
     */
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<RegistrationForm>> getFormBySession(
            @PathVariable Long sessionId) {
        return ResponseEntity.ok(
                ApiResponse.success("Success.", formService.findBySessionId(sessionId)));
    }

    /**
     * GET /api/registration-forms/{formId}
     */
    @GetMapping("/{formId}")
    public ResponseEntity<ApiResponse<RegistrationForm>> getForm(@PathVariable Long formId) {
        return ResponseEntity.ok(
                ApiResponse.success("Success.", formService.findFormById(formId)));
    }

    /**
     * POST /api/registration-forms/{formId}/fields
     * Add a field to the form (blocked if form is published).
     */
    @PostMapping("/{formId}/fields")
    public ResponseEntity<ApiResponse<RegistrationForm>> addField(
            @PathVariable Long formId,
            @Valid @RequestBody FormFieldRequest request) {
        log.info("[API] POST /api/registration-forms/{}/fields label={}",
                formId, request.getFieldLabel());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Field added.", formService.addField(formId, request)));
    }

    /**
     * PUT /api/registration-forms/{formId}/fields/{fieldId}
     * Edit an existing field (blocked if form is published).
     */
    @PutMapping("/{formId}/fields/{fieldId}")
    public ResponseEntity<ApiResponse<RegistrationForm>> editField(
            @PathVariable Long formId,
            @PathVariable Long fieldId,
            @Valid @RequestBody FormFieldRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Field updated.",
                formService.editField(formId, fieldId, request)));
    }

    /**
     * DELETE /api/registration-forms/{formId}/fields/{fieldId}
     * Delete a field (blocked if form is published).
     */
    @DeleteMapping("/{formId}/fields/{fieldId}")
    public ResponseEntity<ApiResponse<Void>> deleteField(
            @PathVariable Long formId,
            @PathVariable Long fieldId) {
        formService.deleteField(formId, fieldId);
        return ResponseEntity.ok(ApiResponse.success("Field deleted."));
    }

    /**
     * PATCH /api/registration-forms/{formId}/reorder
     * Body: [3, 1, 4, 2]  — ordered list of field IDs
     */
    @PatchMapping("/{formId}/reorder")
    public ResponseEntity<ApiResponse<RegistrationForm>> reorderFields(
            @PathVariable Long formId,
            @RequestBody List<Long> orderedFieldIds) {
        return ResponseEntity.ok(ApiResponse.success("Fields reordered.",
                formService.reorderFields(formId, orderedFieldIds)));
    }

    /**
     * PATCH /api/registration-forms/{formId}/publish
     * Publish the form — after this, students can see and submit it.
     */
    @PatchMapping("/{formId}/publish")
    public ResponseEntity<ApiResponse<RegistrationForm>> publishForm(
            @PathVariable Long formId) {
        return ResponseEntity.ok(ApiResponse.success("Form published.",
                formService.publishForm(formId)));
    }


    // ═══ NEW ENDPOINT (spec Part B.3) ═══

    /**
     * GET /api/registration-forms/{formId}/versions
     * Lists all versions of a form (inspector audit/history view).
     */
    @GetMapping("/{formId}/versions")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getFormVersions(@PathVariable Long formId) {
        return ResponseEntity.ok(ApiResponse.success("Success.", versioningService.getFormVersions(formId)));
    }


    // ── Inner DTO for createForm request body ─────────────────────────────────
    @lombok.Getter @lombok.Setter @lombok.NoArgsConstructor
    public static class CreateFormRequest {
        private Long   sessionId;
        private String formTitle;
    }
}

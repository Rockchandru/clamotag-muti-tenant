package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.model.CertificateTemplate;
import com.tamsen.rfidreport.repository.CertificateTemplateRepository;
import com.tamsen.rfidreport.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
/**
 * Certificate Template Designer API
 * Base path: /api/certificate-templates
 *
 * A template can be GLOBAL (sessionId omitted) or SESSION-SPECIFIC
 * (sessionId provided). Certificate generation for a given session
 * looks for that session's active template first, and falls back to
 * the active global template if none exists. See getActiveTemplateForSession().
 */
@RestController
@RequestMapping("/api/certificate-templates")
@RequiredArgsConstructor
@Slf4j
public class CertificateTemplateController {

    private final CertificateTemplateRepository templateRepository;
    private final FileStorageService fileStorageService;

    /**
     * POST /api/certificate-templates
     * sessionId is OPTIONAL:
     *   - omitted  -> creates a GLOBAL template
     *   - provided -> creates a template scoped to that session only
     */
    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<CertificateTemplate>> createTemplate(
            @RequestParam String templateName,
            @RequestParam String certificateTitle,
            @RequestParam(required = false) String footerText,
            @RequestParam(required = false) String bodyContent,
            @RequestParam(required = false) MultipartFile logo,
            @RequestParam(required = false) MultipartFile signature,
            @RequestParam(required = false) MultipartFile background,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(defaultValue = "ADMIN") String createdBy) {

        log.info("[API] POST /api/certificate-templates name={} sessionId={}", templateName, sessionId);

        String logoPath       = logo       != null ? fileStorageService.store(logo,       FileStorageService.DIR_LOGOS)      : null;
        String signaturePath  = signature  != null ? fileStorageService.store(signature,  FileStorageService.DIR_SIGNATURES) : null;
        String backgroundPath = background != null ? fileStorageService.store(background, FileStorageService.DIR_TEMPLATES)  : null;

        // New template becomes the active one in its scope; deactivate siblings in that same scope.
        deactivateScope(sessionId);

        CertificateTemplate template = CertificateTemplate.builder()
                .templateName(templateName)
                .certificateTitle(certificateTitle)
                .footerText(footerText)
                .bodyContent(bodyContent)
                .logoPath(logoPath)
                .signaturePath(signaturePath)
                .backgroundImagePath(backgroundPath)
                .sessionId(sessionId)
                .isActive(true)
                .createdBy(createdBy)
                .build();

        template = templateRepository.save(template);
        log.info("[API] Certificate template created id={} sessionId={}", template.getId(), sessionId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Certificate template created.", template));
    }

    /** GET /api/certificate-templates — every template, any scope. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<CertificateTemplate>>> listTemplates() {
        return ResponseEntity.ok(ApiResponse.success("Success.", templateRepository.findAll()));
    }

    /** GET /api/certificate-templates/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<CertificateTemplate>> getTemplate(@PathVariable Long id) {
        CertificateTemplate t = templateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Template not found: " + id));
        return ResponseEntity.ok(ApiResponse.success("Success.", t));
    }

    /** GET /api/certificate-templates/global — only global (fallback) templates. */
    @GetMapping("/global")
    public ResponseEntity<ApiResponse<List<CertificateTemplate>>> listGlobalTemplates() {
        return ResponseEntity.ok(ApiResponse.success(
                "Success.", templateRepository.findBySessionIdIsNullOrderByCreatedAtDesc()));
    }

    /** GET /api/certificate-templates/session/{sessionId} — templates created for one session. */
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ApiResponse<List<CertificateTemplate>>> listTemplatesForSession(
            @PathVariable Long sessionId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Success.", templateRepository.findBySessionIdOrderByCreatedAtDesc(sessionId)));
    }

    /** GET /api/certificate-templates/active — the active GLOBAL template only. */
    @GetMapping("/active")
    public ResponseEntity<ApiResponse<CertificateTemplate>> getActiveTemplate() {
        CertificateTemplate t = templateRepository
                .findFirstByIsActiveTrueAndSessionIdIsNullOrderByCreatedAtDesc()
                .orElseThrow(() -> new IllegalArgumentException("No active global template found."));
        return ResponseEntity.ok(ApiResponse.success("Success.", t));
    }

    /**
     * GET /api/certificate-templates/session/{sessionId}/active
     * The template that will ACTUALLY be used for this session's certificates:
     *   1) that session's own active template, if any
     *   2) otherwise the active global template
     * Frontend uses this to show "this is what Session X's certificate will look like".
     */
    @GetMapping("/session/{sessionId}/active")
    public ResponseEntity<ApiResponse<CertificateTemplate>> getActiveTemplateForSession(
            @PathVariable Long sessionId) {
        CertificateTemplate t = templateRepository
                .findFirstBySessionIdAndIsActiveTrueOrderByCreatedAtDesc(sessionId)
                .or(templateRepository::findFirstByIsActiveTrueAndSessionIdIsNullOrderByCreatedAtDesc)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No active template found for session " + sessionId + " and no global fallback exists."));
        return ResponseEntity.ok(ApiResponse.success("Success.", t));
    }

    /**
     * PATCH /api/certificate-templates/{id}/activate
     * Activates this template and deactivates every OTHER template in the
     * SAME scope only (same sessionId, or the global bucket if sessionId is null).
     * Activating a session-specific template never disturbs the global
     * template or any other session's template.
     */
    @PatchMapping("/{id}/activate")
    public ResponseEntity<ApiResponse<CertificateTemplate>> activateTemplate(@PathVariable Long id) {
        CertificateTemplate target = templateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Template not found: " + id));

        deactivateScope(target.getSessionId());

        target.setIsActive(true);
        target = templateRepository.save(target);
        return ResponseEntity.ok(ApiResponse.success("Template activated.", target));
    }

    /** DELETE /api/certificate-templates/{id} */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteTemplate(@PathVariable Long id) {
        templateRepository.deleteById(id);
        return ResponseEntity.ok(ApiResponse.success("Template deleted."));
    }

    private void deactivateScope(Long sessionId) {
        List<CertificateTemplate> scoped = sessionId == null
                ? templateRepository.findBySessionIdIsNullOrderByCreatedAtDesc()
                : templateRepository.findBySessionIdOrderByCreatedAtDesc(sessionId);

        scoped.forEach(t -> {
            if (Boolean.TRUE.equals(t.getIsActive())) {
                t.setIsActive(false);
                templateRepository.save(t);
            }
        });
    }
}
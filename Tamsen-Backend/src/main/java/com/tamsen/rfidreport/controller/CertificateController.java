package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.model.AssessmentAttempt;
import com.tamsen.rfidreport.model.Certificate;
import com.tamsen.rfidreport.repository.AssessmentAttemptRepository;
import com.tamsen.rfidreport.repository.CertificateRepository;
import com.tamsen.rfidreport.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Certificate + Assessment Response PDF Download API
 * Base path: /api/certificates
 */
@RestController
@RequestMapping("/api/certificates")
@RequiredArgsConstructor
@Slf4j
public class CertificateController {

    private final CertificateRepository certificateRepository;
    private final AssessmentAttemptRepository attemptRepository;
    private final FileStorageService fileStorageService;

    // ═══════════════════════════════════════════════════════════════
    // CERTIFICATE METADATA
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Certificate>> getCertificate(@PathVariable Long id) {
        Certificate cert = certificateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Certificate not found: " + id));
        return ResponseEntity.ok(ApiResponse.success("Success.", cert));
    }

    @GetMapping("/number/{certNumber}")
    public ResponseEntity<ApiResponse<Certificate>> getByNumber(@PathVariable String certNumber) {
        Certificate cert = certificateRepository.findByCertificateNumber(certNumber)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Certificate not found: " + certNumber));
        return ResponseEntity.ok(ApiResponse.success("Success.", cert));
    }

    // ═══════════════════════════════════════════════════════════════
    // CERTIFICATE PDF — DOWNLOAD
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> downloadCertificate(@PathVariable Long id) {
        log.info("[API] GET /api/certificates/{}/download", id);
        Certificate cert = certificateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Certificate not found: " + id));
        byte[] content = fileStorageService.read(cert.getFilePath());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + cert.getCertificateNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }

    @GetMapping("/attempt/{attemptId}/download")
    public ResponseEntity<byte[]> downloadByAttempt(@PathVariable Long attemptId) {
        log.info("[API] GET /api/certificates/attempt/{}/download", attemptId);
        Certificate cert = certificateRepository.findByAttemptId(attemptId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Certificate not found for attempt: " + attemptId));
        byte[] content = fileStorageService.read(cert.getFilePath());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + cert.getCertificateNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }

    // ═══════════════════════════════════════════════════════════════
    // CERTIFICATE PDF — VIEW (inline)
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}/view")
    public ResponseEntity<byte[]> viewCertificate(@PathVariable Long id) {
        log.info("[API] GET /api/certificates/{}/view", id);
        Certificate cert = certificateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Certificate not found: " + id));
        byte[] content = fileStorageService.read(cert.getFilePath());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + cert.getCertificateNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }

    /**
     * NEW: GET /api/certificates/attempt/{attemptId}/view
     * View the certificate inline by ATTEMPT id (not certificate id).
     * This is the endpoint the Assessment Results "View Certificate"
     * button needs — the frontend only ever has the attempt id in
     * that table, never the certificate's own id.
     */
    @GetMapping("/attempt/{attemptId}/view")
    public ResponseEntity<byte[]> viewByAttempt(@PathVariable Long attemptId) {
        log.info("[API] GET /api/certificates/attempt/{}/view", attemptId);
        Certificate cert = certificateRepository.findByAttemptId(attemptId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Certificate not found for attempt: " + attemptId));
        byte[] content = fileStorageService.read(cert.getFilePath());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + cert.getCertificateNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }

    // ═══════════════════════════════════════════════════════════════
    // ASSESSMENT RESPONSE PDF — DOWNLOAD + VIEW
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/attempt/{attemptId}/response/download")
    public ResponseEntity<byte[]> downloadResponsePdf(@PathVariable Long attemptId) {
        log.info("[API] GET /api/certificates/attempt/{}/response/download", attemptId);
        AssessmentAttempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Attempt not found: " + attemptId));
        if (attempt.getResponsePdfPath() == null || attempt.getResponsePdfPath().isBlank()) {
            throw new IllegalArgumentException(
                    "Response PDF not yet generated for attempt: " + attemptId);
        }
        byte[] content = fileStorageService.read(attempt.getResponsePdfPath());
        String fileName = "response_attempt_" + attemptId + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }

    @GetMapping("/attempt/{attemptId}/response/view")
    public ResponseEntity<byte[]> viewResponsePdf(@PathVariable Long attemptId) {
        log.info("[API] GET /api/certificates/attempt/{}/response/view", attemptId);
        AssessmentAttempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Attempt not found: " + attemptId));
        if (attempt.getResponsePdfPath() == null || attempt.getResponsePdfPath().isBlank()) {
            throw new IllegalArgumentException(
                    "Response PDF not yet generated for attempt: " + attemptId);
        }
        byte[] content = fileStorageService.read(attempt.getResponsePdfPath());
        String fileName = "response_attempt_" + attemptId + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(content);
    }
}
package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.dto.ApiResponse;
import com.tamsen.rfidreport.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * File Upload / Download / Delete API
 *
 * Base path: /api/files
 *
 * Directory targets (use ?directory= param):
 *   logos       → company/logos
 *   signatures  → company/signatures
 *   certificates → certificates
 *   reports      → assessment-reports
 *   templates    → templates
 */
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
@Slf4j
public class FileController {

    private final FileStorageService fileStorageService;

    private static final Map<String, String> DIR_MAP = Map.of(
            "logos",        FileStorageService.DIR_LOGOS,
            "signatures",   FileStorageService.DIR_SIGNATURES,
            "certificates", FileStorageService.DIR_CERTIFICATES,
            "reports",      FileStorageService.DIR_REPORTS,
            "templates",    FileStorageService.DIR_TEMPLATES,
            "temporary",    FileStorageService.DIR_TEMPORARY
    );

    /**
     * POST /api/files/upload?directory=logos
     * Upload a file to the specified sub-directory.
     *
     * Allowed types: PNG, JPG, JPEG, PDF
     * Max size: 10 MB
     *
     * Response: { "success": true, "message": "...", "data": { "filePath": "..." } }
     */
    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "temporary") String directory) {
        log.info("[API] POST /api/files/upload dir={} name={}",
                directory, file.getOriginalFilename());

        String subDir    = DIR_MAP.getOrDefault(directory, FileStorageService.DIR_TEMPORARY);
        String savedPath = fileStorageService.store(file, subDir);

        return ResponseEntity.ok(ApiResponse.success(
                "File uploaded successfully.",
                Map.of("filePath", savedPath, "directory", directory)));
    }

    /**
     * GET /api/files/download?filePath=certificates/CERT-2026-00001.pdf
     * Download a file by its relative path.
     *
     * Returns binary content with appropriate Content-Disposition header.
     */
    @GetMapping("/download")
    public ResponseEntity<byte[]> downloadFile(@RequestParam String filePath) {
        log.info("[API] GET /api/files/download path={}", filePath);
        byte[] content = fileStorageService.read(filePath);

        String fileName = filePath.contains("/")
                ? filePath.substring(filePath.lastIndexOf('/') + 1)
                : filePath;

        MediaType mediaType = filePath.endsWith(".pdf")
                ? MediaType.APPLICATION_PDF
                : MediaType.IMAGE_PNG;

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\"")
                .contentType(mediaType)
                .body(content);
    }

    /**
     * DELETE /api/files?filePath=temporary/abc123_logo.png
     * Delete a file by its relative path.
     */
    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> deleteFile(@RequestParam String filePath) {
        log.info("[API] DELETE /api/files path={}", filePath);
        fileStorageService.delete(filePath);
        return ResponseEntity.ok(ApiResponse.success("File deleted."));
    }


    // ── NEW ENDPOINT 1 ────────────────────────────────────────────────────────

    /**
     * GET /api/files/list?directory=logos
     * Lists all files currently stored under the given directory.
     * Each entry includes a ready-made "viewUrl" the frontend can drop
     * straight into an <img src="..."> without building the URL itself.
     */
    @GetMapping("/list")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listFiles(
            @RequestParam(defaultValue = "temporary") String directory) {
        log.info("[API] GET /api/files/list dir={}", directory);
        String subDir = DIR_MAP.getOrDefault(directory, FileStorageService.DIR_TEMPORARY);
        List<Map<String, Object>> files = fileStorageService.listFiles(subDir);
        files.forEach(f -> f.put("viewUrl", "/api/files/view?filePath=" + f.get("filePath")));
        return ResponseEntity.ok(ApiResponse.success("Success.", files));
    }

    // ── NEW ENDPOINT 2 ────────────────────────────────────────────────────────

    /**
     * GET /api/files/view?filePath=company/logos/uuid_logo.png
     * Same content as /download, but sets Content-Disposition: inline so the
     * browser renders the file (image preview / PDF preview) instead of
     * forcing a download. Use this URL directly in <img src="..."> tags.
     */
    @GetMapping("/view")
    public ResponseEntity<byte[]> viewFile(@RequestParam String filePath) {
        log.info("[API] GET /api/files/view path={}", filePath);
        byte[] content = fileStorageService.read(filePath);

        String fileName = filePath.contains("/")
                ? filePath.substring(filePath.lastIndexOf('/') + 1)
                : filePath;

        MediaType mediaType = resolveMediaType(filePath);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileName + "\"")
                .contentType(mediaType)
                .body(content);
    }

    private MediaType resolveMediaType(String filePath) {
        String lower = filePath.toLowerCase();
        if (lower.endsWith(".pdf")) return MediaType.APPLICATION_PDF;
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return MediaType.IMAGE_JPEG;
        return MediaType.IMAGE_PNG;
    }
}

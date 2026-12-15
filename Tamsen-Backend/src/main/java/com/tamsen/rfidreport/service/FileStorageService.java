package com.tamsen.rfidreport.service;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.stream.Stream;

/**
 * Local file system storage service.
 *
 * Directory layout (all under storage.root.path):
 *   storage/
 *     company/logos/
 *     company/signatures/
 *     certificates/
 *     assessment-reports/
 *     templates/
 *     temporary/
 *
 * Files are never overwritten; a UUID prefix guarantees uniqueness.
 */
@Service
@Slf4j
public class FileStorageService {

    private static final List<String> ALLOWED_TYPES =
            List.of("image/png", "image/jpg", "image/jpeg", "application/pdf");
    private static final long MAX_SIZE_BYTES = 10L * 1024 * 1024; // 10 MB

    @Value("${assessment.storage.root-path:storage}")
    private String rootPath;

    // ── Sub-directory constants ───────────────────────────────────────────────

    public static final String DIR_LOGOS        = "company/logos";
    public static final String DIR_SIGNATURES   = "company/signatures";
    public static final String DIR_CERTIFICATES = "certificates";
    public static final String DIR_REPORTS      = "assessment-reports";
    public static final String DIR_TEMPLATES    = "templates";
    public static final String DIR_TEMPORARY    = "temporary";

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Validate and store an uploaded file.
     *
     * @param file      incoming multipart file
     * @param subDir    target sub-directory (use DIR_* constants)
     * @return relative path from storage root, e.g. "certificates/CERT-2026-00001.pdf"
     */
    public String store(MultipartFile file, String subDir) {
        validate(file);
        String fileName = UUID.randomUUID() + "_" + sanitise(file.getOriginalFilename());
        Path target = resolveDir(subDir).resolve(fileName);
        try {
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            String relativePath = subDir + "/" + fileName;
            log.info("[FILE_STORE] Stored file: {}", relativePath);
            return relativePath;
        } catch (IOException ex) {
            log.error("[FILE_STORE] Failed to store file {}: {}", fileName, ex.getMessage(), ex);
            throw new RuntimeException("File storage failed: " + ex.getMessage(), ex);
        }
    }

    /**
     * Store raw bytes (used by PDF generators).
     *
     * @param bytes    raw content
     * @param subDir   target sub-directory
     * @param fileName desired file name (no UUID prefix – caller controls uniqueness)
     * @return relative path
     */
    public String storeBytes(byte[] bytes, String subDir, String fileName) {
        Path target = resolveDir(subDir).resolve(fileName);
        try {
            Files.write(target, bytes,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            String relativePath = subDir + "/" + fileName;
            log.info("[FILE_STORE] Stored bytes: {}", relativePath);
            return relativePath;
        } catch (IOException ex) {
            log.error("[FILE_STORE] Failed to store bytes {}: {}", fileName, ex.getMessage(), ex);
            throw new RuntimeException("File storage failed: " + ex.getMessage(), ex);
        }
    }

    /**
     * Read a file as bytes (for attachment / download).
     *
     * @param relativePath path returned by store() or storeBytes()
     */
    public byte[] read(String relativePath) {
        Path file = Paths.get(rootPath).resolve(relativePath);
        if (!Files.exists(file)) {
            log.warn("[FILE_READ] File not found: {}", relativePath);
            throw new RuntimeException("File not found: " + relativePath);
        }
        try {
            return Files.readAllBytes(file);
        } catch (IOException ex) {
            log.error("[FILE_READ] Failed to read {}: {}", relativePath, ex.getMessage(), ex);
            throw new RuntimeException("Failed to read file: " + ex.getMessage(), ex);
        }
    }

    /**
     * Delete a file by relative path.
     */
    public void delete(String relativePath) {
        Path file = Paths.get(rootPath).resolve(relativePath);
        try {
            boolean deleted = Files.deleteIfExists(file);
            log.info("[FILE_DELETE] {} → deleted={}", relativePath, deleted);
        } catch (IOException ex) {
            log.warn("[FILE_DELETE] Failed to delete {}: {}", relativePath, ex.getMessage());
        }
    }

    /**
     * Resolve the absolute Path for a sub-directory, creating it if needed.
     */
    public Path resolveDir(String subDir) {
        Path dir = Paths.get(rootPath).resolve(subDir);
        try {
            Files.createDirectories(dir);
        } catch (IOException ex) {
            throw new RuntimeException("Cannot create storage directory: " + dir, ex);
        }
        return dir;
    }

    // ── Validation ────────────────────────────────────────────────────────────

    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is empty.");
        }
        if (file.getSize() > MAX_SIZE_BYTES) {
            throw new IllegalArgumentException("File size exceeds allowed limit.");
        }
        String ct = file.getContentType();
        if (ct == null || !ALLOWED_TYPES.contains(ct.toLowerCase())) {
            throw new IllegalArgumentException("Unsupported file type.");
        }
    }


    // ── NEW METHOD ────────────────────────────────────────────────────────────

    /**
     * List all files physically stored under a given sub-directory.
     * Used by the frontend to re-populate "already uploaded" images
     * after a page refresh, since upload API alone doesn't persist
     * a retrievable list anywhere.
     *
     * @param subDir target sub-directory (use DIR_* constants)
     * @return list of file metadata maps, newest first
     */
    public List<Map<String, Object>> listFiles(String subDir) {
        Path dir = resolveDir(subDir);
        List<Map<String, Object>> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong((Path p) -> {
                        try { return Files.getLastModifiedTime(p).toMillis(); }
                        catch (IOException e) { return 0L; }
                    }).reversed())
                    .toList();

            for (Path p : files) {
                BasicFileAttributes attrs = Files.readAttributes(p, BasicFileAttributes.class);
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("filePath", subDir + "/" + p.getFileName());
                entry.put("fileName", p.getFileName().toString());
                entry.put("sizeBytes", attrs.size());
                entry.put("lastModified", attrs.lastModifiedTime().toString());
                result.add(entry);
            }
        } catch (IOException ex) {
            log.error("[FILE_LIST] Failed to list directory {}: {}", subDir, ex.getMessage(), ex);
            throw new RuntimeException("Failed to list files: " + ex.getMessage(), ex);
        }
        return result;
    }

    private String sanitise(String original) {
        if (original == null) return "file";
        return original.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}

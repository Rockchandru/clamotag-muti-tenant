package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import com.tamsen.rfidreport.repository.OfflineReportRepository;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;
import com.tamsen.rfidreport.util.CryptoUtil;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;


import org.springframework.stereotype.Component;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import java.util.Date;
import java.time.Instant;
import org.springframework.scheduling.support.CronExpression;


import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * EmailScheduler - sends per-location PDF reports (tower summary + non-punching).
 * Key guarantees:
 *  - attachments are built per-location and sent per-location (no cross-location merging)
 *  - recipients are resolved per-location (resolveForLocation)
 *  - persistence for location TOs and CCs via encrypted files
 */
@Component
public class EmailScheduler {

    private static final Logger logger = LoggerFactory.getLogger(EmailScheduler.class);

    private final Emailservices emailService;
    private final EmployeeSwipeRepository repository;
    private final PdfReportGenerator pdfReportGenerator;
    private final SummaryService summaryService;
    private final NameMappingRepository nameMappingRepository;
    private final OfflineReportRepository offlineRepo;
    private final JdbcTemplate jdbc;

    // Persisted global CC list (order preserved)
    private final List<String> ccRecipients = new CopyOnWriteArrayList<>();

    // Legacy single TO map for backward compatibility (first element view)
    private final Map<String, String> locationRecipientMap = new LinkedHashMap<>();

    // Multi-TO support: location -> ordered list of TO emails (preserves insertion order)
    private final ConcurrentMap<String, List<String>> locationTo = new ConcurrentHashMap<>();

    // Per-location CCs: location -> ordered list of CC emails
    private final ConcurrentMap<String, List<String>> locationCc = new ConcurrentHashMap<>();

    // Set view of global CCs for dedupe/lookup
    private final Set<String> globalCcSet = Collections.newSetFromMap(new ConcurrentHashMap<>());

    // scheduler log 
    private static final String SCHEDULER_NAME = "EmailScheduler";

    private volatile boolean cronEnabled = true;
    private boolean testMode = false;

    @Value("${report.daysAgo:1}")
    private int daysAgo;

    @Value("${recipients.file.path}")
    public String recipientsFilePath;

    @Value("${cc.file.path}")
    public String ccFilePath;

    @Value("${send.email.expression}") //scheduler log 
    private String emailCron;

    public EmailScheduler(Emailservices emailService,
                          EmployeeSwipeRepository repository,
                          PdfReportGenerator pdfReportGenerator,
                          SummaryService summaryService,
                          NameMappingRepository nameMappingRepository,
                          OfflineReportRepository offlineRepo, JdbcTemplate jdbc) {
        this.emailService = emailService;
        this.repository = repository;
        this.pdfReportGenerator = pdfReportGenerator;
        this.summaryService = summaryService;
        this.nameMappingRepository = nameMappingRepository;
        this.offlineRepo = offlineRepo;
        this.jdbc = jdbc;
    }

    @PostConstruct
    public void loadRecipients() {
        loadLocationRecipientsFromFile();
        loadEmails(ccFilePath, ccRecipients, "CC");
        // sync list -> set (normalize valid emails)
        globalCcSet.clear();
        for (String e : ccRecipients) {
            if (e == null) continue;
            String norm = e.trim().toLowerCase();
            if (EmailValidation.isValid(norm)) globalCcSet.add(norm);
        }
        loadLocationCcFromFile();

        // add at end of loadRecipients() log will show the all details

        int totalLocationEntries = locationTo.size();
        int totalGlobalCc = globalCcSet.size();
        int totalRecipientsAcrossLocations = locationTo.values().stream().mapToInt(List::size).sum();
        logger.info("Recipients loaded: locations={} totalRecipientsAcrossLocations={} globalCc={}",
                totalLocationEntries, totalRecipientsAcrossLocations, totalGlobalCc);

    }

    @EventListener(ApplicationReadyEvent.class)
    public void logStartupAndLastRun() {
        logger.info("Application started at: {}", Instant.now());

        // Last run from DB if available
        if (jdbc != null) {
            try {
                Map<String, Object> last = jdbc.queryForMap(
                        "SELECT actual_start, status FROM scheduler_runs WHERE scheduler_name = ? ORDER BY actual_start DESC LIMIT 1",
                        SCHEDULER_NAME
                );
                logger.info("Last scheduler run: start={} status={}", last.get("actual_start"), last.get("status"));
            } catch (EmptyResultDataAccessException ex) {
                logger.info("No previous scheduler_runs found for {}", SCHEDULER_NAME);
            } catch (Exception ex) {
                logger.warn("Unable to read last scheduler run: {}", ex.getMessage());
            }
        } else {
            logger.info("JdbcTemplate not configured; skipping DB last-run lookup");
        }

//
        try {
            CronExpression cron = CronExpression.parse(emailCron);
            LocalDateTime next = cron.next(LocalDateTime.now());

            logger.info("Next scheduled run for {} at: {}", SCHEDULER_NAME, next);
        } catch (Exception ex) {
            logger.warn("Unable to compute next run from cron '{}'", emailCron, ex);
        }

    }

    // ---------------- Generic file loader (for ccRecipients list) ----------------
    private void loadEmails(String path, List<String> targetList, String label) {
        if (path == null || path.isBlank()) {
            logger.warn("⚠️ {} file path is not configured", label);
            return;
        }
        try {
            Path p = Paths.get(path);
            if (!Files.exists(p)) {
                logger.warn("⚠️ {} file not found at path: {}", label, path);
                return;
            }
            targetList.clear();
            List<String> lines = Files.readAllLines(p);
            for (String line : lines) {
                if (line == null || line.isBlank()) continue;
                try {
                    targetList.add(CryptoUtil.decrypt(line.trim()));
                } catch (Exception e) {
                    logger.warn("⚠️ Decryption failed, treating as plain text for {} entry: {}", label, line);
                    targetList.add(line.trim());
                }
            }
            logger.info("📧 {} Recipients loaded ({} entries) from {}", label, targetList.size(), path);
        } catch (IOException e) {
            logger.warn("⚠️ Could not load {} recipients from file {}: {}", label, path, e.getMessage());
        }
    }

    private void saveToFile(List<String> list, String path) {
        if (path == null || path.isBlank()) {
            logger.warn("⚠️ Recipients file path not configured, cannot save to file");
            return;
        }
        try {
            Path filePath = Paths.get(path);
            Files.createDirectories(filePath.getParent());

            List<String> encryptedList = new ArrayList<>();
            for (String email : list) {
                try {
                    encryptedList.add(CryptoUtil.encrypt(email));
                } catch (GeneralSecurityException e) {
                    logger.error("❌ Encryption failed for email: {}", email, e);
                }
            }

            Files.write(filePath, encryptedList, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            logger.info("💾 Saved {} recipients to {}", encryptedList.size(), path);
        } catch (IOException e) {
            logger.error("❌ Failed to save recipients to file: {}", path, e);
        }
    }

    /**
     * Clear all recipient entries (legacy and multi-TO) and persist empty file.
     */
    public void clearRecipients() {
        locationRecipientMap.clear();
        locationTo.clear();
        saveLocationRecipientsToFile();
    }

    /**
     * Return a copy of the legacy single mapping for compatibility with existing APIs.
     */
    public Map<String, String> getLocationRecipientMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(locationRecipientMap));
    }

    // ---------------- Load/Save location TOs (multi-TO) ----------------
    public void loadLocationRecipientsFromFile() {
        if (recipientsFilePath == null || recipientsFilePath.isBlank()) return;
        try {
            Path filePath = Paths.get(recipientsFilePath);
            if (!Files.exists(filePath)) return;

            List<String> lines = Files.readAllLines(filePath);
            Map<String, List<String>> loaded = new LinkedHashMap<>();
            for (String line : lines) {
                if (line == null || !line.contains("=")) continue;
                String[] parts = line.split("=", 2);
                String loc = parts[0].trim().toUpperCase();
                String enc = parts[1].trim();
                if (enc.isEmpty()) continue;
                String[] encEmails = enc.split(",");
                List<String> list = new ArrayList<>();
                for (String ee : encEmails) {
                    if (ee == null || ee.isBlank()) continue;
                    try {
                        String dec = CryptoUtil.decrypt(ee.trim());
                        if (EmailValidation.isValid(dec)) {
                            String norm = dec.toLowerCase();
                            if (!list.contains(norm)) list.add(norm); // preserve first-seen
                        } else {
                            logger.warn("⚠️ Invalid TO email in recipients file for {}: {}", loc, dec);
                        }
                    } catch (Exception ex) {
                        logger.warn("⚠️ Failed decrypting TO entry for {}: {}", loc, ee);
                    }
                }
                if (!list.isEmpty()) loaded.put(loc, list);
            }

            locationTo.clear();
            for (Map.Entry<String, List<String>> e : loaded.entrySet()) {
                locationTo.put(e.getKey(), new CopyOnWriteArrayList<>(e.getValue()));
            }

            // maintain legacy single map for compatibility (first element)
            locationRecipientMap.clear();
            for (Map.Entry<String, List<String>> e : locationTo.entrySet()) {
                List<String> list = e.getValue();
                if (list != null && !list.isEmpty()) locationRecipientMap.put(e.getKey(), list.get(0));
            }
            logger.info("📂 Loaded {} location TO entries from {}", locationTo.size(), recipientsFilePath);
        } catch (Exception e) {
            logger.error("❌ Failed to load location recipients: {}", e.getMessage(), e);
        }
    }

    private void saveLocationRecipientsToFile() {
        if (recipientsFilePath == null || recipientsFilePath.isBlank()) {
            logger.warn("⚠️ Recipients file path not configured, cannot save location recipients");
            return;
        }
        try {
            Path filePath = Paths.get(recipientsFilePath);
            Files.createDirectories(filePath.getParent());
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : locationTo.entrySet()) {
                String loc = entry.getKey();
                String joinedEncrypted = entry.getValue().stream()
                        .map(String::trim)
                        .filter(s -> s != null && !s.isBlank())
                        .map(String::toLowerCase)
                        .map(email -> {
                            try {
                                return CryptoUtil.encrypt(email);
                            } catch (Exception ex) {
                                logger.error("❌ Encrypt failed for {}", email, ex);
                                return null;
                            }
                        })
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(","));
                lines.add(loc + "=" + joinedEncrypted);
            }
            Files.write(filePath, lines, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

            // update legacy single map (first entry) to keep compatibility
            locationRecipientMap.clear();
            for (Map.Entry<String, List<String>> e : locationTo.entrySet()) {
                List<String> list = e.getValue();
                if (list != null && !list.isEmpty()) locationRecipientMap.put(e.getKey(), list.get(0));
            }

            logger.info("💾 Saved {} location TO entries to {}", lines.size(), recipientsFilePath);
        } catch (IOException e) {
            logger.error("❌ Failed to save location recipients: {}", e.getMessage(), e);
        }
    }

    // ---------------- Add/Remove/Manage TO recipients (runtime) ----------------
    public boolean addToForLocation(String location, String email) {
        if (location == null || location.isBlank() || email == null || !EmailValidation.isValid(email)) {
            logger.warn("❌ Invalid location or email for TO");
            return false;
        }
        String locKey = location.trim().toUpperCase();
        String e = email.trim().toLowerCase();
        List<String> list = locationTo.computeIfAbsent(locKey, k -> new CopyOnWriteArrayList<>());
        boolean added = false;
        synchronized (list) {
            if (!list.contains(e)) {
                list.add(e); // append - preserves configured order
                added = true;
            }
            if (!list.isEmpty()) locationRecipientMap.put(locKey, list.get(0));
        }
        if (added) {
            saveLocationRecipientsToFile();
            logger.info("✅ Added TO {} for {}", e, locKey);
        } else {
            logger.info("⚠️ TO already existed {} for {}", e, locKey);
        }
        return added;
    }

    public boolean removeToForLocation(String location, String email) {
        if (location == null || location.isBlank() || email == null) return false;
        String locKey = location.trim().toUpperCase();
        String norm = email.trim().toLowerCase();
        List<String> list = locationTo.get(locKey);
        if (list == null) return false;
        boolean removed = false;
        synchronized (list) {
            removed = list.removeIf(x -> x.equalsIgnoreCase(norm));
            if (list.isEmpty()) {
                locationTo.remove(locKey);
                locationRecipientMap.remove(locKey);
            } else {
                locationRecipientMap.put(locKey, list.get(0));
            }
        }
        if (removed) {
            saveLocationRecipientsToFile();
            logger.info("🗑️ Removed TO {} for {}", email, locKey);
        }
        return removed;
    }

    public void clearToForLocation(String location) {
        if (location == null || location.isBlank()) return;
        String locKey = location.trim().toUpperCase();
        locationTo.remove(locKey);
        saveLocationRecipientsToFile();
        locationRecipientMap.remove(locKey);
        logger.info("🧹 Cleared TOs for {}", locKey);
    }

    public Map<String, List<String>> getLocationToMap() {
        return locationTo.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> new ArrayList<>(e.getValue()),
                        (a, b) -> a, LinkedHashMap::new));
    }

    // ---------------- CC Management ----------------

    public void addCc(String email) {
        if (email == null || !EmailValidation.isValid(email)) {
            logger.warn("❌ Invalid CC format: {}", email);
            return;
        }
        String e = email.trim().toLowerCase();
        if (globalCcSet.add(e)) {
            ccRecipients.add(e); // maintain list for persistence and order
            saveToFile(ccRecipients, ccFilePath);
            logger.info("✅ CC recipient added: {}", e);
        } else {
            logger.info("⚠️ CC recipient already exists: {}", e);
        }
    }

    public void removeCc(String email) {
        if (email == null) return;
        String e = email.trim().toLowerCase();
        if (globalCcSet.remove(e)) {
            ccRecipients.removeIf(x -> x.equalsIgnoreCase(e));
            saveToFile(ccRecipients, ccFilePath);
            logger.info("🗑️ CC recipient removed: {}", e);
        } else {
            logger.warn("⚠️ CC recipient not found: {}", e);
        }
    }

    public void clearCcRecipients() {
        globalCcSet.clear();
        ccRecipients.clear();
        saveToFile(ccRecipients, ccFilePath);
        logger.info("🧹 All CC recipients cleared.");
    }

    public List<String> getCcRecipients() {
        return Collections.unmodifiableList(ccRecipients);
    }

    // ---------------- Load/Save per-location CCs ----------------
    private String locationCcFilePath() {
        if (recipientsFilePath == null || recipientsFilePath.isBlank()) return null;
        Path p = Paths.get(recipientsFilePath);
        return p.getParent().resolve("recipients_cc.txt").toString();
    }

    private void saveLocationCcToFile() {
        String path = locationCcFilePath();
        if (path == null || path.isBlank()) return;
        try {
            Path filePath = Paths.get(path);
            Files.createDirectories(filePath.getParent());
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : locationCc.entrySet()) {
                String loc = e.getKey();
                String joinedEncrypted = e.getValue().stream()
                        .map(String::trim)
                        .filter(s -> s != null && !s.isBlank())
                        .map(String::toLowerCase)
                        .map(email -> {
                            try {
                                return CryptoUtil.encrypt(email);
                            } catch (Exception ex) {
                                logger.error("❌ Encrypt failed for {}", email, ex);
                                return null;
                            }
                        })
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(","));
                lines.add(loc + "=" + joinedEncrypted);
            }
            Files.write(filePath, lines, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            logger.info("💾 Saved {} location CC entries to {}", lines.size(), path);
        } catch (IOException ex) {
            logger.error("❌ Failed to save location CCs: {}", ex.getMessage(), ex);
        }
    }

    private void loadLocationCcFromFile() {
        String path = locationCcFilePath();
        if (path == null || path.isBlank()) return;
        try {
            Path filePath = Paths.get(path);
            if (!Files.exists(filePath)) return;
            List<String> lines = Files.readAllLines(filePath);

            Map<String, List<String>> loaded = new LinkedHashMap<>();
            for (String line : lines) {
                if (line == null || line.isBlank() || !line.contains("=")) continue;
                String[] parts = line.split("=", 2);
                String loc = parts[0].trim().toUpperCase();
                String enc = parts[1].trim();
                if (enc.isEmpty()) continue;
                String[] encEmails = enc.split(",");
                List<String> list = new ArrayList<>();
                for (String ee : encEmails) {
                    if (ee == null || ee.isBlank()) continue;
                    try {
                        String dec = CryptoUtil.decrypt(ee.trim());
                        if (EmailValidation.isValid(dec)) {
                            String norm = dec.toLowerCase();
                            if (!list.contains(norm)) list.add(norm);
                        } else {
                            logger.warn("⚠️ Invalid email in decrypted location CC {}: {}", loc, dec);
                        }
                    } catch (Exception ex) {
                        logger.warn("⚠️ decrypt failed for location CC entry {}: {}", loc, ee);
                    }
                }
                if (!list.isEmpty()) loaded.put(loc, list);
            }

            locationCc.clear();
            for (Map.Entry<String, List<String>> e : loaded.entrySet()) {
                locationCc.put(e.getKey(), new CopyOnWriteArrayList<>(e.getValue()));
            }

            logger.info("📂 Loaded {} location CC entries from {}", locationCc.size(), path);
        } catch (IOException ex) {
            logger.error("❌ Failed to load location CC file {}: {}", path, ex.getMessage(), ex);
        }
    }

    // ---------------- Resolve recipients for sending (grouped multi-location) ----------------
    public ResolvedRecipients resolveForGroup(List<String> locs) {
        if (locs == null) locs = Collections.emptyList();

        // Build To (group order, preserve per-location entries)
        List<String> toResolved = new ArrayList<>();

        for (String loc : locs) {
            if (loc == null) continue;
            List<String> list = locationTo.get(loc.trim().toUpperCase());
            if (list == null || list.isEmpty()) continue;
            for (String t : list) {
                if (t == null) continue;
                String norm = t.trim().toLowerCase();
                if (EmailValidation.isValid(norm)) toResolved.add(norm);
            }
        }

        // fallback to legacy single recipient map if no TOs found
        if (toResolved.isEmpty() && !locs.isEmpty()) {
            String single = locationRecipientMap.get(locs.get(0).trim().toUpperCase());
            if (single != null && EmailValidation.isValid(single)) toResolved.add(single.toLowerCase());
        }

        // Build CC: per-location CCs in group order, then global CCs (preserve ccRecipients order)
        LinkedHashSet<String> ccResolved = new LinkedHashSet<>();
        for (String loc : locs) {
            if (loc == null) continue;
            List<String> list = locationCc.get(loc.trim().toUpperCase());
            if (list == null) continue;
            for (String c : list) {
                if (c == null) continue;
                String norm = c.trim().toLowerCase();
                if (EmailValidation.isValid(norm)) ccResolved.add(norm);
            }
        }

        // Append global CCs after per-location CCs, preserving order, skipping duplicates
        if (ccRecipients != null) {
            for (String g : ccRecipients) {
                if (g == null) continue;
                String norm = g.trim().toLowerCase();
                if (EmailValidation.isValid(norm)) ccResolved.add(norm);
            }
        }

        // remove any TO addresses from CC
        ccResolved.removeAll(toResolved);

        List<String> finalTo = new ArrayList<>(toResolved);
        List<String> finalCc = new ArrayList<>(ccResolved);

        return new ResolvedRecipients(finalTo, finalCc);
    }

    /**
     * Helper to ensure filenames are unique within the attachments map.
     */
    private String uniqueFileName(Map<String, byte[]> attachments, String desired) {
        if (!attachments.containsKey(desired)) return desired;
        String base = desired;
        String ext = "";
        int dot = desired.lastIndexOf('.');
        if (dot > 0) {
            base = desired.substring(0, dot);
            ext = desired.substring(dot);
        }
        int i = 1;
        String candidate;
        do {
            candidate = String.format("%s_%d%s", base, i++, ext);
        } while (attachments.containsKey(candidate));
        return candidate;
    }

    /**
     * Resolve recipients for a single location (TO + CC).
     */
    public ResolvedRecipients resolveForLocation(String location) {
        if (location == null || location.isBlank()) {
            return new ResolvedRecipients(Collections.emptyList(), Collections.emptyList());
        }
        String locKey = location.trim().toUpperCase();

        // --- TOs ---
        List<String> toList = locationTo.getOrDefault(locKey, Collections.emptyList());
        List<String> finalTo = toList.stream()
                .map(String::toLowerCase)
                .filter(EmailValidation::isValid)
                .distinct()
                .collect(Collectors.toList());

        // fallback to legacy single recipient if no TOs found
        if (finalTo.isEmpty()) {
            String legacy = locationRecipientMap.get(locKey);
            if (legacy != null && EmailValidation.isValid(legacy)) {
                finalTo.add(legacy.toLowerCase());
            }
        }

        // --- CCs ---
        List<String> ccList = new ArrayList<>();
        ccList.addAll(locationCc.getOrDefault(locKey, Collections.emptyList())); // location-specific CCs
        ccList.addAll(ccRecipients); // global CCs

        List<String> finalCc = ccList.stream()
                .map(String::toLowerCase)
                .filter(EmailValidation::isValid)
                .distinct()
                .collect(Collectors.toList());

        // remove TOs from CC
        finalCc.removeAll(finalTo);

        return new ResolvedRecipients(finalTo, finalCc);
    }

    //helper methods

    private String normalizeLocationKey(String location) {
        if (location == null) return "";
        return location.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeEmail(String email) {
        if (email == null) return null;
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public int computeTotalConfiguredRecipients() {
        return locationTo.values().stream()
                .flatMap(List::stream)
                .filter(Objects::nonNull)
                .map(this::normalizeEmail)
                .filter(Objects::nonNull)
                .filter(EmailValidation::isValid)
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .size();
    }

    public int computeTotalConfiguredGlobalCc() {
        return ccRecipients.stream()
                .filter(Objects::nonNull)
                .map(this::normalizeEmail)
                .filter(Objects::nonNull)
                .filter(EmailValidation::isValid)
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .size();
    }

    public Map<String, LocationCounts> computePerLocationCounts() {
        Map<String, LocationCounts> result = new LinkedHashMap<>();
        for (String rawLoc : locationTo.keySet()) {
            String locKey = normalizeLocationKey(rawLoc);
            Set<String> tos = new LinkedHashSet<>();
            for (String t : locationTo.getOrDefault(locKey, Collections.emptyList())) {
                String norm = normalizeEmail(t);
                if (norm != null && EmailValidation.isValid(norm)) tos.add(norm);
            }
            Set<String> ccs = new LinkedHashSet<>();
            for (String c : locationCc.getOrDefault(locKey, Collections.emptyList())) {
                String norm = normalizeEmail(c);
                if (norm != null && EmailValidation.isValid(norm)) ccs.add(norm);
            }
            result.put(locKey, new LocationCounts(tos.size(), ccs.size()));
        }
        return result;
    }

    public static class LocationCounts {
        private final int recipientCount;
        private final int ccCount;

        public LocationCounts(int recipientCount, int ccCount) {
            this.recipientCount = recipientCount;
            this.ccCount = ccCount;
        }

        public int getRecipientCount() {
            return recipientCount;
        }

        public int getCcCount() {
            return ccCount;
        }
    }


    @Scheduled(cron = "${send.email.expression}")
    public void sendPdfMail() {
        logger.info("📅 [START] Scheduled email job triggered");
        if (!cronEnabled) {
            logger.info("⏸️ Cron job is disabled. Skipping execution.");
            return;
        }

        emailService.setTestMode(testMode);

        LocalDate reportDate = LocalDate.now().minusDays(daysAgo);
        LocalDateTime startOfDay = reportDate.atStartOfDay();
        LocalDateTime endOfDay = startOfDay.plusDays(1).minusNanos(1);
        String formattedDate = reportDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"));


        // add right after computing formattedDate and before processing locations
        int configuredRecipients = computeTotalConfiguredRecipients();
        int configuredGlobalCc = computeTotalConfiguredGlobalCc();
        Map<String, LocationCounts> perLocCounts = computePerLocationCounts();
        logger.info("Scheduler run snapshot configuredRecipients={} configuredGlobalCc={}", configuredRecipients, configuredGlobalCc);
        perLocCounts.forEach((loc, counts) ->
                logger.info("Configured Location={} recipients={} cc={}", loc, counts.getRecipientCount(), counts.getCcCount())
        );

        // optional compact assigned emails log (limit to first 20 addresses)
        for (String rawLoc : locationTo.keySet()) {
            String locKey = normalizeLocationKey(rawLoc);
            List<String> tos = getLocationToMap().getOrDefault(locKey, Collections.emptyList());
            List<String> ccs = getLocationCcMap().getOrDefault(locKey, Collections.emptyList());
            logger.info("Assigned emails for {}: TOs={} CCs={}", locKey,
                    tos.stream().limit(20).collect(Collectors.joining(",")),
                    ccs.stream().limit(20).collect(Collectors.joining(",")));
        }


        try {
            // snapshot configured locations (normalized keys expected in maps)
            List<String> locations = new ArrayList<>(locationTo.keySet());
            if (locations.isEmpty()) {
                logger.info("ℹ️ No configured locations to process, skipping scheduled run");
                return;
            }

            String runId = UUID.randomUUID().toString().substring(0, 8);
            logger.info("RUN {}: processing {} locations", runId, locations.size());

            for (String rawLoc : locations) {
                if (rawLoc == null || rawLoc.isBlank()) {
                    logger.warn("⚠️ Skipping blank location entry");
                    continue;
                }

                String locKey = normalizeLocationKey(rawLoc);   // canonical key used everywhere
                String displayName = rawLoc.trim();             // for email body / filenames if needed

                // attachments map MUST be created per-location
                Map<String, byte[]> attachments = new LinkedHashMap<>();

                try {
                    // Deterministic client code lookup
                    String clientCode = summaryService.getClientCodeForLocation(locKey);
                    if (clientCode == null) {
                        logger.warn("⚠️ No client code configured for {}. Skipping.", locKey);
                        continue;
                    }
/*
                    // Tower (Punching) Report
                    List<Object[]> headerRows = repository.getEmployeeHeaderData(startOfDay, endOfDay, locKey, clientCode);
                    if (headerRows != null && !headerRows.isEmpty()) {
                        List<EmployeeFloorSummary> summaries =
                                summaryService.buildSummaries(headerRows, startOfDay, endOfDay, locKey, clientCode, "All");
                        if (summaries != null && !summaries.isEmpty()) {
                            byte[] pdf = pdfReportGenerator.generateTowerSummaryPdf(summaries, reportDate, displayName);
                            String fileName = uniqueFileName(attachments,
                                    String.format("Tower_Report_%s_%s.pdf", locKey, reportDate.format(DateTimeFormatter.ISO_DATE)));
                            attachments.put(fileName, pdf);
                            logger.info("📄 Tower PDF prepared for {} ({} bytes)", locKey, pdf.length);
                        }
                    } else {
                        logger.info("ℹ️ No tower summary data for {} on {}", locKey, reportDate);
                    }*/

                    // Non‑Punching Report
                    List<Object[]> npRows = nameMappingRepository.getNonPunchingEmployees(startOfDay, endOfDay, locKey, clientCode);
                    if (npRows != null && !npRows.isEmpty()) {
                        List<EmployeeFloorSummary> npSummaries =
                                summaryService.buildNonPunchingSummaries(npRows, startOfDay, endOfDay, locKey, clientCode);
                        if (npSummaries != null && !npSummaries.isEmpty()) {
                            byte[] npPdf = pdfReportGenerator.generateNonPunchingPdf(npSummaries, reportDate, displayName);
                            String npFile = uniqueFileName(attachments,
                                    String.format("NonPunching_Report_%s_%s.pdf", locKey, reportDate.format(DateTimeFormatter.ISO_DATE)));
                            attachments.put(npFile, npPdf);
                            logger.info("📄 Non‑punching PDF prepared for {} ({} bytes)", locKey, npPdf.length);
                        }
                    } else {
                        logger.info("ℹ️ No non‑punching employees for {} on {}", locKey, reportDate);
                    }


                    // ---------------- ROOM REPORT ----------------
                    try {
                        int shiftH = 12;
                        int dayStart = 6;
                        int nightStart = 20;

                        List<RoomPunchSummary> roomSummaries =
                                summaryService.getRoomSummaryForEmployeeShiftAware(
                                        null, reportDate, locKey, clientCode, shiftH, dayStart, nightStart);

                        if (roomSummaries != null && !roomSummaries.isEmpty()) {

                            byte[] roomPdf = pdfReportGenerator.generateRoomReportPdf(
                                    roomSummaries, reportDate, displayName);

                            String roomFilename = uniqueFileName(
                                    attachments,
                                    String.format("RFID_Report_%s_%s.pdf",
                                            locKey,
                                            reportDate.format(DateTimeFormatter.ISO_DATE))
                            );

                            attachments.put(roomFilename, roomPdf);

                            logger.info("📄 Room Report PDF prepared for {} (client={}) ({} bytes)",
                                    locKey, clientCode, roomPdf.length);

                        } else {
                            logger.info("ℹ️ No room report data for {} on {}", locKey, reportDate);
                        }

                    } catch (Exception ex) {
                        logger.error("❌ Error generating room report for {}: {}", locKey, ex.getMessage(), ex);
                    }


                } catch (Exception ex) {
                    logger.error("❌ Error building attachments for {}: {}", locKey, ex.getMessage(), ex);
                    continue;
                }

                if (attachments.isEmpty()) {
                    logger.warn("⚠️ No PDFs generated for {}, skipping email send", locKey);
                    continue;
                }

                // Resolve recipients for this single location
                ResolvedRecipients resolved = resolveForLocation(locKey);
                List<String> toList = resolved == null ? Collections.emptyList() : resolved.getTo();
                List<String> ccList = resolved == null ? Collections.emptyList() : resolved.getCc();

                if (toList == null || toList.isEmpty()) {
                    logger.warn("⚠️ No TO recipients resolved for {}, skipping send", locKey);
                    continue;
                }

                // Debug log to ensure attachments are per-location
                logger.info("RUN {} SEND_CALL loc='{}' clientCode='{}' toCount={} ccCount={} attachments={}",
                        runId, locKey, summaryService.getClientCodeForLocation(locKey), toList.size(),
                        ccList == null ? 0 : ccList.size(), attachments.keySet());

                String subject = String.format("RFID Report - %s - %s", locKey, formattedDate);
                String body = buildCoverageMessage(Collections.singletonList(displayName), formattedDate);

                try {
                    emailService.sendWithAttachments(
                            toList.toArray(new String[0]),
                            ccList == null ? new String[0] : ccList.toArray(new String[0]),
                            subject, body, attachments);
                    logger.info("✅ Email sent for {} with {} attachments", locKey, attachments.size());
                } catch (Exception sendEx) {
                    logger.error("❌ Failed to send email for {}: {}", locKey, sendEx.getMessage(), sendEx);
                }
            }
        } catch (Exception e) {
            logger.error("❌ Unexpected error in scheduled sendPdfMail: {}", e.getMessage(), e);
        } finally {
            logger.info("📅 [END] Scheduled email job completed");
        }
    }


    // ---------------- DTO and helpers ----------------
    public static class ResolvedRecipients {
        private final List<String> to;
        private final List<String> cc;

        public ResolvedRecipients(List<String> to, List<String> cc) {
            this.to = Collections.unmodifiableList(new ArrayList<>(to));
            this.cc = Collections.unmodifiableList(new ArrayList<>(cc));
        }

        public List<String> getTo() {
            return to;
        }

        public List<String> getCc() {
            return cc;
        }
    }

    // public APIs to manage location CCs dynamically          ---------------------------
    public boolean addCcForLocation(String location, String email) {
        if (location == null || location.isBlank() || email == null || !EmailValidation.isValid(email)) {
            logger.warn("❌ Invalid location or cc email");
            return false;
        }
        String locKey = location.trim().toUpperCase();
        String e = email.trim().toLowerCase();
        List<String> list = locationCc.computeIfAbsent(locKey, k -> new CopyOnWriteArrayList<>());
        boolean added = false;
        synchronized (list) {
            if (!list.contains(e)) {
                list.add(e); // append - preserves configured order
                added = true;
            }
        }
        if (added) {
            saveLocationCcToFile();
            logger.info("✅ Added CC {} for {}", e, locKey);
        } else {
            logger.info("⚠️ CC already existed {} for {}", e, locKey);
        }
        return added;
    }


    // ---------------- Email validation helper ----------------
    public static final class EmailValidation {
        private static final java.util.regex.Pattern SIMPLE =
                java.util.regex.Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

        private EmailValidation() {
        }

        public static boolean isValid(String email) {
            return email != null && SIMPLE.matcher(email.trim()).matches();
        }
    }

    // ---------------- Cron Control ----------------
    public void setTestMode(boolean testMode) {
        this.testMode = testMode;
    }

    public void setCronEnabled(boolean enabled) {
        this.cronEnabled = enabled;
    }

    public boolean isCronEnabled() {
        return cronEnabled;
    }


    //cc management ---------------------------------------------------------------------------

    public boolean removeCcForLocation(String location, String email) {
        if (location == null || location.isBlank() || email == null) return false;
        String locKey = normalizeLocationKey(location);
        String norm = normalizeEmail(email);
        List<String> list = locationCc.get(locKey);
        if (list == null) return false;
        boolean removed = false;
        synchronized (list) {
            removed = list.removeIf(x -> x.equalsIgnoreCase(norm));
            if (list.isEmpty()) {
                locationCc.remove(locKey);
            }
        }
        if (removed) {
            saveLocationCcToFile();
            logger.info("🗑️ Removed CC {} for {}", norm, locKey);
        }
        return removed;
    }

    public void clearCcForLocation(String location) {
        if (location == null || location.isBlank()) return;
        String locKey = normalizeLocationKey(location);
        locationCc.remove(locKey);
        saveLocationCcToFile();
        logger.info("🧹 Cleared CC for {}", locKey);
    }

    public Map<String, List<String>> getLocationCcMap() {
        return locationCc.entrySet().stream()
                .collect(Collectors.toMap(
                        e -> normalizeLocationKey(e.getKey()),
                        e -> new ArrayList<>(e.getValue()),
                        (a, b) -> a,
                        LinkedHashMap::new));
    }

    private static final Map<String, List<String>> towerMap = Map.of(
            "MVL", List.of("A", "B", "C", "D", "E"),
            "NEELANKARAI", List.of("A"),
            "PALLAVARAM", List.of("A"),
            "COIMBATORE", List.of("A", "B", "C", "D", "E"),
            "KKD", List.of("A"),
            "KSV", List.of("A", "B"),
            "HYDERABAD", List.of("A"),
            "ARUMBAKKAM", List.of("A"),
            "PERUNGUDI", List.of("A"),
            "WFD", List.of("A")
    );

    public String buildCoverageMessage(List<String> locs, String formattedDate) {
        if (locs == null) locs = Collections.emptyList();
        List<String> parts = new ArrayList<>();
        for (String raw : locs) {
            if (raw == null || raw.isBlank()) continue;
            String locKey = normalizeLocationKey(raw);
            List<String> towers = towerMap.getOrDefault(locKey, List.of("A"));
            String towerText = "Towers " + String.join(",", towers);
            parts.add(raw.trim() + ", covering " + towerText);
        }

        // join with commas and an 'and' before the last item
        String coverage;
        if (parts.isEmpty()) coverage = "";
        else if (parts.size() == 1) coverage = parts.get(0);
        else {
            coverage = String.join(", ", parts.subList(0, parts.size() - 1))
                    + " and " + parts.get(parts.size() - 1);
        }
/*

        String template =  "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>" +
                "<p>Please find attached the <strong>RFID Punching & Non Punching Report</strong> for <strong>%2$s</strong> covering the following locations:</p>" +

                "<p style='margin:8px 0; padding:8px; background:#f6f6f6; border-radius:4px; display:inline-block;'>" +
                "<span style='font-weight:600;'>%1$s</span>" +
                "</p>" +
                "<p>If you need any additional details or clarifications, reply to this thread and we will assist you.</p>" +
                "<hr style='border:none; border-top:1px solid #eee; margin:12px 0;'/>" +
                //"<p style='margin:6px 0;'><strong>Legend</strong></p>" +
               // "<ul style='margin:6px 0 12px 18px; padding:0;'>" +
                //"<li><span style='color:#c0392b; font-weight:bold;'>Red</span> – Low punching activity</li>" +
                //"<li><span style='color:#7f8c8d; font-weight:bold;'>Gray</span> – Normal or average punching activity</li>" +
                //"</ul>" +
                "<p style='margin:0;'>With Best Regards,<br/>" +
                "<span style='font-size:13px; font-weight:600;'>Tamsen Support Team</span><br/>" +
                "<a href='mailto:info@tamsen.in' style='font-size:10px; color:#2c3e50; text-decoration:none;'>info@tamsen.in</a></p>" +
                "</body></html>";
        return String.format(template, coverage, formattedDate);
    }
*/


        String template = "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>" +
                "<p>Please find attached the <strong>RFID Punching, Non-Punching </strong> for <strong>%1$s</strong>.</p>" +

                "<p>If you need any additional details or clarifications, please reply to this email.</p>" +

                "<hr style='border:none; border-top:1px solid #eee; margin:12px 0;'/>" +

                "<p style='margin:0;'>With Best Regards,<br/>" +
                "<span style='font-size:13px; font-weight:600;'>Tamsen Support Team</span><br/>" +
                "<a href='mailto:info@tamsen.in' style='font-size:10px; color:#2c3e50; text-decoration:none;'>info@tamsen.in</a></p>" +
                "</body></html>";

        return String.format(template, formattedDate);
    }
}





















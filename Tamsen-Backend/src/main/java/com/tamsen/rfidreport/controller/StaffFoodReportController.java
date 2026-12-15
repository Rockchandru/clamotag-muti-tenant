package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.scheduler.StaffFoodReportScheduler;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * ============================================================================
 * NEW, STANDALONE controller — manual testing for the consolidated
 * Staff Food Report (all locations combined into one PDF/email).
 * Same pattern as WellnessCoordinatorReportController.
 *
 * Does NOT touch MainController.java or any other existing file.
 *
 * Endpoints:
 *   GET  /api/staff-food-report/preview     -> JSON
 *   GET  /api/staff-food-report/download    -> PDF
 *   POST /api/staff-food-report/send-test   -> sends email immediately (test)
 *
 * Date handling (default = yesterday, same convention as other reports):
 *   - "date" given            -> that single day
 *   - nothing given           -> yesterday
 * (Staff food rows are per-day, so this report is always single-date —
 *  same as the automated 9 AM job.)
 * ============================================================================
 */
@RestController
@RequestMapping("/api/staff-food-report")
public class StaffFoodReportController {

    private static final Logger logger = LoggerFactory.getLogger(StaffFoodReportController.class);
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_DATE;
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final SummaryService summaryService;
    private final PdfReportGenerator pdfReportGenerator;
    private final Emailservices emailService;
    private final StaffFoodReportScheduler scheduler;

    @Value("${report.locations:}")
    private String configuredLocationsCsv;

    @Value("${staff.food.report.recipients.to:}")
    private String toRecipientsCsv;

    @Value("${staff.food.report.recipients.cc:}")
    private String ccRecipientsCsv;

    public StaffFoodReportController(SummaryService summaryService,
                                     PdfReportGenerator pdfReportGenerator,
                                     Emailservices emailService,
                                     StaffFoodReportScheduler scheduler) {
        this.summaryService = summaryService;
        this.pdfReportGenerator = pdfReportGenerator;
        this.emailService = emailService;
        this.scheduler = scheduler;
    }

    // ─────────────────────────────────────────────────────────────────
    @GetMapping(path = "/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> preview(@RequestParam(required = false) String date,
                                     @RequestParam(required = false) String location) {

        LocalDate reportDate = resolveDate(date);
        List<String> locations = resolveLocations(location);

        List<StaffFoodRow> combined = scheduler.buildConsolidatedRows(reportDate, locations);
        StaffFoodReportScheduler.FoodTotals totals = scheduler.computeTotals(combined);

        return ResponseEntity.ok(Map.of(
                "data", combined,
                "totalEmployees", totals.totalEmployees,
                "locationCount", totals.locationCount,
                "breakfastCount", totals.breakfastCount,
                "lunchCount", totals.lunchCount,
                "dinnerCount", totals.dinnerCount,
                "date", reportDate.toString(),
                "locationsUsed", locations
        ));
    }

    // ─────────────────────────────────────────────────────────────────
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String date,
                                           @RequestParam(required = false) String location) throws Exception {

        LocalDate reportDate = resolveDate(date);
        List<String> locations = resolveLocations(location);

        List<StaffFoodRow> combined = scheduler.buildConsolidatedRows(reportDate, locations);
        if (combined.isEmpty()) {
            logger.info("ℹ️ No staff food data for {}. Returning 204.", reportDate);
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }

        String displayLoc = (location == null || location.isBlank() || "all".equalsIgnoreCase(location))
                ? "All Locations" : location.trim();

        byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(combined, reportDate, displayLoc);

        String rawFilename = String.format("Staff_Food_Report_%s.pdf", reportDate.format(FILE_DATE_FMT));
        String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8).replaceAll("\\+", "%20");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentLength(pdf.length);
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
        headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    // ─────────────────────────────────────────────────────────────────
    @PostMapping("/send-test")
    public ResponseEntity<String> sendTest(@RequestParam(required = false) String date,
                                           @RequestParam(required = false) String location,
                                           @RequestParam(required = false) String overrideToCsv) throws Exception {

        LocalDate reportDate = resolveDate(date);
        List<String> locations = resolveLocations(location);

        List<StaffFoodRow> combined = scheduler.buildConsolidatedRows(reportDate, locations);
        if (combined.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT)
                    .body("No staff food data found for " + reportDate);
        }

        String displayLoc = (location == null || location.isBlank() || "all".equalsIgnoreCase(location))
                ? "All Locations" : location.trim();

        byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(combined, reportDate, displayLoc);

        List<String> toList = (overrideToCsv != null && !overrideToCsv.isBlank())
                ? parseCsv(overrideToCsv) : parseCsv(toRecipientsCsv);
        List<String> ccList = parseCsv(ccRecipientsCsv);

        if (toList.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body("No TO recipients configured. Pass ?overrideToCsv=you@example.com to test.");
        }

        StaffFoodReportScheduler.FoodTotals totals = scheduler.computeTotals(combined);

        String subject = "[TEST] Staff Food Report – " + displayLoc + " – " + reportDate.format(SUBJECT_DATE_FMT);
        String body = "<html><body style='font-family:Arial, sans-serif; color:#222;'>"
                + "<p>MANUAL TEST send — Staff Food Report (" + totals.totalEmployees + " employee(s), "
                + totals.locationCount + " location(s)) for " + reportDate + ".</p>"
                + "</body></html>";

        String fileName = String.format("Staff_Food_Report_%s.pdf", reportDate.format(FILE_DATE_FMT));

        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put(fileName, pdf);

        emailService.sendWithAttachments(
                toList.toArray(new String[0]),
                ccList.toArray(new String[0]),
                subject, body, attachments);

        logger.info("✅ [TEST] Staff Food report sent to {} (cc={})", toList, ccList);

        return ResponseEntity.ok("✅ Test email sent to " + toList + " (cc=" + ccList + ") with "
                + totals.totalEmployees + " employee record(s) for " + reportDate);
    }

    // ─────────────────────────────────────────────────────────────────
    private LocalDate resolveDate(String date) {
        try {
            return (date != null && !date.isBlank()) ? LocalDate.parse(date.trim()) : LocalDate.now().minusDays(1);
        } catch (DateTimeParseException ex) {
            return LocalDate.now().minusDays(1);
        }
    }

    private List<String> resolveLocations(String location) {
        if (location != null && !location.isBlank() && !"all".equalsIgnoreCase(location.trim())) {
            String requested = location.trim();
            String locationClientCode = summaryService.getClientCodeForLocationUnscoped(requested);
            String scopedClientCode = TenantContext.getClientCode();
            if (locationClientCode == null
                    || (scopedClientCode != null && !scopedClientCode.isBlank()
                    && !scopedClientCode.equalsIgnoreCase(locationClientCode))) {
                throw new SecurityException("Location is outside the authenticated tenant scope");
            }
            return List.of(requested);
        }
        return summaryService.getLocationsForClient(TenantContext.getClientCode());
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}

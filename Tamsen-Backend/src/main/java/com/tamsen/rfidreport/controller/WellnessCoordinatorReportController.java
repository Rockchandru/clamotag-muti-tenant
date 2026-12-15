package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.dto.DesignationRoomSummary;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import com.tamsen.rfidreport.service.WellnessCoordinatorReportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
 * NEW, STANDALONE controller — purely for MANUAL TESTING of the
 * "Wellness Coordinator Consolidated Report" (all locations combined).
 *
 * This does NOT modify MainController.java, EmailScheduler.java,
 * SummaryService.java, EmployeeSwipeRepository.java or
 * PdfReportGenerator.java. It only calls their already-existing,
 * already-working public methods:
 *
 *   - summaryService.getClientCodeForLocation(loc)
 *   - summaryService.normalizeDesignationCsv(designation)
 *   - repository.findDesignationRoomSummary(...)
 *   - summaryService.buildDesignationRoomSummaries(...)
 *   - pdfReportGenerator.generateDesignationRoomReportPdf(...)
 *   - emailService.sendWithAttachments(...)
 *
 * Endpoints:
 *   1) GET  /api/wellness-report/preview   -> JSON (quick browser/Postman check)
 *   2) GET  /api/wellness-report/download  -> PDF (same download pattern as
 *                                             your other /xxx/download APIs)
 *   3) POST /api/wellness-report/send-test -> actually emails the PDF right
 *                                             now (to verify the email side
 *                                             works, without waiting for the
 *                                             9 AM cron)
 *
 * Date handling (same convention as your existing reports, e.g.
 * resolveReportDateRange in MainController):
 *   - If fromDate & toDate are given          -> use that range
 *   - Else if single "date" is given          -> use that single day
 *   - Else (nothing given)                    -> default to YESTERDAY
 *     (matches report.daysAgo=1 behaviour used elsewhere in this project)
 * ============================================================================
 */
/**
 * ============================================================================
 * FIXED VERSION — now uses WellnessCoordinatorReportService (full NameMapping
 * roster, LEFT JOIN Main) so non-punched employees are included, matching the
 * phpMyAdmin query you verified manually.
 *
 * Does NOT touch MainController.java or any other existing file.
 *
 * Endpoints:
 *   GET  /api/wellness-report/preview     -> JSON
 *   GET  /api/wellness-report/download    -> PDF
 *   POST /api/wellness-report/send-test   -> sends email immediately (test)
 *
 * Date handling (default = yesterday, same convention as existing reports):
 *   - fromDate + toDate given -> that range
 *   - single "date" given     -> that single day
 *   - nothing given           -> yesterday
 * ============================================================================
 */
@RestController
@RequestMapping("/api/wellness-report")
public class WellnessCoordinatorReportController {

    private static final Logger logger = LoggerFactory.getLogger(WellnessCoordinatorReportController.class);
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_DATE;
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final WellnessCoordinatorReportService wellnessReportService;
    private final PdfReportGenerator pdfReportGenerator;
    private final Emailservices emailService;

    @Value("${wellness.report.designation:Executive - Wellness Coordinator}")
    private String designationName;

    @Value("${wellness.report.recipients.to:}")
    private String toRecipientsCsv;

    @Value("${wellness.report.recipients.cc:}")
    private String ccRecipientsCsv;

    public WellnessCoordinatorReportController(WellnessCoordinatorReportService wellnessReportService,
                                               PdfReportGenerator pdfReportGenerator,
                                               Emailservices emailService) {
        this.wellnessReportService = wellnessReportService;
        this.pdfReportGenerator = pdfReportGenerator;
        this.emailService = emailService;
    }

    // ─────────────────────────────────────────────────────────────────
    @GetMapping(path = "/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> preview(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) {

        LocalDate[] range = resolveDateRange(date, fromDate, toDate);
        LocalDate start = range[0];
        LocalDate end = range[1];

        List<DesignationRoomSummary> consolidated = wellnessReportService.buildConsolidatedReport(
                start, end, TenantContext.getClientCode());

        long notVisitedCount = consolidated.stream().filter(r -> r.getPunchCount() == 0).count();
        long visitedCount = consolidated.size() - notVisitedCount;

        return ResponseEntity.ok(Map.of(
                "data", consolidated,
                "totalRows", consolidated.size(),
                "punchedCount", visitedCount,
                "notPunchedCount", notVisitedCount,
                "designation", designationName,
                "fromDate", start.toString(),
                "toDate", end.toString()
        ));
    }

    // ─────────────────────────────────────────────────────────────────
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) throws Exception {

        LocalDate[] range = resolveDateRange(date, fromDate, toDate);
        LocalDate start = range[0];
        LocalDate end = range[1];

        List<DesignationRoomSummary> consolidated = wellnessReportService.buildConsolidatedReport(
                start, end, TenantContext.getClientCode());

        if (consolidated.isEmpty()) {
            logger.info("ℹ️ No employees found for {} to {}. Returning 204.", start, end);
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }

        byte[] pdf = pdfReportGenerator.generateDesignationRoomReportPdf(
                consolidated, start, end, "All Locations", designationName);

        String rawFilename = String.format("Wellness_Coordinator_Report_%s_to_%s.pdf",
                start.format(FILE_DATE_FMT), end.format(FILE_DATE_FMT));
        String encodedFilename = URLEncoder.encode(rawFilename, StandardCharsets.UTF_8)
                .replaceAll("\\+", "%20");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentLength(pdf.length);
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedFilename);
        headers.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");

        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    // ─────────────────────────────────────────────────────────────────
    @PostMapping("/send-test")
    public ResponseEntity<String> sendTest(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) String overrideToCsv) throws Exception {

        LocalDate[] range = resolveDateRange(date, fromDate, toDate);
        LocalDate start = range[0];
        LocalDate end = range[1];

        List<DesignationRoomSummary> consolidated = wellnessReportService.buildConsolidatedReport(
                start, end, TenantContext.getClientCode());
        if (consolidated.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT)
                    .body("No '" + designationName + "' employees found for " + start + " to " + end);
        }

        byte[] pdf = pdfReportGenerator.generateDesignationRoomReportPdf(
                consolidated, start, end, "All Locations", designationName);

        List<String> toList = (overrideToCsv != null && !overrideToCsv.isBlank())
                ? parseCsv(overrideToCsv) : parseCsv(toRecipientsCsv);
        List<String> ccList = parseCsv(ccRecipientsCsv);

        if (toList.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body("No TO recipients configured. Pass ?overrideToCsv=you@example.com to test.");
        }

        String subject = "[TEST] Wellness Coordinator Consolidated Report – "
                + start.format(SUBJECT_DATE_FMT)
                + (start.equals(end) ? "" : " to " + end.format(SUBJECT_DATE_FMT));

        String body = "<html><body style='font-family:Arial, sans-serif; color:#222;'>"
                + "<p>MANUAL TEST send — Wellness Coordinator consolidated report "
                + "(" + consolidated.size() + " record(s)) for " + start + " to " + end + ".</p>"
                + "</body></html>";

        String fileName = String.format("Wellness_Coordinator_Report_%s_to_%s.pdf",
                start.format(FILE_DATE_FMT), end.format(FILE_DATE_FMT));

        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put(fileName, pdf);

        emailService.sendWithAttachments(
                toList.toArray(new String[0]),
                ccList.toArray(new String[0]),
                subject, body, attachments);

        logger.info("✅ [TEST] Wellness Coordinator report sent to {} (cc={})", toList, ccList);

        return ResponseEntity.ok("✅ Test email sent to " + toList + " (cc=" + ccList + ") with "
                + consolidated.size() + " record(s) for " + start + " to " + end);
    }

    // ─────────────────────────────────────────────────────────────────
    private LocalDate[] resolveDateRange(String date, String fromDate, String toDate) {
        LocalDate from = null;
        LocalDate to = null;

        if (fromDate != null && !fromDate.isBlank() && toDate != null && !toDate.isBlank()) {
            try {
                from = LocalDate.parse(fromDate.trim());
                to = LocalDate.parse(toDate.trim());
                if (to.isBefore(from)) {
                    LocalDate tmp = from;
                    from = to;
                    to = tmp;
                }
            } catch (DateTimeParseException ignored) {
                from = null;
                to = null;
            }
        }

        if (from == null) {
            try {
                from = (date != null && !date.isBlank())
                        ? LocalDate.parse(date.trim())
                        : LocalDate.now().minusDays(1);
            } catch (DateTimeParseException ex) {
                from = LocalDate.now().minusDays(1);
            }
            to = from;
        }

        return new LocalDate[]{from, to};
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}

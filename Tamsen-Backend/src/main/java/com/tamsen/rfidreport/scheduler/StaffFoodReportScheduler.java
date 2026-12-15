package com.tamsen.rfidreport.scheduler;

import com.tamsen.rfidreport.dto.StaffFoodRow;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * ============================================================================
 * NEW, STANDALONE scheduler — sends a CONSOLIDATED Staff Food Report
 * (all configured locations combined into ONE PDF) automatically every day,
 * same pattern as WellnessCoordinatorReportScheduler.
 *
 * Reuses, WITHOUT MODIFYING, these already-working methods:
 *   - summaryService.getClientCodeForLocation(location)
 *   - summaryService.getStaffFoodReport(reportDate, location, clientCode)
 *   - pdfReportGenerator.generateStaffFoodReportPdf(rows, date, location)
 *       -> this method ALREADY computes the per-location breakfast/lunch/
 *          dinner breakdown internally when rows from multiple locations
 *          are passed in together, so no extra aggregation code is needed.
 *   - emailService.sendWithAttachments(...)
 *
 * Does NOT touch MainController.java, SummaryService.java,
 * PdfReportGenerator.java, EmailScheduler.java, or any repository.
 * ============================================================================
 */
@Component
public class StaffFoodReportScheduler {

    private static final Logger logger = LoggerFactory.getLogger(StaffFoodReportScheduler.class);
    private static final String SCHEDULER_NAME = "StaffFoodReportScheduler";
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_DATE;

    private final SummaryService summaryService;
    private final PdfReportGenerator pdfReportGenerator;
    private final Emailservices emailService;

    // Reuses the EXISTING report.locations list — read-only, not modified.
    @Value("${report.locations:}")
    private String configuredLocationsCsv;

    @Value("${staff.food.report.daysAgo:1}")
    private int daysAgo;

    @Value("${staff.food.report.enabled:true}")
    private boolean reportEnabled;

    @Value("${staff.food.report.cron:0 0 9 * * ?}")
    private String reportCron;

    @Value("${staff.food.report.recipients.to:}")
    private String toRecipientsCsv;

    @Value("${staff.food.report.recipients.cc:}")
    private String ccRecipientsCsv;

    public StaffFoodReportScheduler(SummaryService summaryService,
                                    PdfReportGenerator pdfReportGenerator,
                                    Emailservices emailService) {
        this.summaryService = summaryService;
        this.pdfReportGenerator = pdfReportGenerator;
        this.emailService = emailService;
    }

    /**
     * Prints startup diagnostics: enabled flag, cron expression, next run time.
     * Makes "did the 9 AM job fire?" trivial to answer from logs.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logStartupInfo() {
        logger.info("🟢 {} startup: enabled={}, cron='{}', recipients.to='{}'",
                SCHEDULER_NAME, reportEnabled, reportCron,
                (toRecipientsCsv == null || toRecipientsCsv.isBlank()) ? "(NOT CONFIGURED!)" : toRecipientsCsv);
        try {
            CronExpression cron = CronExpression.parse(reportCron);
            LocalDateTime next = cron.next(LocalDateTime.now());
            logger.info("⏰ {} — Next scheduled run at: {} (server local time)", SCHEDULER_NAME, next);
        } catch (Exception ex) {
            logger.warn("⚠️ {} — Unable to parse cron '{}': {}", SCHEDULER_NAME, reportCron, ex.getMessage());
        }
    }

    @Scheduled(cron = "${staff.food.report.cron:0 0 9 * * ?}", zone = "${staff.food.report.zone:Asia/Kolkata}")
    public void sendConsolidatedStaffFoodReport() {
        if (!reportEnabled) {
            logger.info("🟡 Staff Food consolidated report disabled (staff.food.report.enabled=false). Skipping.");
            return;
        }

        logger.info("📅 [START] Staff Food consolidated report job triggered at {}", LocalDateTime.now());

        try {
            LocalDate reportDate = LocalDate.now().minusDays(daysAgo);

            List<String> locations = parseCsv(configuredLocationsCsv);
            if (locations.isEmpty()) {
                logger.warn("⚠️ No locations configured under 'report.locations'. Aborting staff food report.");
                return;
            }

            List<StaffFoodRow> combined = buildConsolidatedRows(reportDate, locations);

            if (combined.isEmpty()) {
                logger.info("ℹ️ No staff food data found across any location on {}. Nothing to send.", reportDate);
                return;
            }

            byte[] pdf = pdfReportGenerator.generateStaffFoodReportPdf(combined, reportDate, "All Locations");
            if (pdf == null || pdf.length == 0) {
                logger.error("❌ Staff Food PDF generation returned empty content. Aborting send.");
                return;
            }

            List<String> toList = parseCsv(toRecipientsCsv);
            List<String> ccList = parseCsv(ccRecipientsCsv);

            if (toList.isEmpty()) {
                logger.warn("⚠️⚠️ Staff Food report was BUILT but NOT SENT — 'staff.food.report.recipients.to' " +
                        "is empty in application.properties. Add real email(s) there and restart the app.");
                return;
            }

            FoodTotals totals = computeTotals(combined);

            String subject = "Staff Food Report – All Locations – " + reportDate.format(SUBJECT_DATE_FMT);
            String body = buildProfessionalEmailBody(reportDate, totals);
            String fileName = String.format("Staff_Food_Consolidated_Report_%s.pdf",
                    reportDate.format(FILE_DATE_FMT));

            Map<String, byte[]> attachments = new LinkedHashMap<>();
            attachments.put(fileName, pdf);

            emailService.sendWithAttachments(
                    toList.toArray(new String[0]),
                    ccList.toArray(new String[0]),
                    subject, body, attachments);

            logger.info("✅ Staff Food consolidated report sent to {} (cc={}) — {} employee row(s), {} location(s)",
                    toList, ccList, combined.size(), totals.locationCount);

        } catch (Exception ex) {
            logger.error("❌ Unexpected error building/sending Staff Food report: {}", ex.getMessage(), ex);
        } finally {
            logger.info("📅 [END] Staff Food consolidated report job completed");
        }
    }

    /**
     * Loops every configured location, resolves its client code, and pulls
     * that location's staff food rows for the given date — reusing the
     * already-working summaryService.getStaffFoodReport() untouched.
     */
    public List<StaffFoodRow> buildConsolidatedRows(LocalDate reportDate, List<String> locations) {
        List<StaffFoodRow> combined = new ArrayList<>();
        for (String loc : locations) {
            String clientCode = summaryService.getClientCodeForLocationUnscoped(loc);
            if (clientCode == null) {
                logger.warn("⚠️ No client code for location='{}'. Skipping.", loc);
                continue;
            }
            try {
                List<StaffFoodRow> rows = summaryService.getStaffFoodReport(reportDate, loc, clientCode);
                if (rows != null && !rows.isEmpty()) {
                    combined.addAll(rows);
                    logger.info("➕ {} staff food row(s) added for location='{}' (client={})",
                            rows.size(), loc, clientCode);
                }
            } catch (Exception ex) {
                logger.error("❌ Error fetching staff food rows for location='{}': {}", loc, ex.getMessage(), ex);
            }
        }
        return combined;
    }

    // ---------------- helpers ----------------

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    public static class FoodTotals {
        public int totalEmployees;
        public int locationCount;
        public long breakfastCount;
        public long lunchCount;
        public long dinnerCount;
    }

    public FoodTotals computeTotals(List<StaffFoodRow> rows) {
        FoodTotals t = new FoodTotals();
        Set<String> locations = new LinkedHashSet<>();
        for (StaffFoodRow r : rows) {
            if (r.getLocation() != null && !r.getLocation().isBlank()) locations.add(r.getLocation().trim());
            if ("Y".equalsIgnoreCase(r.getBreakfast())) t.breakfastCount++;
            if ("Y".equalsIgnoreCase(r.getLunch())) t.lunchCount++;
            if ("Y".equalsIgnoreCase(r.getDinner())) t.dinnerCount++;
        }
        t.totalEmployees = rows.size();
        t.locationCount = locations.size();
        return t;
    }

    /**
     * Professional HTML email — branded header bar, quick-glance stat cards,
     * and a clean footer. Matches the visual tone of the PDF (same blue accent).
     */
    private String buildProfessionalEmailBody(LocalDate reportDate, FoodTotals totals) {
        String formattedDate = reportDate.format(SUBJECT_DATE_FMT);
        return "<html><body style='margin:0;padding:0;background:#f4f6f8;font-family:Segoe UI, Arial, sans-serif;color:#222;'>"
                + "<table role='presentation' width='100%' cellpadding='0' cellspacing='0' style='background:#f4f6f8;padding:24px 0;'>"
                + "<tr><td align='center'>"
                + "<table role='presentation' width='600' cellpadding='0' cellspacing='0' "
                + "style='background:#ffffff;border-radius:8px;overflow:hidden;box-shadow:0 1px 4px rgba(0,0,0,0.08);'>"

                // Header bar
                + "<tr><td style='background:#1e73be;padding:20px 28px;'>"
                + "<h1 style='margin:0;color:#ffffff;font-size:20px;font-weight:600;'>Staff Food Report</h1>"
                + "<p style='margin:4px 0 0;color:#dce9f7;font-size:13px;'>All Locations — Consolidated Summary</p>"
                + "</td></tr>"

                // Greeting + intro
                + "<tr><td style='padding:24px 28px 8px;'>"
                + "<p style='margin:0 0 12px;font-size:14px;line-height:1.6;'>Hello,</p>"
                + "<p style='margin:0 0 16px;font-size:14px;line-height:1.6;'>"
                + "Please find attached the consolidated <strong>Staff Food Report</strong> for "
                + "<strong>" + formattedDate + "</strong>, covering all configured locations.</p>"
                + "</td></tr>"

                // Stat cards
                + "<tr><td style='padding:0 28px 20px;'>"
                + "<table role='presentation' width='100%' cellpadding='0' cellspacing='0'>"
                + "<tr>"
                + statCell("Employees", String.valueOf(totals.totalEmployees))
                + statCell("Locations", String.valueOf(totals.locationCount))
                + "</tr><tr><td style='height:10px;' colspan='2'></td></tr><tr>"
                + statCell("Breakfast", String.valueOf(totals.breakfastCount))
                + statCell("Lunch", String.valueOf(totals.lunchCount))
                + "</tr><tr><td style='height:10px;' colspan='2'></td></tr><tr>"
                + statCell("Dinner", String.valueOf(totals.dinnerCount))
                + "<td></td>"
                + "</tr>"
                + "</table>"
                + "</td></tr>"

                // Note + CTA
                + "<tr><td style='padding:0 28px 24px;'>"
                + "<p style='margin:0;font-size:13px;line-height:1.6;color:#555;'>"
                + "The attached PDF includes a full employee-wise breakdown and a location-wise summary table. "
                + "If you need any additional details or clarifications, please reply to this email.</p>"
                + "</td></tr>"

                // Footer
                + "<tr><td style='background:#f8f9fb;padding:18px 28px;border-top:1px solid #eee;'>"
                + "<p style='margin:0;font-size:12px;color:#888;'>With Best Regards,<br/>"
                + "<span style='font-size:13px;font-weight:600;color:#333;'>Tamsen Support Team</span><br/>"
                + "<a href='mailto:info@tamsen.in' style='font-size:11px;color:#1e73be;text-decoration:none;'>info@tamsen.in</a></p>"
                + "</td></tr>"

                + "</table>"
                + "</td></tr></table>"
                + "</body></html>";
    }

    private String statCell(String label, String value) {
        return "<td width='50%' style='background:#f0f5fb;border-radius:6px;padding:14px 16px;'>"
                + "<div style='font-size:11px;color:#5a7590;text-transform:uppercase;letter-spacing:.04em;'>" + label + "</div>"
                + "<div style='font-size:22px;font-weight:700;color:#1e73be;margin-top:4px;'>" + value + "</div>"
                + "</td>";
    }
}

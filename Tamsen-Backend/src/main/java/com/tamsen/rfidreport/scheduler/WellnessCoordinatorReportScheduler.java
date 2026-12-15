package com.tamsen.rfidreport.scheduler;
import com.tamsen.rfidreport.dto.DesignationRoomSummary;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.WellnessCoordinatorReportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * ============================================================================
 * NEW, STANDALONE report — does NOT modify or call into EmailScheduler.java.
 * ============================================================================
 *
 * Purpose:
 *   Build ONE consolidated PDF (merging every configured location) for the
 *   designation "Executive - Wellness Coordinator" and email it automatically
 *   every day at a configured time (default 09:00) to a fixed top-management
 *   recipient list.
 *
 * Why a separate scheduler instead of extending EmailScheduler:
 *   - Keeps this feature 100% isolated — zero risk to existing per-location
 *     Tower/Room/NonPunching email jobs.
 *   - Uses its OWN recipient list (application.properties keys below),
 *     completely separate from recipients.txt / cc_recipients.txt used by
 *     the existing EmailScheduler, so nothing in the existing recipient
 *     management screens/files is touched.
 *   - Reuses (without modifying) the already-existing designation-report
 *     building blocks: repository.findDesignationRoomSummary(),
 *     summaryService.buildDesignationRoomSummaries(),
 *     summaryService.normalizeDesignationCsv(),
 *     summaryService.getClientCodeForLocation(),
 *     pdfReportGenerator.generateDesignationRoomReportPdf(),
 *     emailService.sendWithAttachments().
 *
 * How the "single consolidated report across all locations" is built:
 *   1. Read configured locations from the existing `report.locations` property.
 *   2. For each location, resolve its client code (multi-tenant safe) and
 *      pull ONLY "Executive - Wellness Coordinator" rows for that location
 *      via the existing findDesignationRoomSummary query.
 *   3. Merge all locations' raw rows into a single list.
 *   4. Run the merged list once through buildDesignationRoomSummaries() so
 *      S.No numbering is continuous across the whole report (not reset per
 *      location).
 *   5. Render ONE PDF via generateDesignationRoomReportPdf() with
 *      location = "All Locations".
 *   6. Email that single PDF to the configured top-management recipients.
 * ============================================================================
 */
/**
 * ============================================================================
 * FIXED VERSION — now uses WellnessCoordinatorReportService, which reads the
 * full NameMapping roster (LEFT JOIN Main), so employees with ZERO punches
 * still appear in the PDF as "Not Visited" instead of being silently missing.
 *
 * Does NOT touch EmailScheduler.java, MainController.java, SummaryService.java,
 * EmployeeSwipeRepository.java, or PdfReportGenerator.java.
 * ============================================================================
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class WellnessCoordinatorReportScheduler {

    private static final Logger logger = LoggerFactory.getLogger(WellnessCoordinatorReportScheduler.class);
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ISO_DATE;

    private final WellnessCoordinatorReportService wellnessReportService;
    private final PdfReportGenerator pdfReportGenerator;
    private final Emailservices emailService;

    @Value("${wellness.report.designation:Executive - Wellness Coordinator}")
    private String designationName;

    @Value("${wellness.report.daysAgo:1}")
    private int daysAgo;

    @Value("${wellness.report.recipients.to:}")
    private String toRecipientsCsv;

    @Value("${wellness.report.recipients.cc:}")
    private String ccRecipientsCsv;

    @Value("${wellness.report.enabled:true}")
    private boolean reportEnabled;

    public WellnessCoordinatorReportScheduler(WellnessCoordinatorReportService wellnessReportService,
                                              PdfReportGenerator pdfReportGenerator,
                                              Emailservices emailService) {
        this.wellnessReportService = wellnessReportService;
        this.pdfReportGenerator = pdfReportGenerator;
        this.emailService = emailService;
    }

    @Scheduled(cron = "${wellness.report.cron:0 0 9 * * ?}")
    public void sendConsolidatedWellnessCoordinatorReport() {
        if (!reportEnabled) {
            logger.info("🟡 Wellness Coordinator consolidated report disabled. Skipping.");
            return;
        }

        logger.info("📅 [START] Wellness Coordinator consolidated report job triggered");

        try {
            LocalDate reportDate = LocalDate.now().minusDays(daysAgo);

            List<DesignationRoomSummary> consolidated =
                    wellnessReportService.buildConsolidatedReport(reportDate, reportDate);

            if (consolidated.isEmpty()) {
                logger.info("ℹ️ No employees found for designation='{}' on {}. Nothing to send.",
                        designationName, reportDate);
                return;
            }

            byte[] pdf = pdfReportGenerator.generateDesignationRoomReportPdf(
                    consolidated, reportDate, reportDate, "All Locations", designationName);

            if (pdf == null || pdf.length == 0) {
                logger.error("❌ PDF generation returned empty content. Aborting send.");
                return;
            }

            List<String> toList = parseCsv(toRecipientsCsv);
            List<String> ccList = parseCsv(ccRecipientsCsv);

            if (toList.isEmpty()) {
                logger.warn("⚠️ No TO recipients configured under 'wellness.report.recipients.to'. PDF generated but NOT sent.");
                return;
            }

            String subject = "Wellness Coordinator Consolidated Report – All Locations – "
                    + reportDate.format(SUBJECT_DATE_FMT);
            String body = buildEmailBody(reportDate, consolidated.size());
            String fileName = String.format("Wellness_Coordinator_Consolidated_Report_%s.pdf",
                    reportDate.format(FILE_DATE_FMT));

            Map<String, byte[]> attachments = new LinkedHashMap<>();
            attachments.put(fileName, pdf);

            emailService.sendWithAttachments(
                    toList.toArray(new String[0]),
                    ccList.toArray(new String[0]),
                    subject, body, attachments);

            logger.info("✅ Wellness Coordinator consolidated report sent to {} (cc={}) with {} row(s)",
                    toList, ccList, consolidated.size());

        } catch (Exception ex) {
            logger.error("❌ Unexpected error building/sending Wellness Coordinator report: {}", ex.getMessage(), ex);
        } finally {
            logger.info("📅 [END] Wellness Coordinator consolidated report job completed");
        }
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    private String buildEmailBody(LocalDate reportDate, int rowCount) {
        String formattedDate = reportDate.format(SUBJECT_DATE_FMT);
        return "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>"
                + "<p>Please find attached the <strong>consolidated Wellness Coordinator report</strong> "
                + "for <strong>" + formattedDate + "</strong>, covering all configured locations "
                + "(" + rowCount + " record(s), including employees who did not punch).</p>"
                + "<p>If you need any additional details or clarifications, please reply to this email.</p>"
                + "<hr style='border:none; border-top:1px solid #eee; margin:12px 0;'/>"
                + "<p style='margin:0;'>With Best Regards,<br/>"
                + "<span style='font-size:13px; font-weight:600;'>Tamsen Support Team</span><br/>"
                + "<a href='mailto:info@tamsen.in' style='font-size:10px; color:#2c3e50; text-decoration:none;'>info@tamsen.in</a></p>"
                + "</body></html>";
    }
}
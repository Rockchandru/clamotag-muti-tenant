package com.tamsen.rfidreport.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RfidStaffReportSender {

    private static final Logger logger = LoggerFactory.getLogger(RfidStaffReportSender.class);
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final RfidStaffReportService reportService;
    private final RfidStaffExcelGenerator excelGenerator;
    private final Emailservices emailService;

    @Value("${rfid.staff.zone:Asia/Kolkata}")
    private String zone;

    // rfid.staff.recipients.* இல்லையென்றால் rfid.consolidated.recipients.* பயன்படுத்தும்
    @Value("${rfid.staff.recipients.to:${rfid.consolidated.recipients.to:}}")
    private String toCsv;

    @Value("${rfid.staff.recipients.cc:${rfid.consolidated.recipients.cc:}}")
    private String ccCsv;

    public RfidStaffReportSender(RfidStaffReportService reportService,
                                 RfidStaffExcelGenerator excelGenerator,
                                 Emailservices emailService) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.emailService = emailService;
    }

    public LocalDate today() { return LocalDate.now(ZoneId.of(zone)); }

    public List<String> configuredTo() { return parseCsv(toCsv); }

    public List<String> configuredCc() { return parseCsv(ccCsv); }

    /** @return rows sent; 0 = no data; -1 = no TO recipients */
    public int send(LocalDate start, LocalDate end, String clientCode,
                    List<String> to, List<String> cc, boolean testMode) throws Exception {

        if (to == null || to.isEmpty()) {
            logger.warn("⚠️ RFID staff report: no TO recipients. Not sent.");
            return -1;
        }

        List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows = reportService.build(start, end, clientCode);
        if (rows.isEmpty()) {
            logger.info("ℹ️ RFID staff report: no rows for {} to {}. Nothing to send.", start, end);
            return 0;
        }

        String title = reportService.getTitle();
        byte[] xlsx = excelGenerator.generate(rows, start, end, title);

        String period = start.equals(end)
                ? start.format(SUBJECT_DATE_FMT)
                : start.format(SUBJECT_DATE_FMT) + " to " + end.format(SUBJECT_DATE_FMT);
        String fileName = "RFID_Staff_Report_" + start + (start.equals(end) ? "" : "_to_" + end) + ".xlsx";
        String subject = (testMode ? "[TEST] " : "") + title + " – " + period;

        long zero = rows.stream().filter(r -> r.getTotalPunch() == 0).count();
        long below = rows.stream().filter(r -> r.getTotalPunch() < r.getExpectedPunch()).count();

        String body = "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>"
                + "<p>Please find attached the <strong>" + esc(title) + "</strong> for <strong>"
                + period + "</strong>.</p>"
                + "<p>Total employees: <strong>" + rows.size() + "</strong> &nbsp;|&nbsp; "
                + "Below expected punch: <strong>" + below + "</strong> &nbsp;|&nbsp; "
                + "Zero punch: <strong>" + zero + "</strong><br/>"
                + "Sorted by lowest total punch first. Expected punch is as per the management list. "
                + "Low punch employees are highlighted in red.</p>"
                + "<hr style='border:none; border-top:1px solid #eee; margin:12px 0;'/>"
                + "<p style='margin:0;'>With Best Regards,<br/>"
                + "<span style='font-size:13px; font-weight:600;'>Tamsen Support Team</span><br/>"
                + "<a href='mailto:info@tamsen.in' style='font-size:10px; color:#2c3e50; text-decoration:none;'>info@tamsen.in</a></p>"
                + "</body></html>";

        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put(fileName, xlsx);

        emailService.sendWithAttachments(
                to.toArray(new String[0]),
                (cc == null ? new String[0] : cc.toArray(new String[0])),
                subject, body, attachments);

        logger.info("✅ RFID staff report sent to {} (cc={}) with {} row(s) for {} to {}",
                to, cc, rows.size(), start, end);
        return rows.size();
    }

    private String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}

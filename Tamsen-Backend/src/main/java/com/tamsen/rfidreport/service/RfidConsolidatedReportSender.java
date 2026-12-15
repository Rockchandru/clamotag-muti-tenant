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
public class RfidConsolidatedReportSender {

    private static final Logger logger = LoggerFactory.getLogger(RfidConsolidatedReportSender.class);
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final RfidConsolidatedReportService reportService;
    private final RfidConsolidatedExcelGenerator excelGenerator;
    private final Emailservices emailService;

    @Value("${rfid.consolidated.zone:Asia/Kolkata}")
    private String zone;

    @Value("${rfid.consolidated.recipients.to:}")
    private String toCsv;

    @Value("${rfid.consolidated.recipients.cc:}")
    private String ccCsv;

    public RfidConsolidatedReportSender(RfidConsolidatedReportService reportService,
                                        RfidConsolidatedExcelGenerator excelGenerator,
                                        Emailservices emailService) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.emailService = emailService;
    }

    public LocalDate today() {
        return LocalDate.now(ZoneId.of(zone));
    }

    public List<String> configuredTo() { return parseCsv(toCsv); }

    public List<String> configuredCc() { return parseCsv(ccCsv); }

    /** @return rows sent; 0 = no data; -1 = no TO recipients */
    public int send(LocalDate start, LocalDate end, String clientCode,
                    List<String> to, List<String> cc, boolean testMode) throws Exception {

        if (to == null || to.isEmpty()) {
            logger.warn("⚠️ RFID consolidated: no TO recipients. Not sent.");
            return -1;
        }

        List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows = reportService.build(start, end, clientCode);
        if (rows.isEmpty()) {
            logger.info("ℹ️ RFID consolidated: no rows for {} to {}. Nothing to send.", start, end);
            return 0;
        }

        byte[] xlsx = excelGenerator.generate(rows, start, end);

        String period = start.equals(end)
                ? start.format(SUBJECT_DATE_FMT)
                : start.format(SUBJECT_DATE_FMT) + " to " + end.format(SUBJECT_DATE_FMT);
        String fileName = "RFID_Management_Consolidated_Report_" + start
                + (start.equals(end) ? "" : "_to_" + end) + ".xlsx";
        String subject = (testMode ? "[TEST] " : "") + "RFID Management Consolidated Report – " + period;

        long below = rows.stream().filter(r -> r.getTotalPunch() < r.getExpectedPunch()).count();

        String body = "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>"
                + "<p>Please find attached the <strong>RFID Management Consolidated Report</strong> for <strong>"
                + period + "</strong> covering all locations.</p>"
                + "<p>Total employees: <strong>" + rows.size() + "</strong> &nbsp;|&nbsp; "
                + "Below expected punch: <strong>" + below + "</strong><br/>"
                + "Sorted by lowest total punch first. Low punch employees are highlighted in red.</p>"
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

        logger.info("✅ RFID consolidated Excel sent to {} (cc={}) with {} row(s) for {} to {}",
                to, cc, rows.size(), start, end);
        return rows.size();
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Collections.emptyList();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}
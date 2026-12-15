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
public class RfidNightReportSender {

    private static final Logger logger = LoggerFactory.getLogger(RfidNightReportSender.class);
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final RfidNightReportService reportService;
    private final RfidNightExcelGenerator excelGenerator;
    private final Emailservices emailService;

    @Value("${rfid.night.zone:Asia/Kolkata}")
    private String zone;

    @Value("${rfid.night.recipients.to:}")
    private String toCsv;

    @Value("${rfid.night.recipients.cc:}")
    private String ccCsv;

    public RfidNightReportSender(RfidNightReportService reportService,
                                 RfidNightExcelGenerator excelGenerator,
                                 Emailservices emailService) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.emailService = emailService;
    }

    public LocalDate today() { return LocalDate.now(ZoneId.of(zone)); }

    public List<String> configuredTo() { return parseCsv(toCsv); }

    public List<String> configuredCc() { return parseCsv(ccCsv); }

    /** @return rows sent; 0 = no data; -1 = no TO recipients */
    public int send(LocalDate date, String clientCode,
                    List<String> to, List<String> cc, boolean testMode) throws Exception {

        if (to == null || to.isEmpty()) {
            logger.warn("⚠️ RFID night report: no TO recipients. Not sent.");
            return -1;
        }

        List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows = reportService.build(date, clientCode);
        if (rows.isEmpty()) {
            logger.info("ℹ️ RFID night report: no swipes in window for {}. Nothing to send.", date);
            return 0;
        }

        String windowText = reportService.windowText();
        byte[] xlsx = excelGenerator.generate(rows, date, windowText);

        String period = date.format(SUBJECT_DATE_FMT) + " (" + windowText + ")";
        String fileName = "RFID_Report_Night_" + date + ".xlsx";
        String subject = (testMode ? "[TEST] " : "") + "RFID Report – " + period;

        long below = rows.stream().filter(r -> r.getTotalPunch() < r.getExpectedPunch()).count();

        String body = "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>"
                + "<p>Please find attached the <strong>RFID Report</strong> for <strong>"
                + date.format(SUBJECT_DATE_FMT) + "</strong>, covering swipes between <strong>"
                + windowText + "</strong> only.</p>"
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

        logger.info("✅ RFID night report sent to {} (cc={}) with {} row(s) for {}", to, cc, rows.size(), date);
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
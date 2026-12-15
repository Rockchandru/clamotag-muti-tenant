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
public class RfidEmployeeReportSender {

    private static final Logger logger = LoggerFactory.getLogger(RfidEmployeeReportSender.class);
    private static final DateTimeFormatter SUBJECT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final RfidEmployeeReportService reportService;
    private final RfidEmployeeExcelGenerator excelGenerator;
    private final Emailservices emailService;

    @Value("${rfid.employee.zone:Asia/Kolkata}")
    private String zone;

    // TO / CC: rfid.employee.* இல்லையென்றால் rfid.consolidated.* recipients பயன்படுத்தும்
    @Value("${rfid.employee.recipients.to:${rfid.consolidated.recipients.to:}}")
    private String toCsv;

    @Value("${rfid.employee.recipients.cc:${rfid.consolidated.recipients.cc:}}")
    private String ccCsv;

    public RfidEmployeeReportSender(RfidEmployeeReportService reportService,
                                    RfidEmployeeExcelGenerator excelGenerator,
                                    Emailservices emailService) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.emailService = emailService;
    }

    public LocalDate today() { return LocalDate.now(ZoneId.of(zone)); }

    public List<String> configuredTo() { return parseCsv(toCsv); }

    public List<String> configuredCc() { return parseCsv(ccCsv); }

    /** @return total swipes sent; 0 = no punch data; -1 = no TO recipients */
    public int send(String employeeNo, LocalDate from, LocalDate to, String clientCode,
                    List<String> toList, List<String> ccList, boolean testMode) throws Exception {

        if (toList == null || toList.isEmpty()) {
            logger.warn("⚠️ RFID employee report: no TO recipients. Not sent.");
            return -1;
        }

        RfidEmployeeReportService.Result res = reportService.build(employeeNo, from, to, clientCode);
        if (res.isEmpty()) {
            logger.info("ℹ️ RFID employee report: no punches for {} ({} to {}). Nothing to send.", employeeNo, from, to);
            return 0;
        }

        byte[] xlsx = excelGenerator.generate(res);

        String period = res.from.equals(res.to)
                ? res.from.format(SUBJECT_DATE_FMT)
                : res.from.format(SUBJECT_DATE_FMT) + " to " + res.to.format(SUBJECT_DATE_FMT);
        String who = (res.name.isBlank() ? res.employeeNo : res.name + " (" + res.employeeNo + ")");
        String fileName = "RFID_Employee_Report_" + res.employeeNo + "_" + res.from
                + (res.from.equals(res.to) ? "" : "_to_" + res.to) + ".xlsx";
        String subject = (testMode ? "[TEST] " : "") + "RFID Employee Report – " + who + " – " + period;

        StringBuilder rowsHtml = new StringBuilder();
        for (RfidEmployeeReportService.LocationSummary ls : res.summaries) {
            rowsHtml.append("<tr><td style='padding:4px 10px;border:1px solid #ddd;'>").append(esc(ls.location))
                    .append("</td><td style='padding:4px 10px;border:1px solid #ddd;text-align:center;'>").append(ls.swipes)
                    .append("</td><td style='padding:4px 10px;border:1px solid #ddd;text-align:center;'>").append(ls.punches)
                    .append("</td></tr>");
        }

        String body = "<html><body style='font-family:Arial, sans-serif; color:#222; line-height:1.4;'>"
                + "<p>Please find attached the <strong>RFID Employee Report</strong> for <strong>" + esc(who)
                + "</strong> (" + esc(res.designation) + ") for <strong>" + period + "</strong>.</p>"
                + "<table style='border-collapse:collapse;font-size:13px;'>"
                + "<tr style='background:#000080;color:#fff;'><th style='padding:4px 10px;'>Location</th>"
                + "<th style='padding:4px 10px;'>Swipes</th><th style='padding:4px 10px;'>Punch (In/Out)</th></tr>"
                + rowsHtml
                + "</table>"
                + "<hr style='border:none; border-top:1px solid #eee; margin:12px 0;'/>"
                + "<p style='margin:0;'>With Best Regards,<br/>"
                + "<span style='font-size:13px; font-weight:600;'>Tamsen Support Team</span><br/>"
                + "<a href='mailto:info@tamsen.in' style='font-size:10px; color:#2c3e50; text-decoration:none;'>info@tamsen.in</a></p>"
                + "</body></html>";

        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put(fileName, xlsx);

        emailService.sendWithAttachments(
                toList.toArray(new String[0]),
                (ccList == null ? new String[0] : ccList.toArray(new String[0])),
                subject, body, attachments);

        logger.info("✅ RFID employee report sent for {} to {} (cc={}) swipes={} locations={}",
                employeeNo, toList, ccList, res.totalSwipes, res.summaries.size());
        return (int) Math.min(res.totalSwipes, Integer.MAX_VALUE);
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
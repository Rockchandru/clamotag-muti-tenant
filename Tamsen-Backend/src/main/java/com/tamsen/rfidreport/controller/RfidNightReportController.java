package com.tamsen.rfidreport.controller;

import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.dto.RfidConsolidatedRow;
import com.tamsen.rfidreport.service.RfidNightExcelGenerator;
import com.tamsen.rfidreport.service.RfidNightReportSender;
import com.tamsen.rfidreport.service.RfidNightReportService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/rfid-night")
public class RfidNightReportController {

    private final RfidNightReportService reportService;
    private final RfidNightExcelGenerator excelGenerator;
    private final RfidNightReportSender sender;

    public RfidNightReportController(RfidNightReportService reportService,
                                     RfidNightExcelGenerator excelGenerator,
                                     RfidNightReportSender sender) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.sender = sender;
    }

    /** JSON preview. date = the date the night STARTS (10 PM). Default: yesterday. */
    @GetMapping("/preview")
    public ResponseEntity<?> preview(@RequestParam(required = false) String date) {
        LocalDate d = parse(date);
        List<RfidConsolidatedRow> rows = reportService.build(d, TenantContext.getClientCode());
        LocalDateTime[] w = reportService.window(d);
        return ResponseEntity.ok(Map.of(
                "totalRows", rows.size(),
                "data", rows,
                "windowStart", w[0].toString(),
                "windowEnd", w[1].toString()));
    }

    /** Download the Excel file. */
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String date) throws Exception {
        LocalDate d = parse(date);
        List<RfidConsolidatedRow> rows = reportService.build(d, TenantContext.getClientCode());
        if (rows.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).build();

        byte[] xlsx = excelGenerator.generate(rows, d, reportService.windowText());
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        h.setContentLength(xlsx.length);
        h.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''RFID_Report_Night_" + d + ".xlsx");
        h.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");
        return new ResponseEntity<>(xlsx, h, HttpStatus.OK);
    }

    /**
     * URGENT / MANUAL SEND (Postman).
     * Optional ?overrideToCsv=you@x.com sends ONLY to that address, NO CC (safe test).
     */
    @PostMapping("/send-now")
    public ResponseEntity<String> sendNow(@RequestParam(required = false) String date,
                                          @RequestParam(required = false) String overrideToCsv) throws Exception {
        LocalDate d = parse(date);
        boolean test = overrideToCsv != null && !overrideToCsv.isBlank();
        List<String> to = test ? csv(overrideToCsv) : sender.configuredTo();
        List<String> cc = test ? Collections.emptyList() : sender.configuredCc();

        int sent = sender.send(d, TenantContext.getClientCode(), to, cc, test);

        if (sent == -1) {
            return ResponseEntity.badRequest().body("No TO recipients (rfid.night.recipients.to is empty).");
        }
        if (sent == 0) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }
        return ResponseEntity.ok("✅ Night report sent to " + to + " (cc=" + cc + ") with " + sent
                + " employee(s) for night starting " + d);
    }

    private LocalDate parse(String date) {
        try {
            if (date != null && !date.isBlank()) return LocalDate.parse(date.trim());
        } catch (DateTimeParseException ignored) { }
        return sender.today().minusDays(1);
    }

    private List<String> csv(String s) {
        return Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                .collect(Collectors.toList());
    }
}
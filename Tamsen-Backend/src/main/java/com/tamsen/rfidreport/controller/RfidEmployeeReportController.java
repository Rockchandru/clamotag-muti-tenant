package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.service.RfidEmployeeExcelGenerator;
import com.tamsen.rfidreport.service.RfidEmployeeReportSender;
import com.tamsen.rfidreport.service.RfidEmployeeReportService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/rfid-employee")
public class RfidEmployeeReportController {

    private final RfidEmployeeReportService reportService;
    private final RfidEmployeeExcelGenerator excelGenerator;
    private final RfidEmployeeReportSender sender;

    public RfidEmployeeReportController(RfidEmployeeReportService reportService,
                                        RfidEmployeeExcelGenerator excelGenerator,
                                        RfidEmployeeReportSender sender) {
        this.reportService = reportService;
        this.excelGenerator = excelGenerator;
        this.sender = sender;
    }

    /** JSON preview. employeeNo கட்டாயம். date / fromDate+toDate இல்லையென்றால் நேற்று. */
    @GetMapping("/preview")
    public ResponseEntity<?> preview(@RequestParam String employeeNo,
                                     @RequestParam(required = false) String date,
                                     @RequestParam(required = false) String fromDate,
                                     @RequestParam(required = false) String toDate) {
        if (employeeNo == null || employeeNo.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "employeeNo is required"));
        }
        LocalDate[] r = range(date, fromDate, toDate);
        RfidEmployeeReportService.Result res =
                reportService.build(employeeNo, r[0], r[1], TenantContext.getClientCode());
        return ResponseEntity.ok(res);
    }

    /** Excel download. */
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam String employeeNo,
                                           @RequestParam(required = false) String date,
                                           @RequestParam(required = false) String fromDate,
                                           @RequestParam(required = false) String toDate) throws Exception {
        if (employeeNo == null || employeeNo.isBlank()) return ResponseEntity.badRequest().build();
        LocalDate[] r = range(date, fromDate, toDate);
        RfidEmployeeReportService.Result res =
                reportService.build(employeeNo, r[0], r[1], TenantContext.getClientCode());
        if (res.isEmpty()) return ResponseEntity.status(HttpStatus.NO_CONTENT).build();

        byte[] xlsx = excelGenerator.generate(res);
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        h.setContentLength(xlsx.length);
        h.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''RFID_Employee_Report_"
                + res.employeeNo + "_" + r[0] + ".xlsx");
        h.setCacheControl("no-store, no-cache, must-revalidate, max-age=0");
        return new ResponseEntity<>(xlsx, h, HttpStatus.OK);
    }

    /**
     * Mail அனுப்ப (Postman).
     * Default: configured TO + CC.
     * ?overrideToCsv=you@x.com  => அந்த address-க்கு மட்டும், CC இல்லாமல் (safe test).
     */
    @PostMapping("/send-now")
    public ResponseEntity<String> sendNow(@RequestParam String employeeNo,
                                          @RequestParam(required = false) String date,
                                          @RequestParam(required = false) String fromDate,
                                          @RequestParam(required = false) String toDate,
                                          @RequestParam(required = false) String overrideToCsv) throws Exception {
        if (employeeNo == null || employeeNo.isBlank()) {
            return ResponseEntity.badRequest().body("employeeNo is required");
        }
        LocalDate[] r = range(date, fromDate, toDate);

        boolean test = overrideToCsv != null && !overrideToCsv.isBlank();
        List<String> to = test ? csv(overrideToCsv) : sender.configuredTo();
        List<String> cc = test ? Collections.emptyList() : sender.configuredCc();

        int sent = sender.send(employeeNo.trim(), r[0], r[1], TenantContext.getClientCode(), to, cc, test);

        if (sent == -1) {
            return ResponseEntity.badRequest().body("No TO recipients configured.");
        }
        if (sent == 0) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }
        return ResponseEntity.ok("✅ Employee report for " + employeeNo.trim() + " sent to " + to
                + " (cc=" + cc + ") with " + sent + " swipe(s) for " + r[0] + " to " + r[1]);
    }

    private LocalDate[] range(String date, String fromDate, String toDate) {
        LocalDate yesterday = sender.today().minusDays(1);
        try {
            if (fromDate != null && !fromDate.isBlank() && toDate != null && !toDate.isBlank()) {
                LocalDate f = LocalDate.parse(fromDate.trim()), t = LocalDate.parse(toDate.trim());
                return t.isBefore(f) ? new LocalDate[]{t, f} : new LocalDate[]{f, t};
            }
            LocalDate d = (date != null && !date.isBlank()) ? LocalDate.parse(date.trim()) : yesterday;
            return new LocalDate[]{d, d};
        } catch (DateTimeParseException ex) {
            return new LocalDate[]{yesterday, yesterday};
        }
    }

    private List<String> csv(String s) {
        return Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                .collect(Collectors.toList());
    }
}
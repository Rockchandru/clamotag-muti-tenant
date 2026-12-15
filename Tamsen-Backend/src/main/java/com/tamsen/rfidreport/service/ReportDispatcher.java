package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.TimingDTO;
import com.tamsen.rfidreport.dto.NonPunchingRow;
import com.tamsen.rfidreport.dto.OfflineDevice;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Slf4j
@Service
public class ReportDispatcher {
    private final PdfReportGenerator pdfGenerator;
    private final ExcelReportGenerator excelGenerator;
    private final CsvReportGenerator csvGenerator;

    public ReportDispatcher(PdfReportGenerator pdfGenerator,
                            ExcelReportGenerator excelGenerator,
                            CsvReportGenerator csvGenerator) {
        this.pdfGenerator = pdfGenerator;
        this.excelGenerator = excelGenerator;
        this.csvGenerator = csvGenerator;
    }

    public byte[] generateFile(Object data, String format, LocalDate date, String location, String type) throws Exception {
        switch (format.toLowerCase()) {
            case "excel":
                return dispatchExcel(data, date, location, type);
            case "csv":
                return dispatchCsv(data, date, location, type);
            default:
                return dispatchPdf(data, date, location, type);
        }
    }

    private byte[] dispatchPdf(Object data, LocalDate date, String location, String type) throws Exception {
        switch (type.toLowerCase()) {
            case "timing": {
                if (data == null) return pdfGenerator.generateTimingPdf(List.of(), date, location);
                if (!(data instanceof List)) {
                    log.error("dispatchPdf: expected List for timing, got {}", data.getClass().getName());
                    throw new IllegalArgumentException("Invalid data for timing report: " + data.getClass().getName());
                }

                List<?> list = (List<?>) data;
                if (list.isEmpty()) return pdfGenerator.generateTimingPdf(List.of(), date, location);

                Object first = list.get(0);

                if (first instanceof TimingDTO) {
                    @SuppressWarnings("unchecked")
                    List<TimingDTO> dtos = (List<TimingDTO>) list;
                    return pdfGenerator.generateTimingPdf(dtos, date, location);
                }

                if (first instanceof Map) {
                    DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss");
                    List<TimingDTO> dtos = list.stream().map(obj -> {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> m = (Map<String, Object>) obj;
                        String interval = Objects.toString(m.getOrDefault("bucket", ""), "");
                        Object timeObj = m.get("time");
                        String timeStr = "";
                        if (timeObj instanceof java.time.LocalDateTime) {
                            timeStr = ((java.time.LocalDateTime) timeObj).format(timeFmt);
                        } else if (timeObj instanceof Timestamp) {
                            timeStr = ((Timestamp) timeObj).toLocalDateTime().format(timeFmt);
                        } else {
                            timeStr = Objects.toString(timeObj, "");
                        }
                        String emp = Objects.toString(m.getOrDefault("employeeNo", m.getOrDefault("employeeId", "")), "");
                        Object towersObj = m.get("towers");
                        String towers = "";
                        if (towersObj instanceof Collection) {
                            towers = ((Collection<?>) towersObj).stream().map(Object::toString).collect(Collectors.joining(","));
                        } else {
                            towers = Objects.toString(towersObj, "");
                        }
                        Integer count = 0;
                        Object c = m.get("count");
                        if (c instanceof Number) count = ((Number) c).intValue();
                        else count = Integer.valueOf(Objects.toString(c, "0"));
                        return new TimingDTO(interval, timeStr, emp, towers, count);
                    }).collect(Collectors.toList());

                    log.info("dispatchPdf: converted List<Map> to List<TimingDTO> size={}", dtos.size());
                    return pdfGenerator.generateTimingPdf(dtos, date, location);
                }

                log.error("dispatchPdf: unexpected element type for timing: {}", first.getClass().getName());
                throw new IllegalArgumentException("Unsupported element type for timing report: " + first.getClass().getName());
            }

            case "employee":
                return pdfGenerator.generateEmployeePdf((List<EmployeeFloorSummary>) data, date, location);
            case "tower":
                return pdfGenerator.generateTowerSummaryPdf((List<EmployeeFloorSummary>) data, date, location);
            case "nonpunching":
                return pdfGenerator.generateNonPunchingPdf((List<EmployeeFloorSummary>) data, date, location);
            case "offline":
                return pdfGenerator.generateOfflinePdf((List<OfflineDevice>) data, date, location, 0, 0, 0);
            default:
                return pdfGenerator.generateTowerSummaryPdf((List<EmployeeFloorSummary>) data, date, location);
        }
    }

    private byte[] dispatchExcel(Object data, LocalDate date, String location, String type) throws Exception {
        switch (type.toLowerCase()) {
            case "timing": {
                if (data == null) return excelGenerator.generateTimingExcel(List.of(), date, location);
                if (!(data instanceof List)) {
                    log.error("dispatchExcel: expected List for timing, got {}", data.getClass().getName());
                    throw new IllegalArgumentException("Invalid data for timing Excel: " + data.getClass().getName());
                }
                List<?> list = (List<?>) data;
                if (list.isEmpty()) return excelGenerator.generateTimingExcel(List.of(), date, location);
                Object first = list.get(0);

                if (first instanceof Map) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> maps = (List<Map<String, Object>>) list;
                    return excelGenerator.generateTimingExcel(maps, date, location);
                }

                if (first instanceof TimingDTO) {
                    List<Map<String, Object>> maps = ((List<?>) list).stream()
                            .map(obj -> timingDtoToMap((TimingDTO) obj, location))
                            .collect(Collectors.toList());
                    log.info("dispatchExcel: converted List<TimingDTO> to List<Map> size={}", maps.size());
                    return excelGenerator.generateTimingExcel(maps, date, location);
                }

                log.error("dispatchExcel: unexpected element type for timing: {}", first.getClass().getName());
                throw new IllegalArgumentException("Unsupported element type for timing Excel: " + first.getClass().getName());
            }

            case "offline":
                return excelGenerator.generateOfflineExcel((List<OfflineDevice>) data, date, location);
            case "employee":
                return excelGenerator.generateEmployeeExcel((List<EmployeeFloorSummary>) data, date, location);
            case "nonpunching":
                return excelGenerator.generateNonPunchingExcel((List<EmployeeFloorSummary>) data, date, location);
            default:
                return excelGenerator.generateTowerSummaryExcel((List<EmployeeFloorSummary>) data, date, location);
        }
    }

    private byte[] dispatchCsv(Object data, LocalDate date, String location, String type) throws Exception {
        switch (type.toLowerCase()) {
            case "timing": {
                if (data == null) return csvGenerator.generateTimingCsv(List.of(), date, location);
                if (!(data instanceof List)) {
                    log.error("dispatchCsv: expected List for timing, got {}", data.getClass().getName());
                    throw new IllegalArgumentException("Invalid data for timing CSV: " + data.getClass().getName());
                }
                List<?> list = (List<?>) data;
                if (list.isEmpty()) return csvGenerator.generateTimingCsv(List.of(), date, location);
                Object first = list.get(0);

                if (first instanceof Map) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> maps = (List<Map<String, Object>>) list;
                    return csvGenerator.generateTimingCsv(maps, date, location);
                }

                if (first instanceof TimingDTO) {
                    List<Map<String, Object>> maps = ((List<?>) list).stream()
                            .map(obj -> timingDtoToMap((TimingDTO) obj, location))
                            .collect(Collectors.toList());
                    log.info("dispatchCsv: converted List<TimingDTO> to List<Map> size={}", maps.size());
                    return csvGenerator.generateTimingCsv(maps, date, location);
                }

                log.error("dispatchCsv: unexpected element type for timing: {}", first.getClass().getName());
                throw new IllegalArgumentException("Unsupported element type for timing CSV: " + first.getClass().getName());
            }

            case "offline":
                return csvGenerator.generateOfflineCsv((List<OfflineDevice>) data, date, location);

            case "nonpunching": {
                List<EmployeeFloorSummary> summaries = (List<EmployeeFloorSummary>) data;
                List<NonPunchingRow> npRows = summaries == null ? List.of() :
                        IntStream.range(0, summaries.size())
                                .mapToObj(i -> new NonPunchingRow(i + 1,
                                        summaries.get(i).getEmployeeId(),
                                        summaries.get(i).getEmployeeName(),
                                        summaries.get(i).getDesignation()))
                                .collect(Collectors.toList());
                return csvGenerator.generateNonPunchingCsv(npRows, date, location);
            }

            default:
                return csvGenerator.generateTowerSummaryCsv((List<EmployeeFloorSummary>) data, date, location);
        }
    }

    // Helper: convert TimingDTO -> Map expected by CSV/Excel generators
    private Map<String, Object> timingDtoToMap(TimingDTO t, String location) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bucket", t.getInterval());
        m.put("time", t.getTime());
        m.put("employeeNo", t.getEmployeeId());
        m.put("location", location);
        m.put("towers", t.getTower() == null ? List.of() : Arrays.asList(t.getTower().split(",")));
        m.put("count", t.getCount() == null ? 0 : t.getCount());
        return m;
    }
}

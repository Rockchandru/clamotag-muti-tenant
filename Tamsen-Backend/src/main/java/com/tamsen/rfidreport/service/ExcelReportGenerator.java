package com.tamsen.rfidreport.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

import com.tamsen.rfidreport.dto.OfflineDevice;
import com.tamsen.rfidreport.dto.RoomPunchSummary;
import com.tamsen.rfidreport.dto.StaffFoodRow;
import org.apache.poi.ss.usermodel.*;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;


import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Service;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
// Add these imports if not present


@Service
public class ExcelReportGenerator {

    // Place this inside the same top-level class (as a static nested class) or in its own file.
    public static class LocationCounts {
        public long breakfast = 0;
        public long lunch = 0;
        public long dinner = 0;
        public long total = 0;
    }

    public byte[] generateTowerSummaryExcel(List<EmployeeFloorSummary> summaries,
                                            LocalDate reportDate,
                                            String location) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Report");

        // Header row
        Row header = sheet.createRow(0);
        String[] headers = {"Employee ID","Name","Designation","A","B","C","D","E",
                            "Expected","Actual","Missing","Total"};
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }

        // Data rows
        int rowIdx = 1;
        for (EmployeeFloorSummary s : summaries) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(s.getEmployeeId());
            row.createCell(1).setCellValue(s.getEmployeeName());
            row.createCell(2).setCellValue(s.getDesignation());
            row.createCell(3).setCellValue(s.getTowerA());
            row.createCell(4).setCellValue(s.getTowerB());
            row.createCell(5).setCellValue(s.getTowerC());
            row.createCell(6).setCellValue(s.getTowerD());
            row.createCell(7).setCellValue(s.getTowerE());
            row.createCell(8).setCellValue(s.getExpectedPunch());
            row.createCell(9).setCellValue(s.getRawCount());
            row.createCell(10).setCellValue(s.getMissingPunch());
            row.createCell(11).setCellValue(s.getTotal());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }

    // Offline report
    public byte[] generateOfflineExcel(List<OfflineDevice> devices,
                                       LocalDate reportDate,
                                       String location) throws IOException {
        if (devices == null) devices = List.of();

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Offline Report");

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            String[] headers = {"S.No", "Room/Device", "Floor", "Location"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headerStyle);
            }

            int rowIdx = 1;
            int idx = 1;
            for (OfflineDevice d : devices) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(idx++);
                row.createCell(1).setCellValue(Objects.toString(d.getRoomNumber(), ""));
                row.createCell(2).setCellValue(Objects.toString(d.getFloorNumber(), ""));
                row.createCell(3).setCellValue(Objects.toString(d.getLocation(), ""));
            }

            for (int i = 0; i < headers.length; i++) sheet.autoSizeColumn(i);

            workbook.write(out);
            return out.toByteArray();
        }
    }


    // Timing report (List<Map<String,Object>> timingData)
    public byte[] generateTimingExcel(List<Map<String,Object>> timingData,
                                      LocalDate reportDate,
                                      String location) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Timing Report");

        Row header = sheet.createRow(0);
        String[] headers = {"Interval","Employee ID","Name","Tower","Location"};
        for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);

        int rowIdx = 1;
        for (Map<String,Object> rowData : timingData) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(String.valueOf(rowData.getOrDefault("interval","")));
            row.createCell(1).setCellValue(String.valueOf(rowData.getOrDefault("employeeId","")));
            row.createCell(2).setCellValue(String.valueOf(rowData.getOrDefault("employeeName","")));
            row.createCell(3).setCellValue(String.valueOf(rowData.getOrDefault("tower","")));
            row.createCell(4).setCellValue(location == null ? "" : location);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }

    // Non-punching report
    public byte[] generateNonPunchingExcel(List<EmployeeFloorSummary> summaries,
                                           LocalDate reportDate,
                                           String location) throws IOException {
        if (summaries == null) summaries = List.of();

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("NonPunching Report");

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            String[] headers = {"S.No", "Employee ID", "Name", "Designation"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headerStyle);
            }

            int rowIdx = 1;
            int idx = 1;
            for (EmployeeFloorSummary s : summaries) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(idx++);
                row.createCell(1).setCellValue(Objects.toString(s.getEmployeeId(), ""));
                row.createCell(2).setCellValue(Objects.toString(s.getEmployeeName(), ""));
                row.createCell(3).setCellValue(Objects.toString(s.getDesignation(), ""));
            }

            for (int i = 0; i < headers.length; i++) sheet.autoSizeColumn(i);

            workbook.write(out);
            return out.toByteArray();
        }
    }
    // Employee report (reuse tower summary or simplified list)
    public byte[] generateEmployeeExcel(List<EmployeeFloorSummary> summaries,
                                        LocalDate reportDate,
                                        String location) throws IOException {
        if (summaries == null) summaries = List.of();

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Employee Report");

            // Header style
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            // Headers
            Row header = sheet.createRow(0);
            String[] headers = {"S.No", "Employee ID", "Name", "Designation"};
            for (int i = 0; i < headers.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // Data rows
            int rowIdx = 1;
            int sno = 1;
            for (EmployeeFloorSummary s : summaries) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(sno++);
                row.createCell(1).setCellValue(Objects.toString(s.getEmployeeId(), ""));
                row.createCell(2).setCellValue(Objects.toString(s.getEmployeeName(), ""));
                row.createCell(3).setCellValue(Objects.toString(s.getDesignation(), ""));
            }

            // Autosize columns
            for (int i = 0; i < headers.length; i++) sheet.autoSizeColumn(i);

            workbook.write(out);
            return out.toByteArray();
        }

    }
        /**
         * Generate Excel for Room Report (matches PDF columns and grouping).
         *
         * @param rows       list of RoomPunchSummary (page slice or full list)
         * @param reportDate report date
         * @param location   display location label
         * @return XLSX bytes
         * @throws IOException on write errors
         */

        public byte[] generateExcelForRoomReport(List< RoomPunchSummary > rows,
                LocalDate reportDate,
                String location) throws IOException {
            if (rows == null) rows = List.of();

            try (Workbook workbook = new XSSFWorkbook();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {

                Sheet sheet = workbook.createSheet("Room Report");

                // Styles
                CellStyle headerStyle = workbook.createCellStyle();
                Font headerFont = workbook.createFont();
                headerFont.setBold(true);
                headerStyle.setFont(headerFont);
                headerStyle.setAlignment(HorizontalAlignment.CENTER);
                headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);

                CellStyle boldCenter = workbook.createCellStyle();
                Font boldFont = workbook.createFont();
                boldFont.setBold(true);
                boldCenter.setFont(boldFont);
                boldCenter.setAlignment(HorizontalAlignment.CENTER);

                CellStyle normalCenter = workbook.createCellStyle();
                normalCenter.setAlignment(HorizontalAlignment.CENTER);

                CellStyle normalLeft = workbook.createCellStyle();
                normalLeft.setAlignment(HorizontalAlignment.LEFT);

                // Title row (optional)
                int rowIdx = 0;
                Row titleRow = sheet.createRow(rowIdx++);
                String title = String.format("Room Report - %s    Date: %s", (location == null ? "ALL" : location), reportDate == null ? "" : reportDate.toString());
                Cell titleCell = titleRow.createCell(0);
                titleCell.setCellValue(title);
                titleCell.setCellStyle(boldCenter);
                // merge title across columns
                sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 12));

                // Header row
                Row header = sheet.createRow(rowIdx++);
                String[] headers = new String[]{
                        "S.No", "Date", "Emp Code", "Name", "Designation", "Room No",
                        "In HH:mm", "Out HH:mm", "Total Hour", "Actual Punch", "All Punch", "Expected Punch", "Interval Minutes"
                };
                for (int i = 0; i < headers.length; i++) {
                    Cell c = header.createCell(i);
                    c.setCellValue(headers[i]);
                    c.setCellStyle(headerStyle);
                }

                // Group rows by employee (preserve insertion order)
                Map<String, List<RoomPunchSummary>> byEmp = new LinkedHashMap<>();
                for (RoomPunchSummary r : rows) {
                    String emp = r.getEmployeeNo() == null ? "UNKNOWN" : r.getEmployeeNo();
                    byEmp.computeIfAbsent(emp, k -> new ArrayList<>()).add(r);
                }

                // Helper to convert decimal H.MM to minutes (same logic as PDF)
                java.util.function.Function<Double, Long> decimalToMinutes = (dec) -> {
                    if (dec == null) return 0L;
                    double d = dec;
                    int h = (int) Math.floor(d);
                    int m = (int) Math.round((d - h) * 100);
                    if (m >= 60) { h += m / 60; m = m % 60; }
                    return (long) h * 60L + m;
                };

                long overallAllPunch = 0L;
                long overallActualPunch = 0L;
                long overallMinutes = 0L;

                int empCounter = 1;
                for (Map.Entry<String, List<RoomPunchSummary>> e : byEmp.entrySet()) {
                    String empNo = e.getKey();
                    List<RoomPunchSummary> empRows = e.getValue();
                    if (empRows == null || empRows.isEmpty()) continue;

                    // Employee header row
                    Row empHeader = sheet.createRow(rowIdx++);
                    Cell empCell = empHeader.createCell(0);
                    empCell.setCellValue(String.format("Employee %d: %s  —  %s  (%s)", empCounter++, empNo,
                            empRows.get(0).getName() == null ? "" : empRows.get(0).getName(),
                            empRows.get(0).getDesignation() == null ? "" : empRows.get(0).getDesignation()));
                    empCell.setCellStyle(boldCenter);
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(empHeader.getRowNum(), empHeader.getRowNum(), 0, 12));

                    // Per-room rows
                    int localSerial = 1;
                    for (RoomPunchSummary r : empRows) {
                        Row rr = sheet.createRow(rowIdx++);
                        rr.createCell(0).setCellValue(localSerial++);
                        rr.getCell(0).setCellStyle(normalCenter);

                        rr.createCell(1).setCellValue(r.getDate() == null ? "" : r.getDate());
                        rr.getCell(1).setCellStyle(normalCenter);

                        rr.createCell(2).setCellValue(r.getEmployeeNo() == null ? "" : r.getEmployeeNo());
                        rr.getCell(2).setCellStyle(normalCenter);

                        rr.createCell(3).setCellValue(r.getName() == null ? "" : r.getName());
                        rr.getCell(3).setCellStyle(normalLeft);

                        rr.createCell(4).setCellValue(r.getDesignation() == null ? "" : r.getDesignation());
                        rr.getCell(4).setCellStyle(normalLeft);

                        rr.createCell(5).setCellValue(r.getRoomNo() == null ? "" : r.getRoomNo());
                        rr.getCell(5).setCellStyle(normalCenter);

                        rr.createCell(6).setCellValue(r.getFirstPunchDevice() == null ? "" : r.getFirstPunchDevice().toString());
                        rr.getCell(6).setCellStyle(normalCenter);

                        rr.createCell(7).setCellValue(r.getLastPunchDevice() == null ? "" : r.getLastPunchDevice().toString());
                        rr.getCell(7).setCellStyle(normalCenter);

                        // TotalHour: keep as decimal H.MM (two decimals)
                        double th = r.getTotalHours();
                        rr.createCell(8).setCellValue(String.format(Locale.US, "%.2f", th));
                        rr.getCell(8).setCellStyle(normalCenter);

                        rr.createCell(9).setCellValue(r.getActualPunch());
                        rr.getCell(9).setCellStyle(normalCenter);

                       // rr.createCell(10).setCellValue(r.getAllPunch());
                        rr.getCell(10).setCellStyle(normalCenter);

                        rr.createCell(11).setCellValue(r.getExpectedPunch());
                        rr.getCell(11).setCellStyle(normalCenter);

                        rr.createCell(12).setCellValue(r.getIntervalMinutes());
                        rr.getCell(12).setCellStyle(normalCenter);

                        // accumulate overall totals
                     //   overallAllPunch += r.getAllPunch();
                        overallActualPunch += r.getActualPunch();
                        overallMinutes += decimalToMinutes.apply(r.getTotalHours());
                    }

                    // Employee totals
                  //  long empAll = empRows.stream().mapToLong(RoomPunchSummary::getAllPunch).sum();
                    long empActual = empRows.stream().mapToLong(RoomPunchSummary::getActualPunch).sum();
                    long empMinutes = empRows.stream()
                            .mapToLong(rr -> decimalToMinutes.apply(rr.getTotalHours()))
                            .sum();
                    long empExpected = empRows.stream().mapToLong(rr -> rr.getExpectedPunch()).filter(v -> v > 0).findFirst().orElse(0L);
                    long empInterval = empRows.get(0).getIntervalMinutes();

                    Row empTotalRow = sheet.createRow(rowIdx++);
                    Cell labelCell = empTotalRow.createCell(0);
                    labelCell.setCellValue("Employee Total");
                    labelCell.setCellStyle(boldCenter);
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(empTotalRow.getRowNum(), empTotalRow.getRowNum(), 0, 6));

                    Cell totalHourCell = empTotalRow.createCell(7);
                    totalHourCell.setCellValue(String.format(Locale.US, "%d.%02d", empMinutes / 60, empMinutes % 60));
                    totalHourCell.setCellStyle(boldCenter);

                    Cell actualCell = empTotalRow.createCell(8);
                    actualCell.setCellValue(empActual);
                    actualCell.setCellStyle(boldCenter);

                    Cell allCell = empTotalRow.createCell(9);
                  //  allCell.setCellValue(empAll);
                    allCell.setCellStyle(boldCenter);

                    Cell expectedCell = empTotalRow.createCell(10);
                    if (empExpected > 0) {
                        expectedCell.setCellValue(empExpected);
                    } else {
                        expectedCell.setCellValue(""); // or expectedCell.setBlank(); for POI 4.1+ use expectedCell.setBlank();
                    }
                    expectedCell.setCellStyle(boldCenter);

                    Cell intervalCell = empTotalRow.createCell(11);
                    intervalCell.setCellValue(empInterval);
                    intervalCell.setCellStyle(boldCenter);
                }

                // REPORT TOTAL row
                if (!rows.isEmpty()) {
                    Row reportTotal = sheet.createRow(rowIdx++);
                    Cell rptLabel = reportTotal.createCell(0);
                    rptLabel.setCellValue("REPORT TOTAL");
                    rptLabel.setCellStyle(boldCenter);
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(reportTotal.getRowNum(), reportTotal.getRowNum(), 0, 6));

                    Cell rptTotalHour = reportTotal.createCell(7);
                    rptTotalHour.setCellValue(String.format(Locale.US, "%d.%02d", overallMinutes / 60, overallMinutes % 60));
                    rptTotalHour.setCellStyle(boldCenter);

                    Cell rptActual = reportTotal.createCell(8);
                    rptActual.setCellValue(overallActualPunch);
                    rptActual.setCellStyle(boldCenter);

                    Cell rptAll = reportTotal.createCell(9);
                    rptAll.setCellValue(overallAllPunch);
                    rptAll.setCellStyle(boldCenter);
                }

                // Optional: EXPECTED (sum) row if present in input (roomNo starts with EXPECTED)
                RoomPunchSummary expectedRow = rows.stream()
                        .filter(r -> r.getRoomNo() != null && r.getRoomNo().toUpperCase().startsWith("EXPECTED"))
                        .findFirst().orElse(null);
                if (expectedRow != null) {
                    Row expRow = sheet.createRow(rowIdx++);
                    Cell expLabel = expRow.createCell(0);
                    expLabel.setCellValue("EXPECTED (employee) - sample");
                    expLabel.setCellStyle(normalLeft);
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(expRow.getRowNum(), expRow.getRowNum(), 0, 6));

                    Cell expAll = expRow.createCell(9);
                 //   expAll.setCellValue(expectedRow.getAllPunch());
                    expAll.setCellStyle(normalCenter);

                    Cell expInterval = expRow.createCell(11);
                    expInterval.setCellValue(expectedRow.getIntervalMinutes());
                    expInterval.setCellStyle(normalCenter);
                }

                // Autosize columns (limit to first 13)
                for (int i = 0; i < headers.length; i++) {
                    sheet.autoSizeColumn(i);
                    // set a max width to avoid extremely wide columns
                    int width = sheet.getColumnWidth(i);
                    if (width > 10000) sheet.setColumnWidth(i, 10000);
                }

                workbook.write(out);
                return out.toByteArray();
            }
        }

// stafffoodreportexls  download  formate

    public byte[] generateStaffFoodReportXlsx(List<StaffFoodRow> rows, LocalDate date, String location) throws IOException {
        if (rows == null) rows = List.of();

        final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Staff Food Report");
            int rowIdx = 0;

            // Title (merged)
            Row titleRow = sheet.createRow(rowIdx++);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue("Staff Food Report");
            CellStyle titleStyle = workbook.createCellStyle();
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short)14);
            titleStyle.setFont(titleFont);
            titleCell.setCellStyle(titleStyle);
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0,0,0,8));

            // Header text (location + date)
            Row headerRow = sheet.createRow(rowIdx++);
            Cell headerCell = headerRow.createCell(0);
            String headerText = "Location: " + (location == null ? "ALL" : location.toUpperCase())
                    + "    Date: " + (date == null ? "" : date.format(DATE_FMT));
            headerCell.setCellValue(headerText);
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setFontHeightInPoints((short)10);
            headerStyle.setFont(headerFont);
            headerCell.setCellStyle(headerStyle);
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(1,1,0,8));

            rowIdx++; // blank row

            // Column headers
            String[] headers = new String[]{
                    "S.No", "Emp Code", "Name", "Location", "Designation", "Place Type", "Breakfast", "Lunch", "Dinner"
            };
            Row colHeader = sheet.createRow(rowIdx++);
            CellStyle colHeaderStyle = workbook.createCellStyle();
            Font colHeaderFont = workbook.createFont();
            colHeaderFont.setBold(true);
            colHeaderStyle.setFont(colHeaderFont);
            colHeaderStyle.setAlignment(HorizontalAlignment.CENTER);
            colHeaderStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            colHeaderStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            colHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            for (int i = 0; i < headers.length; i++) {
                Cell c = colHeader.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(colHeaderStyle);
                sheet.setColumnWidth(i, (int)(15 * 256));
            }

            // Data styles
            CellStyle dataCenter = workbook.createCellStyle();
            dataCenter.setAlignment(HorizontalAlignment.CENTER);
            CellStyle dataLeft = workbook.createCellStyle();
            dataLeft.setAlignment(HorizontalAlignment.LEFT);

            // Data rows
            int sno = 1;
            for (StaffFoodRow r : rows) {
                Row dr = sheet.createRow(rowIdx++);
                int c = 0;

                Cell cell = dr.createCell(c++);
                cell.setCellValue(Optional.ofNullable(r.getsNo()).map(Object::toString).orElse(String.valueOf(sno++)));
                cell.setCellStyle(dataCenter);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getEmployeeNo() == null ? "" : r.getEmployeeNo());
                cell.setCellStyle(dataCenter);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getName() == null ? "" : r.getName());
                cell.setCellStyle(dataLeft);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getLocation() == null ? "" : r.getLocation());
                cell.setCellStyle(dataLeft);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getDesignation() == null ? "" : r.getDesignation());
                cell.setCellStyle(dataLeft);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getPlaceType() == null ? "" : r.getPlaceType());
                cell.setCellStyle(dataCenter);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getBreakfast() == null ? "N" : r.getBreakfast());
                cell.setCellStyle(dataCenter);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getLunch() == null ? "N" : r.getLunch());
                cell.setCellStyle(dataCenter);

                cell = dr.createCell(c++);
                cell.setCellValue(r.getDinner() == null ? "N" : r.getDinner());
                cell.setCellStyle(dataCenter);
            }

            // --- compute per-location and overall counts ---
            Map<String, LocationCounts> locationCounts = new LinkedHashMap<>();
            long overallBreakfast = 0L, overallLunch = 0L, overallDinner = 0L, overallTotal = 0L;

            for (StaffFoodRow r : rows) {
                String loc = r.getLocation() == null ? "Unknown" : r.getLocation().trim();
                LocationCounts lc = locationCounts.computeIfAbsent(loc, k -> new LocationCounts());
                if ("Y".equalsIgnoreCase(r.getBreakfast())) { lc.breakfast++; overallBreakfast++; }
                if ("Y".equalsIgnoreCase(r.getLunch()))     { lc.lunch++;     overallLunch++; }
                if ("Y".equalsIgnoreCase(r.getDinner()))    { lc.dinner++;    overallDinner++; }
                lc.total++; overallTotal++;
            }

            rowIdx++; // blank row before summary

            // Location summary header
            Row locHeaderRow = sheet.createRow(rowIdx++);
            String[] locHeaders = new String[]{"Location", "Breakfast", "Lunch", "Dinner", "Total"};
            for (int i = 0; i < locHeaders.length; i++) {
                Cell c = locHeaderRow.createCell(i);
                c.setCellValue(locHeaders[i]);
                c.setCellStyle(colHeaderStyle);
                sheet.setColumnWidth(i, (int)(18 * 256));
            }

            // Location summary rows
            for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
                Row lr = sheet.createRow(rowIdx++);
                int c = 0;
                Cell cell = lr.createCell(c++);
                cell.setCellValue(e.getKey());
                cell.setCellStyle(dataLeft);

                cell = lr.createCell(c++);
                cell.setCellValue(e.getValue().breakfast);
                cell.setCellStyle(dataCenter);

                cell = lr.createCell(c++);
                cell.setCellValue(e.getValue().lunch);
                cell.setCellStyle(dataCenter);

                cell = lr.createCell(c++);
                cell.setCellValue(e.getValue().dinner);
                cell.setCellStyle(dataCenter);

                cell = lr.createCell(c++);
                cell.setCellValue(e.getValue().total);
                cell.setCellStyle(dataCenter);
            }

            // Totals row
            Row totalsRow = sheet.createRow(rowIdx++);
            Cell totalsLabel = totalsRow.createCell(0);
            totalsLabel.setCellValue("Total Count");
            totalsLabel.setCellStyle(colHeaderStyle);

            Cell tb = totalsRow.createCell(1);
            tb.setCellValue(overallBreakfast);
            tb.setCellStyle(colHeaderStyle);

            Cell tl = totalsRow.createCell(2);
            tl.setCellValue(overallLunch);
            tl.setCellStyle(colHeaderStyle);

            Cell td = totalsRow.createCell(3);
            td.setCellValue(overallDinner);
            td.setCellStyle(colHeaderStyle);

            Cell tt = totalsRow.createCell(4);
            tt.setCellValue(overallTotal);
            tt.setCellStyle(colHeaderStyle);

            rowIdx++; // blank row

            // Location conclusions
            Row conclTitle = sheet.createRow(rowIdx++);
            Cell conclTitleCell = conclTitle.createCell(0);
            conclTitleCell.setCellValue("Location Conclusions");
            conclTitleCell.setCellStyle(headerStyle);

            for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
                Row lr = sheet.createRow(rowIdx++);
                Cell c0 = lr.createCell(0);
                LocationCounts lc = e.getValue();
                String line = String.format("%s: Breakfast %d, Lunch %d, Dinner %d — Total %d",
                        e.getKey(), lc.breakfast, lc.lunch, lc.dinner, lc.total);
                c0.setCellValue(line);
                c0.setCellStyle(dataLeft);
                sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(lr.getRowNum(), lr.getRowNum(), 0, 6));
            }

            rowIdx++; // blank row

            // Legend
            Row legendTitle = sheet.createRow(rowIdx++);
            Cell legendTitleCell = legendTitle.createCell(0);
            legendTitleCell.setCellValue("Legend");
            legendTitleCell.setCellStyle(titleStyle);

            Row legendRow = sheet.createRow(rowIdx++);
            Cell legendCell = legendRow.createCell(0);
            String legendText = "Breakfast: 06:00–10:00\nLunch: 12:00–15:00\nDinner: 19:00–22:00\nNote: Report shows Y/N if employee had at least one swipe in the meal window at a Dining place.";
            legendCell.setCellValue(legendText);
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(legendRow.getRowNum(), legendRow.getRowNum()+3, 0, 6));

            // Autosize a few important columns
            for (int i = 0; i < Math.min(headers.length, 6); i++) sheet.autoSizeColumn(i);

            workbook.write(out);
            return out.toByteArray();
        }


    }

}
















































/*
    // Timing report
    public byte[] generateTimingExcel(List<Map<String,Object>> timingData,
                                      LocalDate reportDate,
                                      String location) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Timing Report");

        Row header = sheet.createRow(0);
        String[] headers = {"Interval","Employee ID","Name","Tower","Location"};
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }

        int rowIdx = 1;
        for (Map<String,Object> rowData : timingData) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(rowData.getOrDefault("interval","").toString());
            row.createCell(1).setCellValue(rowData.getOrDefault("employeeId","").toString());
            row.createCell(2).setCellValue(rowData.getOrDefault("employeeName","").toString());
            row.createCell(3).setCellValue(rowData.getOrDefault("tower","").toString());
            row.createCell(4).setCellValue(location);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }

    // Non-punching report
    public byte[] generateNonPunchingExcel(List<EmployeeFloorSummary> summaries,
                                           LocalDate reportDate,
                                           String location) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("NonPunching Report");

        Row header = sheet.createRow(0);
        String[] headers = {"Employee ID","Name","Designation"};
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }

        int rowIdx = 1;
        for (EmployeeFloorSummary s : summaries) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(s.getEmployeeId());
            row.createCell(1).setCellValue(s.getEmployeeName());
            row.createCell(2).setCellValue(s.getDesignation());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }

    // Offline report
    public byte[] generateOfflineExcel(List<OfflineDevice> devices,
                                       LocalDate reportDate,
                                       String location) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Offline Report");

        Row header = sheet.createRow(0);
        String[] headers = {"S.No","Room/Device","Floor","Location"};
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }

        int rowIdx = 1;
        for (OfflineDevice d : devices) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(d.getSNo());
            row.createCell(1).setCellValue(d.getRoomNumber());
            row.createCell(2).setCellValue(d.getFloorNumber());
            row.createCell(3).setCellValue(d.getLocation());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }
*/





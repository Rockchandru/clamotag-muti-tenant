package com.tamsen.rfidreport.service;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class RfidEmployeeExcelGenerator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");
    private static final int HEADER_ROW = 4;

    private static final String[] SUMMARY_HEADERS =
            {"S.No", "Location", "Tower", "Rooms Visited", "Total Swipes", "Punch (In/Out)", "First Punch", "Last Punch"};
    private static final String[] DETAIL_HEADERS =
            {"S.No", "Date", "Time", "Location", "Tower", "Floor", "Room No", "Place Type"};

    private static class Styles {
        CellStyle title, sub, note, head, bodyL, bodyC, totalL, totalC;
    }

    public byte[] generate(RfidEmployeeReportService.Result r) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = styles(wb);
            boolean singleDay = r.from.equals(r.to);

            // ================= Sheet 1: Location Summary =================
            Sheet s1 = wb.createSheet("Location Summary");
            int last1 = SUMMARY_HEADERS.length - 1;
            titleBlock(s1, st, r, last1, "Location-wise punch summary");
            header(s1, st, SUMMARY_HEADERS);

            int rowIdx = HEADER_ROW + 1;
            int sNo = 1;
            for (RfidEmployeeReportService.LocationSummary ls : r.summaries) {
                Row row = s1.createRow(rowIdx++);
                num(row, 0, sNo++, st.bodyC);
                str(row, 1, ls.location, st.bodyC);
                str(row, 2, ls.towers, st.bodyC);
                str(row, 3, ls.rooms, st.bodyL);
                num(row, 4, ls.swipes, st.bodyC);
                num(row, 5, ls.punches, st.bodyC);
                str(row, 6, fmt(ls.first, singleDay), st.bodyC);
                str(row, 7, fmt(ls.last, singleDay), st.bodyC);
                row.setHeightInPoints(Math.max(18f, (lines(ls.rooms)) * 15f));
            }
            Row total = s1.createRow(rowIdx++);
            str(total, 0, "", st.totalC);
            str(total, 1, "TOTAL", st.totalC);
            str(total, 2, "", st.totalC);
            str(total, 3, r.summaries.size() + " location(s)", st.totalL);
            num(total, 4, r.totalSwipes, st.totalC);
            num(total, 5, r.totalPunches, st.totalC);
            str(total, 6, "", st.totalC);
            str(total, 7, "", st.totalC);

            for (int i = 0; i < SUMMARY_HEADERS.length; i++) {
                if (i == 3) continue;
                s1.autoSizeColumn(i);
                s1.setColumnWidth(i, Math.min(s1.getColumnWidth(i) + 1024, 60 * 256));
            }
            s1.setColumnWidth(3, 40 * 256);
            s1.createFreezePane(0, HEADER_ROW + 1);
            landscape(s1);

            // ================= Sheet 2: Punch Details =================
            Sheet s2 = wb.createSheet("Punch Details");
            int last2 = DETAIL_HEADERS.length - 1;
            titleBlock(s2, st, r, last2, "All swipes (location-wise)");
            header(s2, st, DETAIL_HEADERS);

            int idx = HEADER_ROW + 1;
            int n = 1;
            for (RfidEmployeeReportService.Swipe s : r.swipes) {
                Row row = s2.createRow(idx++);
                num(row, 0, n++, st.bodyC);
                str(row, 1, s.date.format(DATE_FMT), st.bodyC);
                str(row, 2, s.time.format(TIME_FMT), st.bodyC);
                str(row, 3, s.location, st.bodyC);
                str(row, 4, s.tower, st.bodyC);
                str(row, 5, s.floor, st.bodyC);
                str(row, 6, s.room, st.bodyC);
                str(row, 7, s.placeType, st.bodyC);
            }
            for (int i = 0; i < DETAIL_HEADERS.length; i++) {
                s2.autoSizeColumn(i);
                s2.setColumnWidth(i, Math.min(s2.getColumnWidth(i) + 1024, 40 * 256));
            }
            s2.createFreezePane(0, HEADER_ROW + 1);
            if (!r.swipes.isEmpty()) {
                s2.setAutoFilter(new CellRangeAddress(HEADER_ROW, idx - 1, 0, last2));
            }
            landscape(s2);

            wb.write(out);
            return out.toByteArray();
        }
    }

    // ---------- helpers ----------
    private void titleBlock(Sheet sheet, Styles st, RfidEmployeeReportService.Result r, int lastCol, String legend) {
        String who = (r.name == null || r.name.isBlank() ? "-" : r.name) + " (" + r.employeeNo + ")"
                + (r.designation == null || r.designation.isBlank() ? "" : " -- " + r.designation);
        String date = r.from.equals(r.to)
                ? "Date: " + r.from.format(DATE_FMT)
                : "Date: " + r.from.format(DATE_FMT) + " to " + r.to.format(DATE_FMT);

        text(sheet, 0, "RFID Employee Report", st.title, lastCol);
        text(sheet, 1, "Employee: " + who, st.sub, lastCol);
        text(sheet, 2, date + "   |   Locations: " + r.summaries.size()
                + "   |   Total swipes: " + r.totalSwipes + "   |   Punch (In/Out): " + r.totalPunches, st.sub, lastCol);
        text(sheet, 3, legend, st.note, lastCol);
    }

    private void header(Sheet sheet, Styles st, String[] headers) {
        Row hr = sheet.createRow(HEADER_ROW);
        hr.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hr.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(st.head);
        }
    }

    private Styles styles(Workbook wb) {
        Styles st = new Styles();

        Font titleFont = wb.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 16);
        titleFont.setColor(IndexedColors.DARK_BLUE.getIndex());
        Font bold = wb.createFont();
        bold.setBold(true);
        Font headFont = wb.createFont();
        headFont.setBold(true);
        headFont.setColor(IndexedColors.WHITE.getIndex());

        st.title = wb.createCellStyle();
        st.title.setFont(titleFont);
        st.title.setAlignment(HorizontalAlignment.CENTER);

        st.sub = wb.createCellStyle();
        st.sub.setFont(bold);
        st.sub.setAlignment(HorizontalAlignment.CENTER);

        st.note = wb.createCellStyle();
        st.note.setAlignment(HorizontalAlignment.CENTER);

        st.head = cell(wb, headFont, IndexedColors.DARK_BLUE, HorizontalAlignment.CENTER);
        st.head.setWrapText(true);

        st.bodyL = cell(wb, null, null, HorizontalAlignment.LEFT);
        st.bodyL.setWrapText(true);
        st.bodyC = cell(wb, null, null, HorizontalAlignment.CENTER);

        st.totalL = cell(wb, bold, IndexedColors.GREY_25_PERCENT, HorizontalAlignment.LEFT);
        st.totalC = cell(wb, bold, IndexedColors.GREY_25_PERCENT, HorizontalAlignment.CENTER);
        return st;
    }

    private CellStyle cell(Workbook wb, Font font, IndexedColors fill, HorizontalAlignment align) {
        CellStyle s = wb.createCellStyle();
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
        s.setAlignment(align);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        if (font != null) s.setFont(font);
        if (fill != null) {
            s.setFillForegroundColor(fill.getIndex());
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return s;
    }

    private void landscape(Sheet sheet) {
        sheet.getPrintSetup().setLandscape(true);
        sheet.setFitToPage(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
    }

    private String fmt(LocalDateTime t, boolean singleDay) {
        if (t == null) return "";
        return singleDay ? t.format(TIME_FMT) : t.format(DT_FMT);
    }

    private int lines(String s) {
        int n = 1;
        if (s != null) for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\n') n++;
        return n;
    }

    private void text(Sheet sheet, int rowIdx, String value, CellStyle style, int lastCol) {
        Row r = sheet.createRow(rowIdx);
        Cell c = r.createCell(0);
        c.setCellValue(value);
        c.setCellStyle(style);
        sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, lastCol));
    }

    private void str(Row r, int col, String v, CellStyle st) {
        Cell c = r.createCell(col);
        c.setCellValue(v == null ? "" : v);
        c.setCellStyle(st);
    }

    private void num(Row r, int col, long v, CellStyle st) {
        Cell c = r.createCell(col);
        c.setCellValue(v);
        c.setCellStyle(st);
    }
}
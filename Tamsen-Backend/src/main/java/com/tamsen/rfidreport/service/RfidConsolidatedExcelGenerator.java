package com.tamsen.rfidreport.service;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class RfidConsolidatedExcelGenerator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] HEADERS =
            {"S.No", "Facility", "Emp No", "Name", "Dept", "Room No", "Expected punch", "Total punch"};
    private static final int HEADER_ROW = 4;
    private static final int ROOM_COL = 5;

    public byte[] generate(List<com.tamsen.rfidreport.dto.RfidConsolidatedRow> rows,
                           LocalDate start, LocalDate end) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("RFID Consolidated");
            int last = HEADERS.length - 1;

            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 16);
            titleFont.setColor(IndexedColors.DARK_BLUE.getIndex());

            Font boldFont = wb.createFont();
            boldFont.setBold(true);

            Font headFont = wb.createFont();
            headFont.setBold(true);
            headFont.setColor(IndexedColors.WHITE.getIndex());

            Font zeroFont = wb.createFont();
            zeroFont.setBold(true);
            zeroFont.setColor(IndexedColors.WHITE.getIndex());

            Font lowFont = wb.createFont();
            lowFont.setBold(true);
            lowFont.setColor(IndexedColors.DARK_RED.getIndex());

            CellStyle title = wb.createCellStyle();
            title.setFont(titleFont);
            title.setAlignment(HorizontalAlignment.CENTER);

            CellStyle sub = wb.createCellStyle();
            sub.setFont(boldFont);
            sub.setAlignment(HorizontalAlignment.CENTER);

            CellStyle note = wb.createCellStyle();
            note.setAlignment(HorizontalAlignment.CENTER);

            CellStyle head = cell(wb, headFont, IndexedColors.DARK_BLUE, HorizontalAlignment.CENTER);
            head.setWrapText(true);

            CellStyle normalL = cell(wb, null, null, HorizontalAlignment.LEFT);
            CellStyle normalC = cell(wb, null, null, HorizontalAlignment.CENTER);
            CellStyle lowL = cell(wb, lowFont, IndexedColors.ROSE, HorizontalAlignment.LEFT);
            CellStyle lowC = cell(wb, lowFont, IndexedColors.ROSE, HorizontalAlignment.CENTER);
            CellStyle zeroL = cell(wb, zeroFont, IndexedColors.RED, HorizontalAlignment.LEFT);
            CellStyle zeroC = cell(wb, zeroFont, IndexedColors.RED, HorizontalAlignment.CENTER);

            // Room No cell: பல வரிகள் தெரிய wrap
            normalL.setWrapText(true);
            lowL.setWrapText(true);
            zeroL.setWrapText(true);

            long zero = rows.stream().filter(r -> r.getTotalPunch() == 0).count();
            long low = rows.stream().filter(r -> r.getTotalPunch() > 0
                    && r.getTotalPunch() < r.getExpectedPunch()).count();

            text(sheet, 0, "RFID Management Consolidated Report", title, last);
            text(sheet, 1, start.equals(end)
                    ? "Date: " + start.format(DATE_FMT)
                    : "Date: " + start.format(DATE_FMT) + " to " + end.format(DATE_FMT), sub, last);
            text(sheet, 2, "Total employees: " + rows.size()
                    + "   |   Below expected: " + (low + zero)
                    + "   |   Zero punch: " + zero, sub, last);
            text(sheet, 3, "Legend: light red = total punch below expected, strong red = zero punch "
                    + "(sorted lowest total punch first)", note, last);

            Row hr = sheet.createRow(HEADER_ROW);
            hr.setHeightInPoints(24);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell c = hr.createCell(i);
                c.setCellValue(HEADERS[i]);
                c.setCellStyle(head);
            }

            int rowIdx = HEADER_ROW + 1;
            for (com.tamsen.rfidreport.dto.RfidConsolidatedRow d : rows) {
                Row r = sheet.createRow(rowIdx++);
                boolean isZero = d.getTotalPunch() == 0;
                boolean isLow = d.getTotalPunch() < d.getExpectedPunch();
                CellStyle left = isZero ? zeroL : (isLow ? lowL : normalL);
                CellStyle center = isZero ? zeroC : (isLow ? lowC : normalC);

                String room = d.getRoomNo() == null ? "-" : d.getRoomNo();

                num(r, 0, d.getsNo(), center);
                str(r, 1, d.getFacility(), center);
                str(r, 2, d.getEmployeeNo(), center);
                str(r, 3, d.getName(), left);
                str(r, 4, d.getDept(), left);
                str(r, ROOM_COL, room, left);
                num(r, 6, d.getExpectedPunch(), center);
                num(r, 7, d.getTotalPunch(), center);

                // room வரிகளுக்கு ஏற்ப row உயரம்
                int lines = 1;
                for (int i = 0; i < room.length(); i++) if (room.charAt(i) == '\n') lines++;
                r.setHeightInPoints(Math.max(18f, lines * 15f));
            }

            for (int i = 0; i < HEADERS.length; i++) {
                if (i == ROOM_COL) continue;
                sheet.autoSizeColumn(i);
                sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 1024, 255 * 256));
            }
            sheet.setColumnWidth(ROOM_COL, 40 * 256);   // 5 rooms per line-க்கு போதும்

            sheet.createFreezePane(0, HEADER_ROW + 1);
            if (!rows.isEmpty()) {
                sheet.setAutoFilter(new CellRangeAddress(HEADER_ROW, rowIdx - 1, 0, last));
            }
            sheet.getPrintSetup().setLandscape(true);
            sheet.setFitToPage(true);
            sheet.getPrintSetup().setFitWidth((short) 1);
            sheet.getPrintSetup().setFitHeight((short) 0);

            wb.write(out);
            return out.toByteArray();
        }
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
package com.tamsen.rfidreport.service;

import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.tamsen.rfidreport.service.ReportTabularExportService.Format.*;
import static org.junit.jupiter.api.Assertions.*;

class ReportTabularExportServiceTest {
    private final ReportTabularExportService exporter = new ReportTabularExportService("");
    private final List<String> headers = List.of("Location", "Room Number", "Last Punch (IST)");
    private final List<List<String>> rows = List.of(
            List.of("Site A", "001 (Tower: NORTH)", "2025-01-14 09:00:00"),
            List.of("Site B", "002 (Tower: Unknown)", "Unknown"));

    @Test
    void csvEscapesQuotesAndProtectsSpreadsheetFormulaCells() {
        byte[] file = exporter.render(CSV, "Offline", "Period", headers,
                List.of(List.of("Site, \"West\"", "  =1+1", "Unknown")));
        String csv = new String(file, StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF\"Location\",\"Room Number\",\"Last Punch (IST)\"\r\n"));
        assertTrue(csv.contains("\"Site, \"\"West\"\"\",\"'  =1+1\",\"Unknown\"\r\n"));
        assertEquals("\"001\"", ReportTabularExportService.csvCell("001"));
        assertEquals("\"'@SUM(1,2)\"", ReportTabularExportService.csvCell("@SUM(1,2)"));
        assertEquals("\"'\t=1+1\"", ReportTabularExportService.csvCell("\t=1+1"));
    }

    @Test
    void excelKeepsExactTextAndDoesNotCreateFormulas() throws Exception {
        byte[] file = exporter.render(XLSX, "Offline", "Period", headers,
                List.of(List.of("=1+1", "001", "2025-01-14 09:00:00")));
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            var sheet = workbook.getSheetAt(0);
            assertEquals("Room Number", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals(CellType.STRING, sheet.getRow(1).getCell(0).getCellType());
            assertEquals("=1+1", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("001", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("2025-01-14 09:00:00", sheet.getRow(1).getCell(2).getStringCellValue());
        }
    }

    @Test
    void pdfContainsLastPunchAndRoomIdentity() throws Exception {
        byte[] file = exporter.render(PDF, "Offline Room Report", "Period (IST)", headers, rows);
        PdfReader reader = new PdfReader(file);
        try {
            String text = PdfTextExtractor.getTextFromPage(reader, 1);
            assertTrue(text.contains("Offline Room Report"));
            assertTrue(text.contains("001 (Tower: NORTH)"));
            assertTrue(text.contains("2025-01-14 09:00:00"));
            assertTrue(text.contains("Unknown"));
        } finally {
            reader.close();
        }
    }

    @Test
    void wideReportsUseLandscapeA3() throws Exception {
        var wide = java.util.Collections.nCopies(12, "Column");
        PdfReader reader = new PdfReader(exporter.render(PDF, "Designation", "Period", wide, List.of(wide)));
        try {
            var page = reader.getPageSizeWithRotation(1);
            assertTrue(page.getWidth() > 1100);
            assertTrue(page.getWidth() > page.getHeight());
        } finally { reader.close(); }
    }

    @Test
    void unsupportedFormatRejected() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(CustomMessageException.class,
                () -> ReportTabularExportService.Format.parse("doc")).getStatus());
        assertEquals(XLSX, ReportTabularExportService.Format.parse("Excel"));
    }

    @Test
    void pdfDoesNotSilentlyDropUnsupportedGlyphs() {
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, assertThrows(CustomMessageException.class,
                () -> exporter.render(PDF, "Offline", "Period", headers,
                        List.of(List.of("\u0BA4", "001", "Unknown")))).getStatus());
    }
}

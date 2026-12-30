package com.tamsen.rfidreport.service;

import com.itextpdf.text.Document;
import com.itextpdf.text.DocumentException;
import com.itextpdf.text.Font;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.BaseFont;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import com.tamsen.rfidreport.exception.CustomMessageException;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Bounded, report-only tabular file rendering. No database or mail access.
 * Values are text by design here: identifiers and timestamps retain their display form.
 */
@Service
public class ReportTabularExportService {
    public static final int MAX_ROWS = 5000;

    public enum Format {
        PDF("pdf", "application/pdf"),
        XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        CSV("csv", "text/csv;charset=UTF-8");

        private final String extension;
        private final String contentType;
        Format(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }
        public String extension() { return extension; }
        public String contentType() { return contentType; }

        public static Format parse(String raw) {
            String value = raw == null ? "pdf" : raw.trim().toLowerCase(Locale.ROOT);
            return switch (value) {
                case "pdf" -> PDF;
                case "xlsx", "excel" -> XLSX;
                case "csv" -> CSV;
                default -> throw new CustomMessageException(HttpStatus.BAD_REQUEST,
                        "REPORT-EXPORT-400", "Choose PDF, Excel or CSV.");
            };
        }
    }

    // Optional trusted deployment font; never supplied by a report request.
    private final String pdfFontPath;
    public ReportTabularExportService(@Value("${report.export.pdf-font-path:}") String pdfFontPath) {
        this.pdfFontPath = pdfFontPath;
    }

    public byte[] render(Format format, String title, String context,
                         List<String> headers, List<List<String>> rows) {
        if (headers.isEmpty() || rows.size() > MAX_ROWS
                || rows.stream().anyMatch(row -> row.size() != headers.size())) {
            throw new CustomMessageException(HttpStatus.BAD_REQUEST, "REPORT-EXPORT-400",
                    "Invalid report export table.");
        }
        try {
            return switch (format) {
                case CSV -> csv(headers, rows);
                case XLSX -> xlsx(headers, rows);
                case PDF -> pdf(title, context, headers, rows);
            };
        } catch (IOException | DocumentException ex) {
            // Avoid reporting file paths or raw values to a client.
            throw new CustomMessageException(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT-EXPORT-500",
                    "Unable to generate the report file.");
        }
    }

    static String csvCell(String raw) {
        String value = raw == null ? "" : raw;
        // Spreadsheet formula protection, including whitespace before formula characters.
        String stripped = value.stripLeading();
        if ((!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0)
                || (!value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0)) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static byte[] csv(List<String> headers, List<List<String>> rows) {
        StringBuilder output = new StringBuilder("\uFEFF");
        appendCsvRow(output, headers);
        rows.forEach(row -> appendCsvRow(output, row));
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendCsvRow(StringBuilder output, List<String> row) {
        for (int i = 0; i < row.size(); i++) {
            if (i > 0) output.append(',');
            output.append(csvCell(row.get(i)));
        }
        output.append("\r\n");
    }

    private static byte[] xlsx(List<String> headers, List<List<String>> rows) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            workbook.setCompressTempFiles(true);
            try {
                var sheet = workbook.createSheet("Report");
                sheet.createFreezePane(0, 1);
                var font = workbook.createFont();
                font.setBold(true);
                CellStyle headerStyle = workbook.createCellStyle();
                headerStyle.setFont(font);
                Row header = sheet.createRow(0);
                for (int i = 0; i < headers.size(); i++) {
                    var cell = header.createCell(i);
                    cell.setCellValue(headers.get(i));
                    cell.setCellStyle(headerStyle);
                    sheet.setColumnWidth(i, 30 * 256);
                }
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r + 1);
                    for (int c = 0; c < headers.size(); c++) {
                        String value = rows.get(r).get(c);
                        // setCellValue(String), not setCellFormula; keeps leading zero IDs.
                        row.createCell(c).setCellValue(value == null ? "" : value);
                    }
                }
                workbook.write(output);
                return output.toByteArray();
            } finally {
                workbook.dispose();
            }
        }
    }

    private byte[] pdf(String title, String context, List<String> headers, List<List<String>> rows)
            throws IOException, DocumentException {
        BaseFont base = pdfFontPath == null || pdfFontPath.isBlank()
                ? BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED)
                : BaseFont.createFont(pdfFontPath, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        // Never silently lose non-Latin labels; an operator may provide an appropriate font.
        checkGlyphs(base, title);
        checkGlyphs(base, context);
        for (String value : headers) checkGlyphs(base, value);
        for (List<String> row : rows) for (String value : row) checkGlyphs(base, value);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(headers.size() > 8 ? PageSize.A3.rotate() : PageSize.A4.rotate(), 35, 35, 32, 32);
        try {
            PdfWriter.getInstance(document, output);
            document.open();
            Font heading = new Font(base, 16, Font.BOLD);
            Font body = new Font(base, 10);
            Font header = new Font(base, 10, Font.BOLD);
            document.add(new Paragraph(title, heading));
            document.add(new Paragraph(context, body));
            PdfPTable table = new PdfPTable(headers.size());
            table.setWidthPercentage(100);
            table.setSpacingBefore(12);
            for (String label : headers) {
                PdfPCell cell = new PdfPCell(new Phrase(label, header));
                cell.setPadding(7);
                cell.setBackgroundColor(com.itextpdf.text.BaseColor.LIGHT_GRAY);
                table.addCell(cell);
            }
            table.setHeaderRows(1);
            if (rows.isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("No matching records", body));
                empty.setColspan(headers.size());
                empty.setPadding(7);
                table.addCell(empty);
            } else {
                for (List<String> row : rows) for (String value : row) {
                    PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, body));
                    cell.setPadding(6);
                    table.addCell(cell);
                }
            }
            document.add(table);
        } finally {
            document.close();
        }
        return output.toByteArray();
    }

    private static void checkGlyphs(BaseFont font, String value) {
        if (value != null && value.codePoints().anyMatch(cp -> cp != '\r' && cp != '\n' && cp != '\t'
                && !font.charExists(cp))) {
            throw new CustomMessageException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT-EXPORT-422",
                    "PDF font cannot display one or more report labels. Use Excel/CSV or configure a suitable PDF font.");
        }
    }
}

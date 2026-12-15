package com.tamsen.rfidreport.service;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

import com.itextpdf.text.*;
import com.itextpdf.text.pdf.*;
import com.itextpdf.text.pdf.draw.LineSeparator;
import com.tamsen.rfidreport.dto.*;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.ByteArrayOutputStream;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class PdfReportGenerator {

    private static final Logger logger = LoggerFactory.getLogger(PdfReportGenerator.class);
    private static final int BASE_FONT_SIZE = 10;



    private static final DateTimeFormatter PDF_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");     // add for food report
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Kolkata");                         // add for food report


    // --- Place the nested class at class level (NOT inside a method) ---
    private static class LocationCounts {
        long breakfast = 0;
        long lunch = 0;
        long dinner = 0;
        long total = 0;
    }





    private static final float PAGE_MARGIN_LEFT = 18f;
    private static final float PAGE_MARGIN_RIGHT = 18f;
    private static final float PAGE_MARGIN_TOP = 60f;
    private static final float PAGE_MARGIN_BOTTOM = 30f;


    private static final BaseColor HEADER_BG_COLOR = new BaseColor(30, 115, 190); // blue accent
    private static final BaseColor HEADER_TEXT_COLOR = BaseColor.WHITE;


    // date dd/MM/yyyy, time H.mm (e.g., 6.30, 21.45)
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("H.mm");
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");


    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");   // new method call for room reprot


    private static final Font TITLE_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE + 2, Font.BOLD);
    private static final Font HEADER_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD);
    private static final Font DATA_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE);
    private static final Font TOTAL_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE + 2, Font.BOLD);
    private static final Font LEGEND_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD);




    // Tower mappings injected from properties (CSV lists)
    @Value("${report.towers.MVL}")
    public String mvlTowers;
    @Value("${report.towers.Coimbatore}")
    public String coimbatoreTowers;
    @Value("${report.towers.KKD}")
    public String KKDTowers;
    @Value("${report.towers.Pallavaram}")
    public String PallavaramTowers;
    @Value("${report.towers.NLK}")
    public String NLKTowers;
    @Value("${report.towers.Perungudi}")
    public String perungudiTowers;
    @Value("${report.towers.ARM}")
    public String ARMTowers;
    @Value("${report.towers.WFD}")
    public String WFDTowers;
    @Value("${report.towers.KSV}")
    public String KsvTowers;
    // @Value("${report.towers.Kasavanahalli}") public String kasavanahalliTowers;
    @Value("${report.towers.Hyderabad}")
    public String hyderabadTowers;

    private final Map<String, List<String>> locationTowers = new HashMap<>();

    @PostConstruct
    public void init() {
        locationTowers.put("MVL", csvToList(mvlTowers));
        locationTowers.put("COIMBATORE", csvToList(coimbatoreTowers));
        locationTowers.put("KKD", csvToList(KKDTowers));
        locationTowers.put("Pallavaram", csvToList(PallavaramTowers));
        locationTowers.put("NLK", csvToList(NLKTowers));
        locationTowers.put("PERUNGUDI", csvToList(perungudiTowers));
        locationTowers.put("ARM", csvToList(ARMTowers));
        locationTowers.put("WFD", csvToList(WFDTowers));
        locationTowers.put("KSV", csvToList(KsvTowers));
        //locationTowers.put("KASAVANAHALLI", csvToList(kasavanahalliTowers));
        locationTowers.put("HYDERABAD", csvToList(hyderabadTowers));
        logger.info("PDF tower mappings initialized: {}", locationTowers);
    }


    // Helper: format total minutes into H.MM display (hours + minutes/100)
    private String formatTotalHoursDisplayFromMinutes(long totalMinutes) {
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        return String.format(Locale.US, "%d.%02d", hours, minutes);
    }


    public List<String> csvToList(String csv) {
        if (csv == null || csv.isBlank()) return Arrays.asList("A", "B", "C", "D", "E");
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .map(String::toUpperCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }





    // Helper cell makers (class-level methods)
    private PdfPCell makeHeaderCell(String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setBackgroundColor(new BaseColor(230, 230, 230));
        cell.setPadding(6f);
        return cell;
    }

    public byte[] generateTowerSummaryPdf(List<EmployeeFloorSummary> summaries, LocalDate date, String location) throws Exception {
        List<String> towersForLocation = locationTowers.getOrDefault(location.toUpperCase(), Arrays.asList("A", "B", "C", "D", "E"));
        logger.info("Starting PDF generation for {} records on {} at {} | Towers={}", summaries.size(), date, location, towersForLocation);

        Document document = new Document(PageSize.A4.rotate(), 20, 20, 20, 20);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        String formattedDate = date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String headerText = "RFID Punching Report – " + location + " on " + formattedDate;

        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(new PdfHeaderEvent(headerText, TITLE_FONT));

        document.open();

        // Build dynamic headers: base + towers (only those available) + summary fields
        List<String> columns = new ArrayList<>(Arrays.asList("S.No", "Employee ID", "Name", "Designation"));
        columns.addAll(towersForLocation); // dynamic towers
        columns.addAll(Arrays.asList("Expected Punch", " Actual Total Punch", "Missing Punch", "Total Punch"));

        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(95);
        table.setSpacingBefore(180f);

        // Dynamic widths
        float[] widths = buildDynamicWidths(columns, towersForLocation.size());
        table.setWidths(widths);

        // Table headers
        for (String header : columns) {
            PdfPCell cell = new PdfPCell(new Phrase(header, HEADER_FONT));
            cell.setBackgroundColor(new BaseColor(220, 220, 220));
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(3f);
            cell.setBorderWidthBottom(1f);
            table.addCell(cell);
        }
        table.setHeaderRows(1);

        // Sort summaries: largest shortfall first, then by total
        List<EmployeeFloorSummary> sorted = new ArrayList<>(summaries);
        sorted.sort(Comparator
                .comparingLong((EmployeeFloorSummary s) -> s.getExpectedPunch() - s.getTotal()).reversed()
                .thenComparingLong(EmployeeFloorSummary::getTotal));

        int serial = 1;
        long totalPunches = 0;
        long totalRawPunches = 0;
        long totalMissing = 0;
        long totalExpected = 0;
        Map<String, Long> towerTotals = new HashMap<>();
        for (String t : towersForLocation) towerTotals.put(t, 0L);

        for (EmployeeFloorSummary summary : sorted) {
            long rawPunch = summary.getRawCount();
            long total = summary.getTotal();
            long expected = summary.getExpectedPunch();
            //long missing = summary.getMissingPunch();

            long missing = Math.max(0, summary.getExpectedPunch() - summary.getTotal());    // missing punch total confilect fix

            totalRawPunches += rawPunch;
            totalPunches += total;
            totalMissing += missing;
            totalExpected += expected;

            // Accumulate only available towers
            addTowerTotal(towerTotals, "A", summary.getTowerA());
            addTowerTotal(towerTotals, "B", summary.getTowerB());
            addTowerTotal(towerTotals, "C", summary.getTowerC());
            addTowerTotal(towerTotals, "D", summary.getTowerD());
            addTowerTotal(towerTotals, "E", summary.getTowerE());

            boolean isLowPunch = total < expected;

            // Row values (base)
            List<Object> values = new ArrayList<>();
            values.add(serial++);
            values.add(summary.getEmployeeId());
            values.add(summary.getEmployeeName());
            values.add(summary.getDesignation());

            // Towers only for this location
            for (String t : towersForLocation) {
                values.add(getTowerValue(summary, t));
            }

            // Summary fields
            values.add(expected);
            values.add(total);
            values.add(missing);
            values.add(rawPunch);

            for (Object value : values) {
                String text = value == null ? "" : String.valueOf(value);
                Font font = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE);
                if (isLowPunch) {
                    font.setStyle(Font.BOLD);
                    font.setColor(new BaseColor(255, 102, 102)); // red
                } else {
                    font.setColor(new BaseColor(120, 120, 120)); // gray
                }

                PdfPCell cell = new PdfPCell(new Phrase(text, font));
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                cell.setBackgroundColor(BaseColor.WHITE);
                cell.setPadding(3f);
                table.addCell(cell);
            }
        }

        // Totals row
        List<Object> totals = new ArrayList<>();
        totals.add("");
        totals.add("");
        totals.add("");
        totals.add("Total Punch");
        for (String t : towersForLocation) {
            totals.add(towerTotals.getOrDefault(t, 0L));
        }
        totals.add(totalExpected);
        totals.add(totalPunches);
        //totals.add(totalMissing);

        totals.add(Math.max(0, totalExpected - totalPunches)); //  missing punch recompute here
        totals.add(totalRawPunches);

        for (Object value : totals) {
            String text = value == null ? "" : String.valueOf(value);
            PdfPCell cell = new PdfPCell(new Phrase(text, TOTAL_FONT));
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setBackgroundColor(BaseColor.YELLOW);
            cell.setPadding(3f);
            table.addCell(cell);
        }

        document.add(table);

        // Designation-wise summary
        PdfPTable summaryTable = new PdfPTable(3);
        summaryTable.setSpacingBefore(12f);
        summaryTable.setWidthPercentage(45);
        summaryTable.setHorizontalAlignment(Element.ALIGN_CENTER);
        summaryTable.setWidths(new float[]{0.7f, 3.0f, 1.0f}); // tighter column ratios

        Paragraph header = new Paragraph("Designation-wise Access: Total Punching Summary", TOTAL_FONT);
        header.setAlignment(Element.ALIGN_CENTER);
        header.setSpacingBefore(6f);
        document.add(header);

        summaryTable.addCell(new PdfPCell(new Phrase("S.No", HEADER_FONT)));
        summaryTable.addCell(new PdfPCell(new Phrase("Designation", HEADER_FONT)));
        summaryTable.addCell(new PdfPCell(new Phrase("Overall Punch", HEADER_FONT)));

        Map<String, Long> designationPunchMap = summaries.stream()
                .collect(Collectors.groupingBy(EmployeeFloorSummary::getDesignation,
                        Collectors.summingLong(EmployeeFloorSummary::getTotal)));

        List<Map.Entry<String, Long>> sortedEntries = designationPunchMap.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .collect(Collectors.toList());

        int index = 1;
        for (Map.Entry<String, Long> entry : sortedEntries) {
            summaryTable.addCell(new PdfPCell(new Phrase(String.valueOf(index++), DATA_FONT)));
            summaryTable.addCell(new PdfPCell(new Phrase(entry.getKey(), DATA_FONT)));
            summaryTable.addCell(new PdfPCell(new Phrase(String.valueOf(entry.getValue()), DATA_FONT)));
        }

        document.add(summaryTable);

        // Legend
        LineSeparator separator = new LineSeparator();
        separator.setOffset(-2);
        separator.setLineColor(BaseColor.DARK_GRAY);
        document.add(separator);

        Paragraph legend = new Paragraph();
        legend.setSpacingBefore(10f);
        legend.setAlignment(Element.ALIGN_CENTER);

        Font redFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD, new BaseColor(255, 102, 102));
        Font grayFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD, new BaseColor(120, 120, 120));

        legend.add(new Chunk("• Raw Punch = Actual swipe count before applying bucket logic\n", LEGEND_FONT));
        legend.add(new Chunk("• Total = Valid punches per tower (interval applied)\n", LEGEND_FONT));
        legend.add(new Chunk("• Expected = 8h shift ÷ role interval OR one per tower\n", LEGEND_FONT));
        legend.add(new Chunk("• Missing Punch = Expected − Total\n", LEGEND_FONT));
        legend.add(new Chunk("• ", LEGEND_FONT));
        legend.add(new Chunk("Red", redFont));
        legend.add(new Chunk(" = Below expected\n", LEGEND_FONT));
        legend.add(new Chunk("• ", LEGEND_FONT));
        legend.add(new Chunk("Gray", grayFont));
        legend.add(new Chunk(" = Meets/exceeds expected\n", LEGEND_FONT));

        document.add(legend);

        document.newPage();

        Paragraph note = new Paragraph();
        note.setAlignment(Element.ALIGN_CENTER); // Center horizontally
        note.setSpacingBefore(200f); // Push content toward vertical center
        note.setFont(new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE));

        Font headingFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE + 2, Font.BOLD, BaseColor.BLUE);
        Font contentFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE);

        note.add(new Chunk("Note: Designation swipe frequency details\n\n", headingFont));

        note.add(new Chunk("1. Nurse, Junior Staff Nurse, Senior Nurse\n", contentFont));
        note.add(new Chunk("   • 15-minute interval\n", contentFont));
        note.add(new Chunk("   • Expected 32 punches per full-day duty\n\n", contentFont));

        note.add(new Chunk("2. Caretaker, Caretaker-Intern\n", contentFont));
        note.add(new Chunk("   • 30-minute interval\n", contentFont));
        note.add(new Chunk("   • Expected 16 punches per full-day duty\n\n", contentFont));

        note.add(new Chunk("3. Kitchen Staff, AC Technician, Security, Maintenance Technician\n", contentFont));
        note.add(new Chunk("   • Must punch all towers during full-day duty\n\n", contentFont));

        note.add(new Chunk("4. Regional Manager\n", contentFont));
        note.add(new Chunk("   • Mandatory access to all towers once per day\n\n", contentFont));

        note.add(new Chunk("5. Sr Executive-Operations, Executive-Operations & Admin, Senior Executive-Diet & Nutrition\n", contentFont));
        note.add(new Chunk("   • Must access all towers once per day\n\n", contentFont));

        note.add(new Chunk("6. Physiotherapist\n", contentFont));
        note.add(new Chunk("   • Must access all towers and client areas once per shift\n\n", contentFont));

        note.add(new Chunk("7. Intern\n", contentFont));
        note.add(new Chunk("   • Must punch at least once in all client rooms during the day\n", contentFont));

        document.add(note);


        document.close();

        logger.info("✅ PDF generation completed for {} ({})", formattedDate, location);
        return out.toByteArray();
    }

    public float[] buildDynamicWidths(List<String> columns, int towerCount) {
        int baseCols = 4;
        int tailCols = 4;
        int totalCols = columns.size();

        float[] widths = new float[totalCols];

        // Base column widths
        widths[0] = 1.1f; // S.No
        widths[1] = 2.0f; // Employee ID
        widths[2] = 4.0f; // Name
        widths[3] = 3.5f; // Designation

        // Towers: equal width
        for (int i = baseCols; i < baseCols + towerCount; i++) {
            widths[i] = 1.0f;
        }

        // Tail summary columns
        int startTail = baseCols + towerCount;
        widths[startTail] = 2.0f; // Expected
        widths[startTail + 1] = 2.0f; // Total
        widths[startTail + 2] = 2.0f; // Missing
        widths[startTail + 3] = 1.5f; // Raw

        return widths;
    }

    public void addTowerTotal(Map<String, Long> totals, String tower, Long value) {
        if (!totals.containsKey(tower)) return;
        totals.put(tower, totals.get(tower) + (value == null ? 0L : value));
    }

    public long getTowerValue(EmployeeFloorSummary s, String tower) {
        switch (tower) {
            case "A":
                return s.getTowerA();
            case "B":
                return s.getTowerB();
            case "C":
                return s.getTowerC();
            case "D":
                return s.getTowerD();
            case "E":
                return s.getTowerE();
            default:
                return 0L;
        }
    }

    // Reusable helpers (add to PdfReportGenerator)
    private PdfPCell createCell(String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPaddingTop(5f);
        cell.setPaddingBottom(5f);
        cell.setPaddingLeft(4f);
        return cell;
    }

    private PdfPCell makeCell(String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(5f);
        return cell;
    }

    private static String safeString(String s) {
        return s == null ? "" : s;
    }

    //---------------------Non punching report pdf section-----------------

    public byte[] generateNonPunchingPdf(List<EmployeeFloorSummary> summaries, LocalDate date, String location) throws Exception {
        if (summaries == null) summaries = List.of();
        logger.info("generateNonPunchingPdf called -> location='{}' date='{}' summaries={}", location, date, summaries.size());

        Font titleFont = new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD);
        Font headerFont = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
        Font bodyFont = new Font(Font.FontFamily.HELVETICA, 10, Font.NORMAL);
        Font noteFont = new Font(Font.FontFamily.HELVETICA, 9, Font.ITALIC);

        Document document = new Document(PageSize.A4, 30, 30, 40, 40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        String formattedDate = date == null ? "" : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String headerText = "RFID Non-Punching Report – " + (location == null ? "" : location) + " on " + formattedDate;

        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(new PdfHeaderEvent(headerText, titleFont));
        document.open();

        // NOTE: removed duplicate title paragraph because PdfHeaderEvent draws the header

        // Table headers and column-specific alignment
        List<String> columns = Arrays.asList("S.No", "Employee ID", "Name", "Designation");
        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(95);
        table.setSpacingBefore(20f);
        table.setWidths(new float[]{1.0f, 2.5f, 4.0f, 4.0f});

        // Header cells with per-column alignment
        PdfPCell h1 = new PdfPCell(new Phrase("S.No", headerFont));
        h1.setBackgroundColor(new BaseColor(230, 230, 230));
        h1.setHorizontalAlignment(Element.ALIGN_CENTER);
        h1.setVerticalAlignment(Element.ALIGN_MIDDLE);
        h1.setPaddingTop(6f);
        h1.setPaddingBottom(6f);
        table.addCell(h1);

        PdfPCell h2 = new PdfPCell(new Phrase("Employee ID", headerFont));
        h2.setBackgroundColor(new BaseColor(230, 230, 230));
        h2.setHorizontalAlignment(Element.ALIGN_CENTER);
        h2.setVerticalAlignment(Element.ALIGN_MIDDLE);
        h2.setPaddingTop(6f);
        h2.setPaddingBottom(6f);
        table.addCell(h2);

        PdfPCell h3 = new PdfPCell(new Phrase("Name", headerFont));
        h3.setBackgroundColor(new BaseColor(230, 230, 230));
        h3.setHorizontalAlignment(Element.ALIGN_LEFT);
        h3.setVerticalAlignment(Element.ALIGN_MIDDLE);
        h3.setPaddingTop(6f);
        h3.setPaddingBottom(6f);
        table.addCell(h3);

        PdfPCell h4 = new PdfPCell(new Phrase("Designation", headerFont));
        h4.setBackgroundColor(new BaseColor(230, 230, 230));
        h4.setHorizontalAlignment(Element.ALIGN_LEFT);
        h4.setVerticalAlignment(Element.ALIGN_MIDDLE);
        h4.setPaddingTop(6f);
        h4.setPaddingBottom(6f);
        table.addCell(h4);

        table.setHeaderRows(1);

        // Data rows with matching alignment
        int serial = 1;
        for (EmployeeFloorSummary summary : summaries) {
            PdfPCell c1 = createCell(String.valueOf(serial++), bodyFont);
            c1.setHorizontalAlignment(Element.ALIGN_CENTER);
            table.addCell(c1);

            PdfPCell c2 = createCell(safeString(summary.getEmployeeId()), bodyFont);
            c2.setHorizontalAlignment(Element.ALIGN_CENTER);
            table.addCell(c2);

            PdfPCell c3 = createCell(safeString(summary.getEmployeeName()), bodyFont);
            c3.setHorizontalAlignment(Element.ALIGN_LEFT);
            table.addCell(c3);

            PdfPCell c4 = createCell(safeString(summary.getDesignation()), bodyFont);
            c4.setHorizontalAlignment(Element.ALIGN_LEFT);
            table.addCell(c4);
        }

        if (summaries.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("No non‑punching employees for " + (location == null ? "" : location) + " on " + formattedDate, bodyFont));
            empty.setColspan(columns.size());
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        }

        document.add(table);

        Paragraph note = new Paragraph(
                "Note: This report lists employees assigned to " + (location == null ? "" : location) +
                        " who did not record an RFID punch on " + formattedDate + ".", noteFont);
        note.setAlignment(Element.ALIGN_CENTER);
        note.setSpacingBefore(12f);
        document.add(note);

        document.close();
        byte[] result = out.toByteArray();
        logger.info("generateNonPunchingPdf completed -> bytes={}", result.length);
        return result;
    }


    //----------------------------offlinepdf report sections-------------
   /*
    public byte[] generateOfflinePdf(List<OfflineDevice> devices,
            LocalDate date,
            String location,
            int totalRooms,
            int reportedRooms,
            int offlineCount) throws Exception {

        if (devices == null) devices = List.of();
        String formattedDate = date == null ? "" : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String headerText = String.format("RFID Offline Report – %s on %s", location == null ? "" : location, formattedDate);

        logger.info("generateOfflinePdf called -> location='{}' date='{}' totalRooms={} reportedRooms={} offlineCount={} devicesListSize={}",
            location, date, totalRooms, reportedRooms, offlineCount, devices.size());
        if (!devices.isEmpty()) {
            for (int i = 0; i < Math.min(3, devices.size()); i++) {
                logger.info("device[{}] = {}", i, devices.get(i));
            }
        }

        Document document = new Document(PageSize.A4.rotate(), 20, 20, 40, 40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);

        try {
            writer.setPageEvent(new PdfHeaderEvent(headerText, new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD)));
        } catch (Exception ex) {
            logger.debug("PdfHeaderEvent not applied: {}", ex.getMessage());
        }

        document.open();

        // NOTE: removed duplicate title paragraph because PdfHeaderEvent draws the header

        List<String> columns = List.of("S.No", "Room/Device", "Floor", "Location");
        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(95);
        table.setSpacingBefore(10f);
        table.setWidths(new float[]{1.0f, 3.0f, 2.0f, 2.5f});

        Font headerFont = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
        Font dataFont = new Font(Font.FontFamily.HELVETICA, 10);

        // Header row with per-column alignment
        PdfPCell hh1 = new PdfPCell(new Phrase("S.No", headerFont));
        hh1.setBackgroundColor(new BaseColor(230, 230, 230));
        hh1.setHorizontalAlignment(Element.ALIGN_CENTER);
        hh1.setVerticalAlignment(Element.ALIGN_MIDDLE);
        hh1.setPadding(6f);
        table.addCell(hh1);

        PdfPCell hh2 = new PdfPCell(new Phrase("Room/Device", headerFont));
        hh2.setBackgroundColor(new BaseColor(230, 230, 230));
        hh2.setHorizontalAlignment(Element.ALIGN_LEFT);
        hh2.setVerticalAlignment(Element.ALIGN_MIDDLE);
        hh2.setPadding(6f);
        table.addCell(hh2);

        PdfPCell hh3 = new PdfPCell(new Phrase("Floor", headerFont));
        hh3.setBackgroundColor(new BaseColor(230, 230, 230));
        hh3.setHorizontalAlignment(Element.ALIGN_CENTER);
        hh3.setVerticalAlignment(Element.ALIGN_MIDDLE);
        hh3.setPadding(6f);
        table.addCell(hh3);

        PdfPCell hh4 = new PdfPCell(new Phrase("Location", headerFont));
        hh4.setBackgroundColor(new BaseColor(230, 230, 230));
        hh4.setHorizontalAlignment(Element.ALIGN_CENTER);
        hh4.setVerticalAlignment(Element.ALIGN_MIDDLE);
        hh4.setPadding(6f);
        table.addCell(hh4);

        table.setHeaderRows(1);

        if (devices.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("All devices reported on " + formattedDate, dataFont));
            empty.setColspan(columns.size());
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        } else {
            int serial = 1;
            for (OfflineDevice d : devices) {
                PdfPCell c1 = makeCell(String.valueOf(serial++), dataFont, Element.ALIGN_CENTER);
                table.addCell(c1);

                PdfPCell c2 = makeCell(safeString(d.getRoomNumber()), dataFont, Element.ALIGN_LEFT);
                table.addCell(c2);

                PdfPCell c3 = makeCell(safeString(d.getFloorNumber()), dataFont, Element.ALIGN_CENTER);
                table.addCell(c3);

                PdfPCell c4 = makeCell(safeString(d.getLocation()), dataFont, Element.ALIGN_CENTER);
                table.addCell(c4);
            }
        }

        document.add(table);

        Paragraph footer = new Paragraph(
            String.format("Total devices: %d | Reported: %d | Offline: %d", totalRooms, reportedRooms, offlineCount),
            new Font(Font.FontFamily.HELVETICA, 10, Font.BOLD));
        footer.setAlignment(Element.ALIGN_CENTER);
        footer.setSpacingBefore(12f);
        document.add(footer);

        Paragraph note = new Paragraph(
            String.format("Note: Devices listed above did not report on %s", formattedDate),
            new Font(Font.FontFamily.HELVETICA, 9, Font.ITALIC));
        note.setAlignment(Element.ALIGN_CENTER);
        note.setSpacingBefore(6f);
        document.add(note);

        document.close();

        byte[] result = out.toByteArray();
        logger.info("generateOfflinePdf completed -> bytes={}", result.length);
        return result;
    }
*/

//  -------------------------------------------------
// generate Timing report pdf

    public byte[] generateTimingPdf(List<TimingDTO> timingRows, LocalDate date, String location) throws Exception {
        if (timingRows == null) timingRows = List.of();
        Document document = new Document(PageSize.A4, 20, 20, 40, 40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);
        document.open();

        Font titleFont = new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD);
        Paragraph title = new Paragraph("Timing Report – " + safeString(location) + " on " +
                (date == null ? "" : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))), titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(8f);
        document.add(title);

        PdfPTable table = new PdfPTable(new float[]{2f, 2f, 3f, 1.5f, 2f});
        table.setWidthPercentage(98);
        table.addCell(makeCell("Interval", titleFont, Element.ALIGN_CENTER));
        table.addCell(makeCell("Time", titleFont, Element.ALIGN_CENTER));
        table.addCell(makeCell("Employee ID", titleFont, Element.ALIGN_CENTER));
        table.addCell(makeCell("Tower", titleFont, Element.ALIGN_CENTER));
        table.addCell(makeCell("Count", titleFont, Element.ALIGN_CENTER));

        Font rowFont = new Font(Font.FontFamily.HELVETICA, 10);
        for (TimingDTO r : timingRows) {
            table.addCell(makeCell(safeString(r.getInterval()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getTime()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getEmployeeId()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getTower()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(r.getCount() == null ? 0 : r.getCount()), rowFont, Element.ALIGN_CENTER));
        }

        if (timingRows.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("No timing data for " + safeString(location), rowFont));
            empty.setColspan(5);
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        }

        document.add(table);
        document.close();

        byte[] result = out.toByteArray();
        logger.info("generateTimingPdf completed -> bytes={}", result.length);
        return result;
    }

    //-----------------------------------------------------
    // ---------- Offline PDF ----------
    public byte[] generateOfflinePdf(List<OfflineDevice> devices, LocalDate date, String location, int totalRooms, int reportedRooms, int offlineCount) throws Exception {
        if (devices == null) devices = List.of();
        String formattedDate = date == null ? "" : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String headerText = String.format("RFID Offline Report – %s on %s", location == null ? "" : location, formattedDate);

        Document document = new Document(PageSize.A4.rotate(), 20, 20, 40, 40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);
        document.open();

        Paragraph title = new Paragraph(headerText, new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD));
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(8f);
        document.add(title);

        List<String> columns = List.of("S.No", "Room/Device", "Floor", "Location");
        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(95);
        table.setSpacingBefore(10f);
        table.setWidths(new float[]{1.0f, 3.0f, 2.0f, 2.5f});

        Font headerFont = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
        Font dataFont = new Font(Font.FontFamily.HELVETICA, 10);

        for (String h : columns) {
            PdfPCell hh = new PdfPCell(new Phrase(h, headerFont));
            hh.setBackgroundColor(new BaseColor(230, 230, 230));
            hh.setHorizontalAlignment(Element.ALIGN_CENTER);
            hh.setPadding(6f);
            table.addCell(hh);
        }
        table.setHeaderRows(1);

        if (devices.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("All devices reported on " + formattedDate, dataFont));
            empty.setColspan(columns.size());
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        } else {
            int serial = 1;
            for (OfflineDevice d : devices) {
                table.addCell(makeCell(String.valueOf(serial++), dataFont, Element.ALIGN_CENTER));
                table.addCell(makeCell(safeString(d.getRoomNumber()), dataFont, Element.ALIGN_LEFT));
                table.addCell(makeCell(safeString(d.getFloorNumber()), dataFont, Element.ALIGN_CENTER));
                table.addCell(makeCell(safeString(d.getLocation()), dataFont, Element.ALIGN_CENTER));
            }
        }

        document.add(table);

        Paragraph footer = new Paragraph(String.format("Total devices: %d | Reported: %d | Offline: %d", totalRooms, reportedRooms, offlineCount),
                new Font(Font.FontFamily.HELVETICA, 10, Font.BOLD));
        footer.setAlignment(Element.ALIGN_CENTER);
        footer.setSpacingBefore(12f);
        document.add(footer);

        Paragraph note = new Paragraph(String.format("Note: Devices listed above did not report on %s", formattedDate),
                new Font(Font.FontFamily.HELVETICA, 9, Font.ITALIC));
        note.setAlignment(Element.ALIGN_CENTER);
        note.setSpacingBefore(6f);
        document.add(note);

        document.close();
        byte[] result = out.toByteArray();
        logger.info("generateOfflinePdf completed -> bytes={}", result.length);
        return result;
    }


    public byte[] generateEmployeePdf(List<EmployeeFloorSummary> summaries, LocalDate date, String location) throws Exception {
        if (summaries == null) summaries = List.of();
        logger.info("generateEmployeePdf called -> location='{}' date='{}' summaries={}", location, date, summaries.size());

        Font TITLE_FONT = new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD);
        Font HEADER_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE + 1, Font.BOLD);
        Font DATA_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE, Font.NORMAL);
        Font TOTAL_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE, Font.BOLD);
        Font NOTE_FONT = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.ITALIC);

        String formattedDate = date == null ? "" : date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        // If the list contains a single employee, use that employee id/name in the title.
        String titleSuffix;
        if (summaries.size() == 1) {
            EmployeeFloorSummary s = summaries.get(0);
            titleSuffix = String.format("%s (%s) on %s", safeString(s.getEmployeeName()), safeString(s.getEmployeeId()), formattedDate);
        } else {
            titleSuffix = String.format("%s on %s", safeString(location), formattedDate);
        }
        String headerText = "Employee Report – " + titleSuffix;

        Document document = new Document(PageSize.A4.rotate(), 18, 18, 40, 40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);
        document.open();

        // Title
        Paragraph title = new Paragraph(headerText, TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(8f);
        document.add(title);

        // Determine towers present (A..E fallback)
        List<String> towersForLocation = summaries.stream()
                .flatMap(s -> Stream.of("A", "B", "C", "D", "E").filter(t -> getTowerValue(s, t) > 0))
                .distinct()
                .collect(Collectors.toList());
        if (towersForLocation.isEmpty()) towersForLocation = List.of("A", "B", "C", "D", "E");

        // Build columns: S.No, Employee ID, Name, Designation, towers..., Expected, Total, Missing, Raw
        List<String> columns = new ArrayList<>();
        columns.addAll(List.of("S.No", "Employee ID", "Name", "Designation"));
        columns.addAll(towersForLocation);
        columns.addAll(List.of("Expected", "Total", "Missing", "Raw"));

        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(98);
        table.setSpacingBefore(10f);

        // Header row
        for (String col : columns) {
            PdfPCell h = new PdfPCell(new Phrase(col, HEADER_FONT));
            h.setBackgroundColor(new BaseColor(230, 230, 230));
            h.setHorizontalAlignment(Element.ALIGN_CENTER);
            h.setVerticalAlignment(Element.ALIGN_MIDDLE);
            h.setPaddingTop(6f);
            h.setPaddingBottom(6f);
            table.addCell(h);
        }
        table.setHeaderRows(1);

        // Totals accumulators
        Map<String, Long> towerTotals = new LinkedHashMap<>();
        ensureTowerKeys(towerTotals, towersForLocation);
        long totalExpected = 0L, totalPunches = 0L, totalRawPunches = 0L;

        int sno = 1;
        for (EmployeeFloorSummary s : summaries) {
            // S.No
            table.addCell(makeCell(String.valueOf(sno++), DATA_FONT, Element.ALIGN_CENTER));
            // Employee ID
            table.addCell(makeCell(safeString(s.getEmployeeId()), DATA_FONT, Element.ALIGN_CENTER));
            // Name
            table.addCell(makeCell(safeString(s.getEmployeeName()), DATA_FONT, Element.ALIGN_LEFT));
            // Designation
            table.addCell(makeCell(safeString(s.getDesignation()), DATA_FONT, Element.ALIGN_LEFT));

            // Tower columns
            for (String t : towersForLocation) {
                long val = getTowerValue(s, t);
                table.addCell(makeCell(String.valueOf(val), DATA_FONT, Element.ALIGN_CENTER));
                addTowerTotal(towerTotals, t, val);
            }

            long expected = safeLong(s.getExpectedPunch());
            long total = safeLong(s.getTotal());
            long missing = Math.max(0L, expected - total);
            long raw = safeLong(s.getRawCount());

            table.addCell(makeCell(String.valueOf(expected), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(total), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(missing), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(raw), DATA_FONT, Element.ALIGN_CENTER));

            totalExpected += expected;
            totalPunches += total;
            totalRawPunches += raw;
        }

        // If no rows, show friendly message
        if (summaries.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("No employee data for " + safeString(location) + " on " + formattedDate, DATA_FONT));
            empty.setColspan(columns.size());
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        } else {
            // Totals row (explicit order)
            List<Object> totals = new ArrayList<>();
            totals.add("");
            totals.add("");
            totals.add("");
            totals.add("Total Punch");
            for (String t : towersForLocation) totals.add(towerTotals.getOrDefault(t.toUpperCase(), 0L));
            totals.add(totalExpected);
            totals.add(totalPunches);
            totals.add(Math.max(0L, totalExpected - totalPunches));
            totals.add(totalRawPunches);

            for (Object value : totals) {
                String text;
                if (value == null) text = "";
                else if (value instanceof Number) text = String.valueOf(((Number) value).longValue());
                else text = value.toString();
                PdfPCell cell = new PdfPCell(new Phrase(text, TOTAL_FONT));
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                cell.setBackgroundColor(new BaseColor(255, 255, 153));
                cell.setPadding(4f);
                table.addCell(cell);
            }
        }

        document.add(table);

        // Short notes / legend
        Paragraph legend = new Paragraph();
        legend.setSpacingBefore(8f);
        legend.setAlignment(Element.ALIGN_CENTER);
        legend.add(new Chunk("Raw Punch = Actual swipe count before applying bucket logic\n", NOTE_FONT));
        legend.add(new Chunk("Total = Valid punches per tower (interval applied)\n", NOTE_FONT));
        legend.add(new Chunk("Expected = 8h shift ÷ role interval OR one per tower\n", NOTE_FONT));
        legend.add(new Chunk("Missing Punch = Expected − Total\n", NOTE_FONT));
        document.add(legend);

        document.close();
        byte[] result = out.toByteArray();
        logger.info("generateEmployeePdf completed -> bytes={}", result.length);
        return result;
    }


    //  helper methods----------------------------------------
    private long safeLong(Number n) {
        return n == null ? 0L : n.longValue();
    }

    public void ensureTowerKeys(Map<String, Long> towerTotals, List<String> towersForLocation) {
        for (String t : towersForLocation) {
            if (t == null) continue;
            towerTotals.putIfAbsent(t.toUpperCase(), 0L);
        }
    }


    private static String formatLocalDateTime(LocalDateTime ldt) {
        return (ldt == null) ? "" : ldt.format(DATE_TIME_FMT);
    }



    /**
     * Generate Room Report PDF with repeating header, page numbers, clear column spacing and legend at end.
     *
     * This version expects RoomPunchSummary rows produced by the updated SummaryService:
     * - one row per (in,out) pair; unmatched in -> lastPunchDevice == null
     * - allPunch = raw swipe count (before debounce)
     * - actualPunch = 1 for paired rows, 0 for unmatched
     * - expectedPunch set only on the first row for each employee (employee-level expected)
     *
     * @param rows     list of RoomPunchSummary rows
     * @param date     report date
     * @param location display location label
     * @return PDF bytes
     * @throws Exception on PDF generation errors
     *//*
    public byte[] generateRoomReportPdf(List<RoomPunchSummary> rows, java.time.LocalDate date, String location) throws Exception {
        if (rows == null) rows = List.of();

        Document document = new Document(PageSize.A4.rotate(), PAGE_MARGIN_LEFT, PAGE_MARGIN_RIGHT, PAGE_MARGIN_TOP, PAGE_MARGIN_BOTTOM);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);

        // Page event for repeating header and footer
        class PdfHeaderFooterEvent extends PdfPageEventHelper {
            private final String headerText;
            private final Font headerFont;
            private final Font footerFont = new Font(DATA_FONT.getFamily(), 9, Font.NORMAL, DATA_FONT.getColor());

            PdfHeaderFooterEvent(String headerText, Font headerFont) {
                this.headerText = headerText;
                this.headerFont = headerFont;
            }

            @Override
            public void onEndPage(PdfWriter writer, Document document) {
                PdfContentByte cb = writer.getDirectContent();
                Rectangle pageSize = document.getPageSize();

                // Header (center)
                ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                        new Phrase(headerText, headerFont),
                        (pageSize.getLeft() + pageSize.getRight()) / 2,
                        pageSize.getTop() - 20, 0);

                // Footer: page number (right) and generation timestamp (left)
                String pageNumber = String.format("Page %d", writer.getPageNumber());
                ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                        new Phrase(pageNumber, footerFont),
                        pageSize.getRight() - document.rightMargin(),
                        pageSize.getBottom() + 20, 0);

                String genTs = "Generated: " + java.time.ZonedDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"));
                ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                        new Phrase(genTs, footerFont),
                        pageSize.getLeft() + document.leftMargin(),
                        pageSize.getBottom() + 20, 0);
            }
        }

        String headerText = "RFID Punch Report – " + (location == null || location.isBlank() ? "ALL" : location.toUpperCase()) + "    Date: " + (date == null ? "" : date.format(DATE_FMT));
        writer.setPageEvent(new PdfHeaderFooterEvent(headerText, TITLE_FONT));

        document.open();

        // Top spacer so header doesn't overlap content
        Paragraph spacer = new Paragraph();
        spacer.setSpacingBefore(48f);
        document.add(spacer);

        String[] headers = new String[]{
                "S.No", "Date", "Emp Code", "Name", "Designation", "Room No",
                "In HH:mm:ss", "Out HH:mm:ss", "Total Hour", "Actual Punch", "All Punch", "Expected Punch", "Interval Minutes"
        };

        float[] widths = new float[]{
                1.0f, 1.6f, 1.5f, 2.5f, 2.6f, 1.6f,
                1.6f, 1.6f, 1.5f, 1.2f, 1.0f, 1.1f, 1.3f
        };

        PdfPTable table = new PdfPTable(headers.length);
        table.setWidthPercentage(98);
        table.setWidths(widths);
        table.setHeaderRows(1);
        table.setSplitRows(true);

        for (String h : headers) {
            Font headerFontColored = new Font(HEADER_FONT.getFamily(), HEADER_FONT.getSize(), Font.BOLD, HEADER_TEXT_COLOR);
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFontColored));
            cell.setBackgroundColor(HEADER_BG_COLOR);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPaddingTop(6f);
            cell.setPaddingBottom(6f);
            cell.setBorderWidthBottom(1f);
            cell.setBorderColorBottom(new BaseColor(200, 200, 200));
            table.addCell(cell);
        }

        // Group rows by employee for per-employee header (preserve insertion order)
        Map<String, List<RoomPunchSummary>> byEmployee = rows.stream()
                .collect(Collectors.groupingBy(r -> r.getEmployeeNo() == null ? "UNKNOWN" : r.getEmployeeNo(), LinkedHashMap::new, Collectors.toList()));

        long overallAllPunch = 0L;
        long overallActualPunch = 0L;
        long overallSeconds = 0L; // canonical seconds (sum of paired durations)
        long overallExpectedSum = 0L; // sum of employee expected slots (unique per employee)
        int empSerial = 1;

        Font empHeaderFont = new Font(DATA_FONT.getFamily(), DATA_FONT.getSize(), Font.BOLD, DATA_FONT.getColor());
        Font boldFont = new Font(DATA_FONT.getFamily(), DATA_FONT.getSize(), Font.BOLD, DATA_FONT.getColor());

        // Local helpers for formatting
        DateTimeFormatter timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        java.util.function.Function<LocalDateTime, String> formatTime = dt -> dt == null ? "" : dt.format(timeFmt);
        java.util.function.Function<Long, String> formatHMS = secs -> {
            if (secs == null || secs <= 0) return "00:00:00";
            long s = secs;
            long hh = s / 3600;
            long mm = (s % 3600) / 60;
            long ss = s % 60;
            return String.format("%02d:%02d:%02d", hh, mm, ss);
        };

        // Marker for unmatched out
        final String UNMATCHED_MARKER = "--";

        for (Map.Entry<String, List<RoomPunchSummary>> empEntry : byEmployee.entrySet()) {
            String empNo = empEntry.getKey();
            List<RoomPunchSummary> empRows = empEntry.getValue();
            if (empRows.isEmpty()) continue;

            // Employee header row spanning columns (bold)
            PdfPCell empHeader = new PdfPCell(new Phrase(
                    String.format("Employee %d: %s  —  %s  (%s)", empSerial++, empNo,
                            empRows.get(0).getName() == null ? "" : empRows.get(0).getName(),
                            empRows.get(0).getDesignation() == null ? "" : empRows.get(0).getDesignation()),
                    empHeaderFont));
            empHeader.setColspan(headers.length);
            empHeader.setBackgroundColor(new BaseColor(245, 245, 245));
            empHeader.setPadding(6f);
            table.addCell(empHeader);

            // Determine employee-level expected from the first row (service should set it there)
            long empExpected = empRows.get(0).getExpectedPunch();
            overallExpectedSum += Math.max(0L, empExpected);

            // Render each room row for this employee
            int localSerial = 1;
            for (RoomPunchSummary r : empRows) {
                // S.No (employee-local)
                table.addCell(makeCell(String.valueOf(localSerial++), DATA_FONT, Element.ALIGN_CENTER));
                // Date
                table.addCell(makeCell(r.getDate() == null ? "" : r.getDate(), DATA_FONT, Element.ALIGN_CENTER));
                // Emp.Code
                table.addCell(makeCell(r.getEmployeeNo() == null ? "" : r.getEmployeeNo(), DATA_FONT, Element.ALIGN_CENTER));
                // Name
                table.addCell(makeCell(r.getName() == null ? "" : r.getName(), DATA_FONT, Element.ALIGN_LEFT));
                // Designation
                table.addCell(makeCell(r.getDesignation() == null ? "" : r.getDesignation(), DATA_FONT, Element.ALIGN_LEFT));
                // Room No
                table.addCell(makeCell(r.getRoomNo() == null ? "" : r.getRoomNo(), DATA_FONT, Element.ALIGN_CENTER));
                // FirstPunch (HH:mm:ss)
                table.addCell(makeCell(formatTime.apply(r.getFirstPunchDevice()), DATA_FONT, Element.ALIGN_CENTER));
                // LastPunch (HH:mm:ss) -> show UNMATCHED_MARKER when no paired Out
                String outText = r.getLastPunchDevice() == null ? UNMATCHED_MARKER : formatTime.apply(r.getLastPunchDevice());
                table.addCell(makeCell(outText, DATA_FONT, Element.ALIGN_CENTER));

                // TotalHour: compute exact seconds between first and last if both present; otherwise show UNMATCHED_MARKER
                String totalHourText;
                long rowSeconds = 0L;
                if (r.getFirstPunchDevice() != null && r.getLastPunchDevice() != null) {
                    rowSeconds = Duration.between(r.getFirstPunchDevice(), r.getLastPunchDevice()).getSeconds();
                    if (rowSeconds < 0) rowSeconds = 0;
                    totalHourText = formatHMS.apply(rowSeconds);
                    overallSeconds += rowSeconds;
                } else {
                    totalHourText = UNMATCHED_MARKER;
                }
                table.addCell(makeCell(totalHourText, DATA_FONT, Element.ALIGN_CENTER));

                // ActualPunch
                table.addCell(makeCell(String.valueOf(r.getActualPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // AllPunch
                table.addCell(makeCell(String.valueOf(r.getAllPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // Per-room ExpectedPunch: blank when zero (per requirement per-room expected = 0)
                table.addCell(makeCell(r.getExpectedPunch() <= 0 ? "" : String.valueOf(r.getExpectedPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // IntervalMinutes
                table.addCell(makeCell(String.valueOf(r.getIntervalMinutes()), DATA_FONT, Element.ALIGN_CENTER));

                // accumulate report-level totals using canonical counts
                overallAllPunch += r.getAllPunch();
                overallActualPunch += r.getActualPunch();
            }

            // Employee totals (sum of empRows)
            long empAll = empRows.stream().mapToLong(RoomPunchSummary::getAllPunch).sum();
            long empActual = empRows.stream().mapToLong(RoomPunchSummary::getActualPunch).sum();
            long empSeconds = empRows.stream().mapToLong(r -> {
                if (r.getFirstPunchDevice() != null && r.getLastPunchDevice() != null) {
                    long s = Duration.between(r.getFirstPunchDevice(), r.getLastPunchDevice()).getSeconds();
                    return s < 0 ? 0L : s;
                } else {
                    return 0L;
                }
            }).sum();
            String empTotalHoursStr = empSeconds > 0 ? formatHMS.apply(empSeconds) : UNMATCHED_MARKER;

            PdfPCell empTotalsLabel = makeCell("Employee Total", empHeaderFont, Element.ALIGN_LEFT);
            empTotalsLabel.setColspan(8); // span to align totals under TotalHour/Actual/All
            table.addCell(empTotalsLabel);

            // TotalHour (employee)
            table.addCell(makeCell(empTotalHoursStr, empHeaderFont, Element.ALIGN_CENTER));
            // ActualPunch (employee)
            table.addCell(makeCell(String.valueOf(empActual), empHeaderFont, Element.ALIGN_CENTER));
            // AllPunch (employee)
            table.addCell(makeCell(String.valueOf(empAll), empHeaderFont, Element.ALIGN_CENTER));

            // Employee-level expected: use expectedPunch stored on the first row for that employee (blank when zero)
            table.addCell(makeCell(empExpected <= 0 ? "" : String.valueOf(empExpected), empHeaderFont, Element.ALIGN_CENTER));

            // IntervalMinutes (employee)
            table.addCell(makeCell(String.valueOf(empRows.get(0).getIntervalMinutes()), empHeaderFont, Element.ALIGN_CENTER));
        }

        // Add table to document
        document.add(table);

        // Footer totals
        PdfPTable footer = new PdfPTable(headers.length);
        footer.setWidthPercentage(98);
        footer.setWidths(widths);

        PdfPCell spacerCell = new PdfPCell(new Phrase(" "));
        spacerCell.setColspan(headers.length);
        spacerCell.setBorder(Rectangle.NO_BORDER);
        spacerCell.setFixedHeight(6f);
        footer.addCell(spacerCell);

        PdfPCell reportTotalLabel = makeCell("REPORT TOTAL", boldFont, Element.ALIGN_LEFT);
        reportTotalLabel.setColspan(8);
        footer.addCell(reportTotalLabel);

        // Overall totals formatted from canonical seconds
        footer.addCell(makeCell(overallSeconds > 0 ? formatHMS.apply(overallSeconds) : UNMATCHED_MARKER, boldFont, Element.ALIGN_CENTER));
        footer.addCell(makeCell(String.valueOf(overallActualPunch), boldFont, Element.ALIGN_CENTER));
        footer.addCell(makeCell(String.valueOf(overallAllPunch), boldFont, Element.ALIGN_CENTER));
        // Report-level expected: show sum of unique employee expected slots (blank when zero)
        footer.addCell(makeCell(overallExpectedSum <= 0 ? "" : String.valueOf(overallExpectedSum), boldFont, Element.ALIGN_CENTER));
        footer.addCell(makeCell("", boldFont, Element.ALIGN_CENTER)); // interval blank

        document.add(footer);

        // Legend and notes on a new page
        document.newPage();
        Paragraph legendTitle = new Paragraph("Legend and Notes", TITLE_FONT);
        legendTitle.setAlignment(Element.ALIGN_CENTER);
        legendTitle.setSpacingAfter(8f);
        document.add(legendTitle);

        Paragraph legend = new Paragraph();
        legend.setFont(LEGEND_FONT);
        legend.setLeading(14f);
        legend.add(new Chunk("• FirstPunch / LastPunch: device times composed from date + time_from_device; displayed as HH:mm:ss.\n", LEGEND_FONT));
        legend.add(new Chunk("• Total Hour: exact sum of paired in/out durations displayed as HH:mm:ss (seconds are shown); '--' indicates no paired Out.\n", LEGEND_FONT));
        legend.add(new Chunk("• Pairing policy: after debouncing device bounces (30 seconds), timestamps are paired sequentially: (0,1), (2,3), ... A final unmatched In is shown as '--' in Out and Total Hour.\n", LEGEND_FONT));
        legend.add(new Chunk("• ActualPunch: number of valid in/out pairs counted (per pair row).\n", LEGEND_FONT));
        legend.add(new Chunk("• AllPunch: raw swipe count inside the room (before debounce).\n", LEGEND_FONT));
        legend.add(new Chunk("• ExpectedPunch: per-room default is 0; employee-level expected slots are shown once per employee in the first row for that employee.\n", LEGEND_FONT));
        legend.add(new Chunk("• Sloting: expected slots computed using employee interval (e.g., 15 minutes) and designation overrides; a slot is fulfilled only if a paired In/Out exists whose In falls inside the slot.\n", LEGEND_FONT));
        document.add(legend);

        // Compact designation rules table (optional rows)
        PdfPTable rulesTable = new PdfPTable(new float[]{1.2f, 1.0f, 3.0f});
        rulesTable.setWidthPercentage(70);
        rulesTable.setSpacingBefore(8f);
        rulesTable.addCell(makeCell("Designation", HEADER_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Interval (min)", HEADER_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Notes", HEADER_FONT, Element.ALIGN_LEFT));
        // add rows as required...

        document.add(legend);

        // Compact designation rules table
       // PdfPTable rulesTable = new PdfPTable(new float[]{1.2f, 1.0f, 3.0f});
        rulesTable.setWidthPercentage(70);
        rulesTable.setSpacingBefore(8f);

// Rows: Nurses group
        rulesTable.addCell(makeCell("Nurse; Junior Staff Nurse; Senior Staff Nurse", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("15", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Expected 32 punches per full-day duty", DATA_FONT, Element.ALIGN_LEFT));

// Caretaker group
        rulesTable.addCell(makeCell("Caretaker; Caretaker - Intern; Caretaker-Intern", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("30", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Expected 16 punches per full-day duty", DATA_FONT, Element.ALIGN_LEFT));

// Kitchen / Technical / Security / Maintenance
        rulesTable.addCell(makeCell("Kitchen Staff; AC Technician; Security; Maintenance Technician", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must punch all room during full-day duty", DATA_FONT, Element.ALIGN_LEFT));

// Regional Manager
        rulesTable.addCell(makeCell("Regional Manager", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Mandatory access to all room once per day", DATA_FONT, Element.ALIGN_LEFT));

// Senior / Executive groups
        rulesTable.addCell(makeCell("Sr Executive-Operations; Executive-Operations & Admin; Senior Executive-Diet & Nutrition", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must access all room once per day", DATA_FONT, Element.ALIGN_LEFT));

// Physiotherapist
        rulesTable.addCell(makeCell("Physiotherapist", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("480", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must access all towers and client areas once per shift", DATA_FONT, Element.ALIGN_LEFT));

// Intern
        rulesTable.addCell(makeCell("Intern", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must punch at least once in all client rooms during the day", DATA_FONT, Element.ALIGN_LEFT));

// System / Admin roles (optional)
        rulesTable.addCell(makeCell("System Administrator; Executive - Wellness Coordinator; Executive-Operations", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("1440", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("24-hour roles; expected once per calendar day or as per policy", DATA_FONT, Element.ALIGN_LEFT));

        document.add(rulesTable);
       // document.add(rulesTable);

        document.close();
        writer.close();
        out.close();

        logger.info("Generated Room Report PDF for {} at {}", date == null ? "" : date.format(DATE_FMT), location);
        return out.toByteArray();
    }

*/




    /**
     * Generate Room Report PDF with repeating header, page numbers, clear column spacing and legend at end.
     *
     * This version expects RoomPunchSummary rows produced by the updated SummaryService:
     * - one row per (in,out) pair; unmatched in -> lastPunchDevice == null
     * - allPunch = raw swipe count (before debounce)
     * - actualPunch = 1 for paired rows, 0 for unmatched
     * - expectedPunch set only on the first row for each employee (employee-level expected)
     *
     * Changes from previous version:
     * - UNKNOWN employees are completely skipped in the PDF output
     * - TOTAL and EXPECTED (sum) sentinel rows (appended by service) are skipped
     * - REPORT TOTAL footer is computed only from valid (non-UNKNOWN, non-sentinel) rows
     *
     * @param rows     list of RoomPunchSummary rows
     * @param date     report date
     * @param location display location label
     * @return PDF bytes
     * @throws Exception on PDF generation errors
     */
    public byte[] generateRoomReportPdf(List<RoomPunchSummary> rows, java.time.LocalDate date, String location) throws Exception {
        if (rows == null) rows = List.of();

        Document document = new Document(PageSize.A4.rotate(), PAGE_MARGIN_LEFT, PAGE_MARGIN_RIGHT, PAGE_MARGIN_TOP, PAGE_MARGIN_BOTTOM);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);

        // Page event for repeating header and footer
        class PdfHeaderFooterEvent extends PdfPageEventHelper {
            private final String headerText;
            private final Font headerFont;
            private final Font footerFont = new Font(DATA_FONT.getFamily(), 9, Font.NORMAL, DATA_FONT.getColor());

            PdfHeaderFooterEvent(String headerText, Font headerFont) {
                this.headerText = headerText;
                this.headerFont = headerFont;
            }

            @Override
            public void onEndPage(PdfWriter writer, Document document) {
                PdfContentByte cb = writer.getDirectContent();
                Rectangle pageSize = document.getPageSize();

                // Header (center)
                ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                        new Phrase(headerText, headerFont),
                        (pageSize.getLeft() + pageSize.getRight()) / 2,
                        pageSize.getTop() - 20, 0);

                // Footer: page number (right) and generation timestamp (left)
                String pageNumber = String.format("Page %d", writer.getPageNumber());
                ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                        new Phrase(pageNumber, footerFont),
                        pageSize.getRight() - document.rightMargin(),
                        pageSize.getBottom() + 20, 0);

                String genTs = "Generated: " + java.time.ZonedDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"));
                ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                        new Phrase(genTs, footerFont),
                        pageSize.getLeft() + document.leftMargin(),
                        pageSize.getBottom() + 20, 0);
            }
        }

        String headerText = "RFID Punch Report – " + (location == null || location.isBlank() ? "ALL" : location.toUpperCase()) + "    Date: " + (date == null ? "" : date.format(DATE_FMT));
        writer.setPageEvent(new PdfHeaderFooterEvent(headerText, TITLE_FONT));

        document.open();

        // Top spacer so header doesn't overlap content
        Paragraph spacer = new Paragraph();
        spacer.setSpacingBefore(48f);
        document.add(spacer);

       // "All Punch"
        String[] headers = new String[]{
                "S.No", "Date", "Emp Code", "Name", "Designation", "Room No",
                "In HH:mm:ss", "Out HH:mm:ss", "Total Hour", "Actual Punch", "Expected Punch", "Interval Minutes"
        };

        float[] widths = new float[]{
                1.0f, 1.6f, 1.5f, 2.5f, 2.6f, 1.6f,
                1.6f, 1.6f, 1.5f, 1.1f, 1.1f, 1.3f
        };
      //  1.2f,
        PdfPTable table = new PdfPTable(headers.length);
        table.setWidthPercentage(98);
        table.setWidths(widths);
        table.setHeaderRows(1);
        table.setSplitRows(true);

        for (String h : headers) {
            Font headerFontColored = new Font(HEADER_FONT.getFamily(), HEADER_FONT.getSize(), Font.BOLD, HEADER_TEXT_COLOR);
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFontColored));
            cell.setBackgroundColor(HEADER_BG_COLOR);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPaddingTop(6f);
            cell.setPaddingBottom(6f);
            cell.setBorderWidthBottom(1f);
            cell.setBorderColorBottom(new BaseColor(200, 200, 200));
            table.addCell(cell);
        }

        // -----------------------------------------------------------------------
        // Pre-filter rows:
        //   1. Skip UNKNOWN employees entirely
        //   2. Skip sentinel rows: roomNo == "TOTAL" or "EXPECTED (sum)"
        // -----------------------------------------------------------------------
        List<RoomPunchSummary> filteredRows = rows.stream()
                .filter(r -> {
                    String empNo = r.getEmployeeNo();
                    // Skip null / blank / UNKNOWN employee codes
                    if (empNo == null || empNo.isBlank() || "UNKNOWN".equalsIgnoreCase(empNo.trim())) return false;
                    // Skip service-appended sentinel rows
                    String roomNo = r.getRoomNo();
                    if ("TOTAL".equals(roomNo) || "EXPECTED (sum)".equals(roomNo)) return false;
                    return true;
                })
                .collect(Collectors.toList());

        // Group rows by employee preserving insertion order
        Map<String, List<RoomPunchSummary>> byEmployee = filteredRows.stream()
                .collect(Collectors.groupingBy(
                        r -> r.getEmployeeNo(),
                        LinkedHashMap::new,
                        Collectors.toList()));

        // -----------------------------------------------------------------------
        // Report-level accumulators (computed only from valid/filtered rows)
        // -----------------------------------------------------------------------
        long overallAllPunch    = 0L;
        long overallActualPunch = 0L;
        long overallSeconds     = 0L;
        long overallExpectedSum = 0L;
        int  empSerial          = 1;

        Font empHeaderFont = new Font(DATA_FONT.getFamily(), DATA_FONT.getSize(), Font.BOLD, DATA_FONT.getColor());
        Font boldFont      = new Font(DATA_FONT.getFamily(), DATA_FONT.getSize(), Font.BOLD, DATA_FONT.getColor());

        // Local helpers for formatting
        DateTimeFormatter timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        java.util.function.Function<LocalDateTime, String> formatTime = dt -> dt == null ? "" : dt.format(timeFmt);
        java.util.function.Function<Long, String> formatHMS = secs -> {
            if (secs == null || secs <= 0) return "00:00:00";
            long s = secs;
            long hh = s / 3600;
            long mm = (s % 3600) / 60;
            long ss = s % 60;
            return String.format("%02d:%02d:%02d", hh, mm, ss);
        };

        // Marker for unmatched out
        final String UNMATCHED_MARKER = "--";

        // -----------------------------------------------------------------------
        // Render each employee group
        // -----------------------------------------------------------------------
        for (Map.Entry<String, List<RoomPunchSummary>> empEntry : byEmployee.entrySet()) {
            String empNo   = empEntry.getKey();
            List<RoomPunchSummary> empRows = empEntry.getValue();
            if (empRows.isEmpty()) continue;

            // Employee header row spanning all columns (bold)
            PdfPCell empHeader = new PdfPCell(new Phrase(
                    String.format("Employee %d: %s  —  %s  (%s)",
                            empSerial++,
                            empNo,
                            empRows.get(0).getName()        == null ? "" : empRows.get(0).getName(),
                            empRows.get(0).getDesignation() == null ? "" : empRows.get(0).getDesignation()),
                    empHeaderFont));
            empHeader.setColspan(headers.length);
            empHeader.setBackgroundColor(new BaseColor(245, 245, 245));
            empHeader.setPadding(6f);
            table.addCell(empHeader);

            // Employee-level expected from the first row (service sets it there)
            long empExpected = empRows.get(0).getExpectedPunch();
            overallExpectedSum += Math.max(0L, empExpected);

            // Render each room row for this employee
            int localSerial = 1;
            for (RoomPunchSummary r : empRows) {

                // S.No (employee-local)
                table.addCell(makeCell(String.valueOf(localSerial++), DATA_FONT, Element.ALIGN_CENTER));
                // Date
                table.addCell(makeCell(r.getDate() == null ? "" : r.getDate(), DATA_FONT, Element.ALIGN_CENTER));
                // Emp Code
                table.addCell(makeCell(r.getEmployeeNo() == null ? "" : r.getEmployeeNo(), DATA_FONT, Element.ALIGN_CENTER));
                // Name
                table.addCell(makeCell(r.getName() == null ? "" : r.getName(), DATA_FONT, Element.ALIGN_LEFT));
                // Designation
                table.addCell(makeCell(r.getDesignation() == null ? "" : r.getDesignation(), DATA_FONT, Element.ALIGN_LEFT));
                // Room No
                table.addCell(makeCell(r.getRoomNo() == null ? "" : r.getRoomNo(), DATA_FONT, Element.ALIGN_CENTER));
                // In HH:mm:ss
                table.addCell(makeCell(formatTime.apply(r.getFirstPunchDevice()), DATA_FONT, Element.ALIGN_CENTER));
                // Out HH:mm:ss – show UNMATCHED_MARKER when no paired Out
                String outText = r.getLastPunchDevice() == null ? UNMATCHED_MARKER : formatTime.apply(r.getLastPunchDevice());
                table.addCell(makeCell(outText, DATA_FONT, Element.ALIGN_CENTER));

                // Total Hour: exact seconds between in/out; UNMATCHED_MARKER if out missing
                String totalHourText;
                long rowSeconds = 0L;
                if (r.getFirstPunchDevice() != null && r.getLastPunchDevice() != null) {
                    rowSeconds = Duration.between(r.getFirstPunchDevice(), r.getLastPunchDevice()).getSeconds();
                    if (rowSeconds < 0) rowSeconds = 0;
                    totalHourText = formatHMS.apply(rowSeconds);
                    overallSeconds += rowSeconds;
                } else {
                    totalHourText = UNMATCHED_MARKER;
                }
                table.addCell(makeCell(totalHourText, DATA_FONT, Element.ALIGN_CENTER));

                // Actual Punch
                table.addCell(makeCell(String.valueOf(r.getActualPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // All Punch
              //  table.addCell(makeCell(String.valueOf(r.getAllPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // Expected Punch: blank when zero (per-room expected = 0)
                table.addCell(makeCell(r.getExpectedPunch() <= 0 ? "" : String.valueOf(r.getExpectedPunch()), DATA_FONT, Element.ALIGN_CENTER));
                // Interval Minutes
                table.addCell(makeCell(String.valueOf(r.getIntervalMinutes()), DATA_FONT, Element.ALIGN_CENTER));

                // Accumulate report-level totals
             //   overallAllPunch    += r.getAllPunch();
                overallActualPunch += r.getActualPunch();
            }

            // -----------------------------------------------------------------------
            // Employee totals row
            // -----------------------------------------------------------------------
           // long empAll     = empRows.stream().mapToLong(RoomPunchSummary::getAllPunch).sum();
            long empActual  = empRows.stream().mapToLong(RoomPunchSummary::getActualPunch).sum();
            long empSeconds = empRows.stream().mapToLong(r -> {
                if (r.getFirstPunchDevice() != null && r.getLastPunchDevice() != null) {
                    long s = Duration.between(r.getFirstPunchDevice(), r.getLastPunchDevice()).getSeconds();
                    return s < 0 ? 0L : s;
                }
                return 0L;
            }).sum();
            String empTotalHoursStr = empSeconds > 0 ? formatHMS.apply(empSeconds) : UNMATCHED_MARKER;

            PdfPCell empTotalsLabel = makeCell("Employee Total", empHeaderFont, Element.ALIGN_LEFT);
            empTotalsLabel.setColspan(8); // span to align totals under TotalHour/Actual/All/Expected/Interval
            table.addCell(empTotalsLabel);

            // Total Hour (employee)
            table.addCell(makeCell(empTotalHoursStr, empHeaderFont, Element.ALIGN_CENTER));
            // Actual Punch (employee)
            table.addCell(makeCell(String.valueOf(empActual), empHeaderFont, Element.ALIGN_CENTER));
            // All Punch (employee)
          //  table.addCell(makeCell(String.valueOf(empAll), empHeaderFont, Element.ALIGN_CENTER));
            // Expected Punch (employee-level, blank when zero)
            table.addCell(makeCell(empExpected <= 0 ? "" : String.valueOf(empExpected), empHeaderFont, Element.ALIGN_CENTER));
            // Interval Minutes (employee)
            table.addCell(makeCell(String.valueOf(empRows.get(0).getIntervalMinutes()), empHeaderFont, Element.ALIGN_CENTER));
        }

        // Add main table to document
        document.add(table);

        // -----------------------------------------------------------------------
        // REPORT TOTAL footer (only valid employees/rows are reflected here)
        // -----------------------------------------------------------------------
        PdfPTable footer = new PdfPTable(headers.length);
        footer.setWidthPercentage(98);
        footer.setWidths(widths);

        PdfPCell spacerCell = new PdfPCell(new Phrase(" "));
        spacerCell.setColspan(headers.length);
        spacerCell.setBorder(Rectangle.NO_BORDER);
        spacerCell.setFixedHeight(6f);
        footer.addCell(spacerCell);

        PdfPCell reportTotalLabel = makeCell("REPORT TOTAL", boldFont, Element.ALIGN_LEFT);
        reportTotalLabel.setColspan(8);
        footer.addCell(reportTotalLabel);

        // Overall totals (from accumulators — UNKNOWN and sentinel rows excluded)
        footer.addCell(makeCell(overallSeconds > 0 ? formatHMS.apply(overallSeconds) : UNMATCHED_MARKER, boldFont, Element.ALIGN_CENTER));
        footer.addCell(makeCell(String.valueOf(overallActualPunch), boldFont, Element.ALIGN_CENTER));
       // footer.addCell(makeCell(String.valueOf(overallAllPunch), boldFont, Element.ALIGN_CENTER));
        // Sum of unique employee expected slots (blank when zero)
        footer.addCell(makeCell(overallExpectedSum <= 0 ? "" : String.valueOf(overallExpectedSum), boldFont, Element.ALIGN_CENTER));
        footer.addCell(makeCell("", boldFont, Element.ALIGN_CENTER)); // Interval – blank for totals row

        document.add(footer);

        // -----------------------------------------------------------------------
        // Legend page
        // -----------------------------------------------------------------------
        document.newPage();

        Paragraph legendTitle = new Paragraph("Legend and Notes", TITLE_FONT);
        legendTitle.setAlignment(Element.ALIGN_CENTER);
        legendTitle.setSpacingAfter(8f);
        document.add(legendTitle);

        Paragraph legend = new Paragraph();
        legend.setFont(LEGEND_FONT);
        legend.setLeading(14f);
        legend.add(new Chunk("• FirstPunch / LastPunch: device times composed from date + time_from_device; displayed as HH:mm:ss.\n", LEGEND_FONT));
        legend.add(new Chunk("• Total Hour: exact sum of paired in/out durations displayed as HH:mm:ss (seconds are shown); '--' indicates no paired Out.\n", LEGEND_FONT));
        legend.add(new Chunk("• Pairing policy: after debouncing device bounces (30 seconds), timestamps are paired sequentially: (0,1), (2,3), ... A final unmatched In is shown as '--' in Out and Total Hour.\n", LEGEND_FONT));
        legend.add(new Chunk("• ActualPunch: number of valid in/out pairs counted (per pair row).\n", LEGEND_FONT));
       // legend.add(new Chunk("• AllPunch: raw swipe count inside the room (before debounce).\n", LEGEND_FONT));
        legend.add(new Chunk("• ExpectedPunch: per-room default is 0; employee-level expected slots are shown once per employee in the first row for that employee.\n", LEGEND_FONT));
        legend.add(new Chunk("• Sloting: expected slots computed using employee interval (e.g., 15 minutes) and designation overrides; a slot is fulfilled only if a paired In/Out exists whose In falls inside the slot.\n", LEGEND_FONT));
        legend.add(new Chunk("• UNKNOWN employees are excluded from this report entirely.\n", LEGEND_FONT));
        document.add(legend);

        // Designation rules table
        PdfPTable rulesTable = new PdfPTable(new float[]{1.2f, 1.0f, 3.0f});
        rulesTable.setWidthPercentage(70);
        rulesTable.setSpacingBefore(8f);

        rulesTable.addCell(makeCell("Designation", HEADER_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Interval (min)", HEADER_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Notes", HEADER_FONT, Element.ALIGN_LEFT));

        // Nurses group
        rulesTable.addCell(makeCell("Nurse; Junior Staff Nurse; Senior Staff Nurse", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("15", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Expected 32 punches per full-day duty", DATA_FONT, Element.ALIGN_LEFT));

        // Caretaker group
        rulesTable.addCell(makeCell("Caretaker; Caretaker - Intern; Caretaker-Intern", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("30", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Expected 16 punches per full-day duty", DATA_FONT, Element.ALIGN_LEFT));

        // Kitchen / Technical / Security / Maintenance
        rulesTable.addCell(makeCell("Kitchen Staff; AC Technician; Security; Maintenance Technician", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must punch all room during full-day duty", DATA_FONT, Element.ALIGN_LEFT));

        // Regional Manager
        rulesTable.addCell(makeCell("Regional Manager", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Mandatory access to all room once per day", DATA_FONT, Element.ALIGN_LEFT));

        // Senior / Executive groups
        rulesTable.addCell(makeCell("Sr Executive-Operations; Executive-Operations & Admin; Senior Executive-Diet & Nutrition", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must access all room once per day", DATA_FONT, Element.ALIGN_LEFT));

        // Physiotherapist
        rulesTable.addCell(makeCell("Physiotherapist", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("480", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must access all towers and client areas once per shift", DATA_FONT, Element.ALIGN_LEFT));

        // Intern
        rulesTable.addCell(makeCell("Intern", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("Varies", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("Must punch at least once in all client rooms during the day", DATA_FONT, Element.ALIGN_LEFT));

        // System / Admin roles
        rulesTable.addCell(makeCell("System Administrator; Executive - Wellness Coordinator; Executive-Operations", DATA_FONT, Element.ALIGN_LEFT));
        rulesTable.addCell(makeCell("1440", DATA_FONT, Element.ALIGN_CENTER));
        rulesTable.addCell(makeCell("24-hour roles; expected once per calendar day or as per policy", DATA_FONT, Element.ALIGN_LEFT));

        document.add(rulesTable);

        document.close();
        writer.close();
        out.close();

        logger.info("Generated Room Report PDF for {} at {}", date == null ? "" : date.format(DATE_FMT), location);
        return out.toByteArray();
    }


    // Staff food report


    public byte[] generateStaffFoodReportPdf(List<StaffFoodRow> rows, LocalDate date, String location) throws Exception {
        if (rows == null) rows = List.of();

        // Page and style constants (replace with your project's constants if available)
        final float PAGE_MARGIN_LEFT = 18f;
        final float PAGE_MARGIN_RIGHT = 18f;
        final float PAGE_MARGIN_TOP = 36f;
        final float PAGE_MARGIN_BOTTOM = 36f;
        final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
        final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        final Font DATA_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9);
        final BaseColor HEADER_BG_COLOR = new BaseColor(230, 230, 230);
        final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        Document document = new Document(PageSize.A4.rotate(), PAGE_MARGIN_LEFT, PAGE_MARGIN_RIGHT, PAGE_MARGIN_TOP, PAGE_MARGIN_BOTTOM);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);

        String headerText = "Staff Food Report – " + (location == null ? "ALL" : location.toUpperCase())
                + "    Date: " + (date == null ? "" : date.format(DATE_FMT));
        writer.setPageEvent(new PdfHeaderEvent(headerText, TITLE_FONT));

        document.open();

        // Title and subtitle
        Paragraph title = new Paragraph("Staff Food Report", TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(6f);
        document.add(title);
/*
        Paragraph sub = new Paragraph("Location: " + (location == null ? "ALL" : location.toUpperCase())
                + "    Date: " + (date == null ? "" : date.format(DATE_FMT)), DATA_FONT);
        sub.setAlignment(Element.ALIGN_CENTER);
        sub.setSpacingAfter(10f);
        document.add(sub);*/

        // Table headers (match SQL output)
        String[] headers = new String[]{
                "S.No", "Emp Code", "Name", "Location", "Designation", "Place Type", "Breakfast", "Lunch", "Dinner"
        };

        float[] widths = new float[]{0.8f, 1.6f, 3.0f, 2.0f, 2.6f, 1.8f, 1.0f, 1.0f, 1.0f};

        PdfPTable table = new PdfPTable(headers.length);
        table.setWidthPercentage(98);
        table.setWidths(widths);
        table.setHeaderRows(1);

        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, HEADER_FONT));
            cell.setBackgroundColor(HEADER_BG_COLOR);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPaddingTop(6f);
            cell.setPaddingBottom(6f);
            table.addCell(cell);
        }

        // Add rows
        for (StaffFoodRow r : rows) {
            table.addCell(makeCell(Optional.ofNullable(r.getsNo()).map(Object::toString).orElse(""), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getEmployeeNo() == null ? "" : r.getEmployeeNo(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getName() == null ? "" : r.getName(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getLocation() == null ? "" : r.getLocation(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getDesignation() == null ? "" : r.getDesignation(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getPlaceType() == null ? "" : r.getPlaceType(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getBreakfast() == null ? "N" : r.getBreakfast(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getLunch() == null ? "N" : r.getLunch(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getDinner() == null ? "N" : r.getDinner(), DATA_FONT, Element.ALIGN_CENTER));
        }

        document.add(table);
// inner helper method for subtable calculations


        // --- compute per-location and overall counts from the rows list ---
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

// --- Render summary tables ---


// Title for summary
     /*   Paragraph summaryTitle = new Paragraph("Location wise Summary", TITLE_FONT);
        summaryTitle.setAlignment(Element.ALIGN_CENTER);
        summaryTitle.setSpacingBefore(10f);
        summaryTitle.setSpacingAfter(6f);
        document.add(summaryTitle);

/*

// 1) Location wise Punching Count (location -> total)
        PdfPTable locTotalTable = new PdfPTable(new float[]{3f, 1f});
        locTotalTable.setWidthPercentage(50);
        locTotalTable.setSpacingBefore(6f);
        locTotalTable.setHorizontalAlignment(Element.ALIGN_LEFT);

        locTotalTable.addCell(makeHeaderCell("Location", HEADER_FONT, Element.ALIGN_LEFT));
        locTotalTable.addCell(makeHeaderCell("Total Count", HEADER_FONT, Element.ALIGN_CENTER));

        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            locTotalTable.addCell(makeCell(e.getKey(), DATA_FONT, Element.ALIGN_LEFT));
            locTotalTable.addCell(makeCell(String.valueOf(e.getValue().total), DATA_FONT, Element.ALIGN_CENTER));
        }
        locTotalTable.addCell(makeCell("Total Count", HEADER_FONT, Element.ALIGN_LEFT));
        locTotalTable.addCell(makeCell(String.valueOf(overallTotal), HEADER_FONT, Element.ALIGN_CENTER));

        document.add(locTotalTable);

*/



/*
// 2) Location Food Punching Count (location -> breakfast/lunch/dinner/total)
        PdfPTable locFoodTable = new PdfPTable(new float[]{2.2f, 1f, 1f, 1f, 1f});
        locFoodTable.setWidthPercentage(80);
        locFoodTable.setSpacingBefore(10f);
        locFoodTable.setHorizontalAlignment(Element.ALIGN_LEFT);
*//*
        locFoodTable.addCell(makeHeaderCell("Location", HEADER_FONT, Element.ALIGN_LEFT));
        locFoodTable.addCell(makeHeaderCell("Breakfast", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Lunch", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Dinner", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Total", HEADER_FONT, Element.ALIGN_CENTER)); *//*

        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            LocationCounts lc = e.getValue();
            locFoodTable.addCell(makeCell(e.getKey(), DATA_FONT, Element.ALIGN_LEFT));
            locFoodTable.addCell(makeCell(String.valueOf(lc.breakfast), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.lunch), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.dinner), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.total), DATA_FONT, Element.ALIGN_CENTER));
        }

        locFoodTable.addCell(makeCell("Total Count", HEADER_FONT, Element.ALIGN_LEFT));
        locFoodTable.addCell(makeCell(String.valueOf(overallBreakfast), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallLunch), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallDinner), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallTotal), HEADER_FONT, Element.ALIGN_CENTER));

        document.add(locFoodTable);*/
        // --- 3) Single location summary table (Breakfast / Lunch / Dinner / Total) — last ---
        String[] locHeaders = new String[]{"Location", "Breakfast", "Lunch", "Dinner", "Total"};
        PdfPTable locFoodTable = new PdfPTable(locHeaders.length);
        locFoodTable.setWidthPercentage(70);
        locFoodTable.setSpacingBefore(6f);
        locFoodTable.setHorizontalAlignment(Element.ALIGN_LEFT);
        locFoodTable.setWidths(new float[]{3f, 1.2f, 1.2f, 1.2f, 1.2f});

        for (String h : locHeaders) {
            PdfPCell cell = new PdfPCell(new Phrase(h, HEADER_FONT));
            cell.setBackgroundColor(HEADER_BG_COLOR);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setPaddingTop(6f);
            cell.setPaddingBottom(6f);
            locFoodTable.addCell(cell);
        }

        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            String loc = e.getKey();
            LocationCounts lc = e.getValue();
            locFoodTable.addCell(makeCell(loc, DATA_FONT, Element.ALIGN_LEFT));
            locFoodTable.addCell(makeCell(String.valueOf(lc.breakfast), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.lunch), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.dinner), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.total), DATA_FONT, Element.ALIGN_CENTER));
        }

        // Add overall totals row (Breakfast / Lunch / Dinner / Total)
        locFoodTable.addCell(makeCell("Total Count", HEADER_FONT, Element.ALIGN_LEFT));
        locFoodTable.addCell(makeCell(String.valueOf(overallBreakfast), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallLunch), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallDinner), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallTotal), HEADER_FONT, Element.ALIGN_CENTER));

        document.add(locFoodTable);
// 3) Location Conclusions
        Paragraph conclusionsTitle = new Paragraph("Location Conclusions", HEADER_FONT);
        conclusionsTitle.setSpacingBefore(8f);
        conclusionsTitle.setSpacingAfter(4f);
        document.add(conclusionsTitle);

        Paragraph conclusions = new Paragraph();
        conclusions.setFont(DATA_FONT);
        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            LocationCounts lc = e.getValue();
            String line = String.format("%s: Breakfast %d, Lunch %d, Dinner %d — Total %d",
                    e.getKey(), lc.breakfast, lc.lunch, lc.dinner, lc.total);
            conclusions.add(new Chunk(line + "\n", DATA_FONT));
        }
        document.add(conclusions);
        //document.add(table);

        // Legend page
        // document.newPage();
        Paragraph legendTitle = new Paragraph("Legend", TITLE_FONT);
        legendTitle.setAlignment(Element.ALIGN_CENTER);
        legendTitle.setSpacingAfter(8f);
        document.add(legendTitle);

        Paragraph legend = new Paragraph();
        legend.setFont(DATA_FONT);
        legend.setLeading(14f);
        legend.add("Breakfast: 06:00–10:00\n");
        legend.add("Lunch: 12:00–15:00\n");
        legend.add("Dinner: 19:00–22:00\n");
        legend.add("\nNote: Report shows Y/N if employee had at least one swipe in the meal window at a Dining place.");
        document.add(legend);

        document.close();
        writer.close();
        out.close();

        return out.toByteArray();
    }


    // client report

    public byte[] generateClientFoodReportPdf(List<StaffFoodRow> rows, LocalDate date, String location) throws Exception {
        if (rows == null) rows = List.of();

        // Page and style constants
        final float PAGE_MARGIN_LEFT = 18f;
        final float PAGE_MARGIN_RIGHT = 18f;
        final float PAGE_MARGIN_TOP = 36f;
        final float PAGE_MARGIN_BOTTOM = 36f;
        final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
        final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        final Font DATA_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9);
        final BaseColor HEADER_BG_COLOR = new BaseColor(230, 230, 230);
        final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        Document document = new Document(PageSize.A4.rotate(), PAGE_MARGIN_LEFT, PAGE_MARGIN_RIGHT, PAGE_MARGIN_TOP, PAGE_MARGIN_BOTTOM);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);

        String headerText = "Client Food Report – " + (location == null ? "ALL" : location.toUpperCase())
                + "    Date: " + (date == null ? "" : date.format(DATE_FMT));
        writer.setPageEvent(new PdfHeaderEvent(headerText, TITLE_FONT));

        document.open();

        // Title and subtitle
        Paragraph title = new Paragraph("Client Food Report", TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(6f);
        document.add(title);

        Paragraph sub = new Paragraph("Location: " + (location == null ? "ALL" : location.toUpperCase())
                + "    Date: " + (date == null ? "" : date.format(DATE_FMT)), DATA_FONT);
        sub.setAlignment(Element.ALIGN_CENTER);
        sub.setSpacingAfter(10f);
        document.add(sub);

        // Table headers (match SELECT order used in repository)
        String[] headers = new String[]{
                "S.No", "Emp Code", "Name", "Location", "Place Type", "Designation", "Breakfast", "Lunch", "Dinner"
        };

        float[] widths = new float[]{0.8f, 1.6f, 3.0f, 2.0f, 2.0f, 2.6f, 1.0f, 1.0f, 1.0f};

        PdfPTable table = new PdfPTable(headers.length);
        table.setWidthPercentage(98);
        table.setWidths(widths);
        table.setHeaderRows(1);

        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, HEADER_FONT));
            cell.setBackgroundColor(HEADER_BG_COLOR);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPaddingTop(6f);
            cell.setPaddingBottom(6f);
            table.addCell(cell);
        }

        // Add rows
        int sNo = 1;
        for (StaffFoodRow r : rows) {
            table.addCell(makeCell(String.valueOf(sNo++), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getEmployeeNo() == null ? "" : r.getEmployeeNo(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getName() == null ? "" : r.getName(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getLocation() == null ? "" : r.getLocation(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getPlaceType() == null ? "" : r.getPlaceType(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getDesignation() == null ? "" : r.getDesignation(), DATA_FONT, Element.ALIGN_LEFT));
            table.addCell(makeCell(r.getBreakfast() == null ? "N" : r.getBreakfast(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getLunch() == null ? "N" : r.getLunch(), DATA_FONT, Element.ALIGN_CENTER));
            table.addCell(makeCell(r.getDinner() == null ? "N" : r.getDinner(), DATA_FONT, Element.ALIGN_CENTER));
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

        // --- Render summary tables ---
        Paragraph summaryTitle = new Paragraph("Location wise Summary", TITLE_FONT);
        summaryTitle.setAlignment(Element.ALIGN_CENTER);
        summaryTitle.setSpacingBefore(10f);
        summaryTitle.setSpacingAfter(6f);
        document.add(summaryTitle);

        // 1) Location total counts
        PdfPTable locTotalTable = new PdfPTable(new float[]{3f, 1f});
        locTotalTable.setWidthPercentage(50);
        locTotalTable.setSpacingBefore(6f);
        locTotalTable.setHorizontalAlignment(Element.ALIGN_LEFT);

        locTotalTable.addCell(makeHeaderCell("Location", HEADER_FONT, Element.ALIGN_LEFT));
        locTotalTable.addCell(makeHeaderCell("Total Count", HEADER_FONT, Element.ALIGN_CENTER));

        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            locTotalTable.addCell(makeCell(e.getKey(), DATA_FONT, Element.ALIGN_LEFT));
            locTotalTable.addCell(makeCell(String.valueOf(e.getValue().total), DATA_FONT, Element.ALIGN_CENTER));
        }
        locTotalTable.addCell(makeCell("Total Count", HEADER_FONT, Element.ALIGN_LEFT));
        locTotalTable.addCell(makeCell(String.valueOf(overallTotal), HEADER_FONT, Element.ALIGN_CENTER));

        document.add(locTotalTable);

        // 2) Location Food Punching Count
        PdfPTable locFoodTable = new PdfPTable(new float[]{2.2f, 1f, 1f, 1f, 1f});
        locFoodTable.setWidthPercentage(80);
        locFoodTable.setSpacingBefore(10f);
        locFoodTable.setHorizontalAlignment(Element.ALIGN_LEFT);

        locFoodTable.addCell(makeHeaderCell("Location", HEADER_FONT, Element.ALIGN_LEFT));
        locFoodTable.addCell(makeHeaderCell("Breakfast", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Lunch", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Dinner", HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeHeaderCell("Total", HEADER_FONT, Element.ALIGN_CENTER));

        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            LocationCounts lc = e.getValue();
            locFoodTable.addCell(makeCell(e.getKey(), DATA_FONT, Element.ALIGN_LEFT));
            locFoodTable.addCell(makeCell(String.valueOf(lc.breakfast), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.lunch), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.dinner), DATA_FONT, Element.ALIGN_CENTER));
            locFoodTable.addCell(makeCell(String.valueOf(lc.total), DATA_FONT, Element.ALIGN_CENTER));
        }

        locFoodTable.addCell(makeCell("Total Count", HEADER_FONT, Element.ALIGN_LEFT));
        locFoodTable.addCell(makeCell(String.valueOf(overallBreakfast), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallLunch), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallDinner), HEADER_FONT, Element.ALIGN_CENTER));
        locFoodTable.addCell(makeCell(String.valueOf(overallTotal), HEADER_FONT, Element.ALIGN_CENTER));

        document.add(locFoodTable);

        // 3) Location Conclusions
        Paragraph conclusionsTitle = new Paragraph("Location Conclusions", HEADER_FONT);
        conclusionsTitle.setSpacingBefore(8f);
        conclusionsTitle.setSpacingAfter(4f);
        document.add(conclusionsTitle);

        Paragraph conclusions = new Paragraph();
        conclusions.setFont(DATA_FONT);
        for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
            LocationCounts lc = e.getValue();
            String line = String.format("%s: Breakfast %d, Lunch %d, Dinner %d — Total %d",
                    e.getKey(), lc.breakfast, lc.lunch, lc.dinner, lc.total);
            conclusions.add(new Chunk(line + "\n", DATA_FONT));
        }
        document.add(conclusions);

        // Add main table after summaries
        document.add(table);

        // Legend page
        document.newPage();
        Paragraph legendTitle = new Paragraph("Legend", TITLE_FONT);
        legendTitle.setAlignment(Element.ALIGN_CENTER);
        legendTitle.setSpacingAfter(8f);
        document.add(legendTitle);

        Paragraph legend = new Paragraph();
        legend.setFont(DATA_FONT);
        legend.setLeading(14f);
        legend.add("Breakfast: 06:00–10:00\n");
        legend.add("Lunch: 12:00–15:00\n");
        legend.add("Dinner: 19:00–22:00\n");
        legend.add("\nNote: Report shows Y/N if employee had at least one swipe in the meal window at a Dining place.");
        document.add(legend);

        document.close();
        writer.close();
        out.close();

        return out.toByteArray();
    }


    /* ---------- helper methods  below for room report ---------- */


    private String formatTime(LocalDateTime dt) {
        if (dt == null) return "";
        return dt.format(TIME_FMT);
    }





    // ============================================================================
// ADD THIS METHOD INTO PdfReportGenerator.java (same pattern as
// generateTowerSummaryPdf — reuses makeCell, safeString, TOTAL_FONT,
// HEADER_FONT, DATA_FONT, BASE_FONT_SIZE, LEGEND_FONT, PdfHeaderEvent,
// LineSeparator already defined in this class)
// ============================================================================

    public byte[] generateDesignationRoomReportPdf(
            List<DesignationRoomSummary> rows,
            LocalDate fromDate,
            LocalDate toDate,
            String location,
            String designation) throws Exception {

        if (rows == null) rows = List.of();
        logger.info("generateDesignationRoomReportPdf -> location='{}' designation='{}' from={} to={} rows={}",
                location, designation, fromDate, toDate, rows.size());

        Document document = new Document(PageSize.A4.rotate(), 20, 20, 20, 20);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        String formattedFrom = fromDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String formattedTo   = toDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String dateText      = fromDate.equals(toDate) ? formattedFrom : formattedFrom + " to " + formattedTo;
        String displayLoc    = (location == null || location.isBlank()) ? "All" : location;
        String displayDesig  = (designation == null || designation.isBlank()) ? "All" : designation;

        String headerText = "Designation Room Visit Report – " + displayDesig + " – " + displayLoc + " – " + dateText;

        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(new PdfHeaderEvent(headerText, TITLE_FONT));
        document.open();

        // ── Columns ────────────────────────────────────────────────────────
        // Only the fields a manager needs to read — nothing internal.
        // "Visit Status" replaces deviation/underPunched/overPunched/extraPunch.
        List<String> columns = Arrays.asList(
                "S.No", "Designation", "Employee ID", "Name",
                "Room", "Tower", "Visits Made", "Expected Visits",
                "Missing Visits", "First Entry", "Last Entry", "Visit Status");

        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(97);
        table.setSpacingBefore(180f);
        table.setWidths(new float[]{
                0.7f, 2.2f, 1.3f, 2.4f,
                1.2f, 0.8f, 1.1f, 1.2f,
                1.2f, 1.2f, 1.2f, 1.8f});

        for (String h : columns) {
            PdfPCell cell = new PdfPCell(new Phrase(h, HEADER_FONT));
            cell.setBackgroundColor(new BaseColor(220, 220, 220));
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(3f);
            cell.setBorderWidthBottom(1f);
            table.addCell(cell);
        }
        table.setHeaderRows(1);

        // ── Accumulators ───────────────────────────────────────────────────
        long totalVisits   = 0;
        long totalExpected = 0;
        long totalMissing  = 0;
        long metCount      = 0;
        long shortCount    = 0;
        long notVisited    = 0;

        // ── Status colors ──────────────────────────────────────────────────
        //   Met          → green background, white text
        //   Short by N   → red background, white text
        //   Not Visited  → dark gray background, white text
        BaseColor GREEN    = new BaseColor(34, 139, 34);
        BaseColor RED      = new BaseColor(200, 50, 50);
        BaseColor DARKGRAY = new BaseColor(90, 90, 90);

        for (DesignationRoomSummary r : rows) {
            totalVisits   += r.getPunchCount();
            totalExpected += r.getExpectedPunch();
            totalMissing  += r.getMissingPunch();

            String visitStatus = r.getVisitStatus();
            BaseColor statusColor;
            if ("Met".equals(visitStatus)) {
                statusColor = GREEN;
                metCount++;
            } else if ("Not Visited".equals(visitStatus)) {
                statusColor = DARKGRAY;
                notVisited++;
            } else {
                statusColor = RED;   // "Short by N visit(s)"
                shortCount++;
            }

            // data rows (no red/green on the whole row — only Status cell is colored)
            Font rowFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE);
            rowFont.setColor(new BaseColor(60, 60, 60));

            table.addCell(makeCell(String.valueOf(r.getsNo()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getDesignation()), rowFont, Element.ALIGN_LEFT));
            table.addCell(makeCell(safeString(r.getEmployeeId()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getEmployeeName()), rowFont, Element.ALIGN_LEFT));
            table.addCell(makeCell(safeString(r.getRoomNumber()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getTower()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(r.getPunchCount()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(r.getExpectedPunch()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(String.valueOf(r.getMissingPunch()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getFirstPunch()), rowFont, Element.ALIGN_CENTER));
            table.addCell(makeCell(safeString(r.getLastPunch()), rowFont, Element.ALIGN_CENTER));

            // Visit Status cell — colored background + white text
            Font statusFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE, Font.BOLD, BaseColor.WHITE);
            PdfPCell statusCell = new PdfPCell(new Phrase(visitStatus, statusFont));
            statusCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            statusCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            statusCell.setBackgroundColor(statusColor);
            statusCell.setPadding(3f);
            table.addCell(statusCell);
        }

        if (rows.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase(
                    "No data found for " + displayDesig + " at " + displayLoc + " on " + dateText, DATA_FONT));
            empty.setColspan(columns.size());
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8f);
            table.addCell(empty);
        }

        // ── Totals row ─────────────────────────────────────────────────────
        List<Object> totals = Arrays.asList(
                "", "", "", "Total",
                "", "", totalVisits, totalExpected,
                totalMissing, "", "", "");
        for (Object v : totals) {
            String text = v == null ? "" : String.valueOf(v);
            PdfPCell cell = new PdfPCell(new Phrase(text, TOTAL_FONT));
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setBackgroundColor(BaseColor.YELLOW);
            cell.setPadding(3f);
            table.addCell(cell);
        }

        document.add(table);

        // ── Summary headline (plain English, right under the table) ────────
        Paragraph headline = new Paragraph();
        headline.setSpacingBefore(8f);
        Font boldFont = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE, Font.BOLD);
        headline.add(new Chunk(
                String.format("Summary: %d room record(s) — %d Met  |  %d Short on visits  |  %d Not Visited",
                        rows.size(), metCount, shortCount, notVisited), boldFont));
        document.add(headline);

        // ── Separator + Legend ─────────────────────────────────────────────
        LineSeparator sep = new LineSeparator();
        sep.setOffset(-2);
        sep.setLineColor(BaseColor.DARK_GRAY);
        document.add(sep);

        Paragraph legend = new Paragraph();
        legend.setSpacingBefore(10f);
        legend.setAlignment(Element.ALIGN_LEFT);

        Font boldLegend  = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE, Font.BOLD);
        Font greenFont   = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD, GREEN);
        Font redFont     = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD, RED);
        Font grayFont    = new Font(Font.FontFamily.HELVETICA, BASE_FONT_SIZE - 1, Font.BOLD, DARKGRAY);

        legend.add(new Chunk("How to read this report:\n\n", boldLegend));

        legend.add(new Chunk("• Visits Made", LEGEND_FONT));
        legend.add(new Chunk(" = number of times this employee's RFID card was swiped in that room during the selected period.\n", LEGEND_FONT));
        legend.add(new Chunk("  A doctor visiting 3 different rooms will appear as 3 separate rows — one row per room.\n\n", LEGEND_FONT));

        legend.add(new Chunk("• Expected Visits", LEGEND_FONT));
        legend.add(new Chunk(" = how many times this designation is required to check into a room, based on the designation's\n", LEGEND_FONT));
        legend.add(new Chunk("  interval rule. Example: Duty Medical Officer interval = 480 min → 3 expected visits per day.\n\n", LEGEND_FONT));

        legend.add(new Chunk("• Missing Visits", LEGEND_FONT));
        legend.add(new Chunk(" = Expected − Visits Made (0 means fully met).\n\n", LEGEND_FONT));

        legend.add(new Chunk("• Visit Status:\n", LEGEND_FONT));
        legend.add(new Chunk("   Met", greenFont));
        legend.add(new Chunk(" — visited the room the expected number of times or more. No action needed.\n", LEGEND_FONT));
        legend.add(new Chunk("   Short by N visit(s)", redFont));
        legend.add(new Chunk(" — visited fewer times than expected. Missing Visits column shows how many are missing.\n", LEGEND_FONT));
        legend.add(new Chunk("   Not Visited", grayFont));
        legend.add(new Chunk(" — no swipe recorded for this employee in this room during the period.\n", LEGEND_FONT));

        document.add(legend);

        document.close();
        logger.info("✅ generateDesignationRoomReportPdf done: {} rows, location={}, designation={}", rows.size(), displayLoc, displayDesig);
        return out.toByteArray();
    }
}


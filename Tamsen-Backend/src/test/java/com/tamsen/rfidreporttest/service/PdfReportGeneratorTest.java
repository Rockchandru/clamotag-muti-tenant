/*package com.tamsen.rfidreporttest.service;


import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.service.PdfReportGenerator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PdfReportGeneratorTest {

    private PdfReportGenerator pdfReportGenerator;

    @BeforeEach
    void setUp() {
        pdfReportGenerator = new PdfReportGenerator();

        // Inject tower mappings manually for test
        pdfReportGenerator.mvlTowers = "A,B,C,D,E";
        pdfReportGenerator.coimbatoreTowers = "A,B,C,D,E";
        pdfReportGenerator.kochiTowers = "A,B,C,D,E";
        pdfReportGenerator.pallavaramTowers = "A,B,C,D,E";
        pdfReportGenerator.neelankaraiTowers = "A,B,C,D,E";
        pdfReportGenerator.perungudiTowers = "A,B,C,D,E";
        pdfReportGenerator.arumbakkamTowers = "A,B,C,D,E";
        pdfReportGenerator.whitefieldTowers = "A,B,C,D,E";
        pdfReportGenerator.KsvTowers = "A,B,C,D,E";
      //  pdfReportGenerator.kasavanahalliTowers = "A,B,C,D,E";
        pdfReportGenerator.hyderabadTowers = "A,B,C,D,E";

        pdfReportGenerator.init();
    }

    // ---------------- PDF Generation ----------------
   /* @Test
    void testGenerateTowerSummaryPdf_createsValidPdf() throws Exception {
        EmployeeFloorSummary summary = new EmployeeFloorSummary(
                1, "E001", "John Doe", "Nurse",
                5L, 3L, 2L, 0L, 1L,
                11L, 0L, 10L, 12L
        );

        List<EmployeeFloorSummary> summaries = List.of(summary);

        byte[] pdfBytes = pdfReportGenerator.generateTowerSummaryPdf(
                summaries, LocalDate.of(2025, 11, 20), "MVL"
        );

        assertNotNull(pdfBytes, "PDF bytes should not be null");
        assertTrue(pdfBytes.length > 100, "PDF should have content");
        String header = new String(pdfBytes, 0, 4);
        assertEquals("%PDF", header, "Generated file should be a PDF");
    }

    // ---------------- Utility Methods ----------------
    @Test
    void testCsvToListHandlesNullAndBlank() {
        assertEquals(List.of("A","B","C","D","E"), pdfReportGenerator.csvToList(null));
        assertEquals(List.of("A","B","C","D","E"), pdfReportGenerator.csvToList(""));
        assertEquals(List.of("A","B","C"), pdfReportGenerator.csvToList("A,B,C"));
    }
*/


/*
    @Test
    void testBuildDynamicWidths() {
        List<String> columns = new ArrayList<>(Arrays.asList("S.No","Employee ID","Name","Designation"));
        columns.addAll(List.of("A","B","C"));
        columns.addAll(List.of("Expected Punch","Total Punch","Missing Punch","Repeated Punch"));

        float[] widths = pdfReportGenerator.buildDynamicWidths(columns, 3);

        assertEquals(columns.size(), widths.length);
        assertEquals(1.1f, widths[0]);
        assertEquals(2.0f, widths[1]);
        assertEquals(4.0f, widths[2]);
        assertEquals(3.5f, widths[3]);
        assertEquals(1.0f, widths[4]); // tower A
        assertEquals(2.0f, widths[7]); // Expected
    }

    @Test
    void testAddTowerTotalUpdatesCorrectly() {
        Map<String, Long> totals = new HashMap<>();
        totals.put("A", 5L);
        pdfReportGenerator.addTowerTotal(totals, "A", 3L);
        assertEquals(8L, totals.get("A"));

        pdfReportGenerator.addTowerTotal(totals, "A", null);
        assertEquals(8L, totals.get("A")); // unchanged
    }

    @Test
    void testAddTowerTotalIgnoresMissingTower() {
        Map<String, Long> totals = new HashMap<>();
        totals.put("A", 5L);
        pdfReportGenerator.addTowerTotal(totals, "B", 3L); // tower B not present
        assertFalse(totals.containsKey("B"));
    }}
/*
    @Test
    void testGetTowerValueReturnsCorrectCounts() {
        EmployeeFloorSummary summary = new EmployeeFloorSummary(
                1, "E001", "John Doe", "Nurse",
                5L, 3L, 2L, 1L, 0L,
                11L, 0L, 10L, 12L
        );

        assertEquals(5L, pdfReportGenerator.getTowerValue(summary, "A"));
        assertEquals(3L, pdfReportGenerator.getTowerValue(summary, "B"));
        assertEquals(2L, pdfReportGenerator.getTowerValue(summary, "C"));
        assertEquals(1L, pdfReportGenerator.getTowerValue(summary, "D"));
        assertEquals(0L, pdfReportGenerator.getTowerValue(summary, "E"));
        assertEquals(0L, pdfReportGenerator.getTowerValue(summary, "Z")); // unknown tower
    }
}
*/
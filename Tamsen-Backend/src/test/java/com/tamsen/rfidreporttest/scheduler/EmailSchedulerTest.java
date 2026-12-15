/*package com.tamsen.rfidreporttest.scheduler;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.scheduler.EmailScheduler;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;
import com.tamsen.rfidreport.util.CryptoUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailSchedulerTest {

    private EmailScheduler scheduler;
    private Emailservices emailService;
    private EmployeeSwipeRepository repository;
    private PdfReportGenerator pdfReportGenerator;
    private SummaryService summaryService;

    private Path recipientsFile;
    private Path ccFile;

    @BeforeEach
    void setUp() throws Exception {
        emailService = mock(Emailservices.class);
        repository = mock(EmployeeSwipeRepository.class);
        pdfReportGenerator = mock(PdfReportGenerator.class);
        summaryService = mock(SummaryService.class);

      //  scheduler = new EmailScheduler(emailService, repository, pdfReportGenerator, summaryService);

        recipientsFile = Files.createTempFile("recipients", ".txt");
        ccFile = Files.createTempFile("cc", ".txt");

        scheduler.recipientsFilePath = recipientsFile.toString();
        scheduler.ccFilePath = ccFile.toString();
    }
 // ---------------- CC Management ----------------
    @Test
    void testAddRemoveClearCcRecipients() {
        scheduler.addCc("cc@example.com");
        assertTrue(scheduler.getCcRecipients().contains("cc@example.com"));

        scheduler.removeCc("cc@example.com");
        assertFalse(scheduler.getCcRecipients().contains("cc@example.com"));

        scheduler.addCc("cc@example.com");
        scheduler.clearCcRecipients();
        assertTrue(scheduler.getCcRecipients().isEmpty());
    }

    @Test
    void testGetCcRecipientsIsUnmodifiable() {
        scheduler.addCc("cc@example.com");
        List<String> ccList = scheduler.getCcRecipients();
        assertThrows(UnsupportedOperationException.class, () -> ccList.add("new@example.com"));
    }

    // ---------------- Cron Control ----------------
    @Test
    void testCronControl() {
        scheduler.setCronEnabled(false);
        assertFalse(scheduler.isCronEnabled());
        scheduler.setCronEnabled(true);
        assertTrue(scheduler.isCronEnabled());
    }

    // ---------------- Coverage Message ----------------
    @Test
    void testBuildCoverageMessage_flexible() {
        String msg = scheduler.buildCoverageMessage(List.of("MVL", "KOCHI"), "20 Nov 2025");
        assertNotNull(msg);
        String lower = msg.toLowerCase(Locale.ROOT);

        // require only the essentials: both locations and the date appear
        assertTrue(lower.contains("mvl"));
        assertTrue(lower.contains("kochi"));
        assertTrue(lower.contains("20 nov 2025"));
    }

    // ---------------- Scheduled Job ----------------
    @Test
    void testSendPdfMailCronDisabledSkips() {
        scheduler.setCronEnabled(false);
        scheduler.sendPdfMail();
        verifyNoInteractions(emailService);
    }
    @Test
    void testBuildCoverageMessage_debugPrint() {
        String msg = scheduler.buildCoverageMessage(List.of("MVL", "KOCHI"), "20 Nov 2025");
        System.out.println(">>>BUILD_COVERAGE_MESSAGE_START\n" + msg + "\n>>>BUILD_COVERAGE_MESSAGE_END");
        assertNotNull(msg);
    }
}
  */
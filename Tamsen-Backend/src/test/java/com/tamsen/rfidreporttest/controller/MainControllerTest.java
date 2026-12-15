/*package com.tamsen.rfidreporttest.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.controller.MainController;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.scheduler.EmailScheduler;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import java.util.*;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = TamsenRfidApplication.class)
@AutoConfigureMockMvc
class MainControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean private EmployeeSwipeRepository repository;
    @MockBean private SummaryService summaryService;
    @MockBean private PdfReportGenerator pdfReportGenerator;
    @MockBean private Emailservices emailService;
    @MockBean private EmailScheduler scheduler;

    @BeforeEach
    void setUp() {
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationToMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationCcMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getCcRecipients()).thenReturn(Collections.emptyList());
        when(scheduler.buildCoverageMessage(anyList(), anyString())).thenReturn("Coverage message");

        doNothing().when(emailService).sendWithAttachments(
                any(String[].class),
                any(String[].class),
                anyString(),
                anyString(),
                any(Map.class)
        );

        when(scheduler.addCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.addToForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeToForLocation(anyString(), anyString())).thenReturn(true);
    }
*/
    // ---------------- Recipients ----------------
 // ---------------- Recipients ----------------

/*
    @Test
    void testAddRecipientValid() throws Exception {
        when(scheduler.addToForLocation(eq("MVL"), eq("user@example.com"))).thenReturn(true);

        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "user@example.com").param("location", "MVL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient user@example.com assigned")));

        verify(scheduler).addToForLocation("MVL", "user@example.com");
    }
    @Test
    void testAddRecipientInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "invalid").param("location", "MVL"))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).addToForLocation(anyString(), anyString());
    }

    @Test
    void testRemoveRecipientValid() throws Exception {
        when(scheduler.removeToForLocation(eq("MVL"), eq("user@example.com"))).thenReturn(true);

        mockMvc.perform(delete("/api/recipients/remove").with(csrf())
                .param("location", "MVL").param("email", "user@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient removed")));

        verify(scheduler).removeToForLocation("MVL", "user@example.com");
    }
    @Test
    void testRemoveRecipientInvalidLocation() throws Exception {
        mockMvc.perform(delete("/api/recipients/remove").with(csrf())
                .param("location", "").param("email", "user@example.com"))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).removeToForLocation(anyString(), anyString());
    }

    @Test
    void testListRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));

        mockMvc.perform(get("/api/recipients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL").value("user@example.com"));
    }
    @Test
    void testClearRecipients() throws Exception {
        mockMvc.perform(delete("/api/recipients/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All recipients cleared")));
        verify(scheduler).clearRecipients();
    }
    // ---------------- CC Management ----------------
    @Test
    void testAddCcValid() throws Exception {
        mockMvc.perform(post("/api/cc/add").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC recipient")));
        verify(scheduler).addCc("cc@example.com");
    }

    @Test
    void testRemoveCc() throws Exception {
        mockMvc.perform(delete("/api/cc/remove").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC recipient")));
        verify(scheduler).removeCc("cc@example.com");
    }

    @Test
    void testClearAllCcRecipients() throws Exception {
        mockMvc.perform(delete("/api/cc/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All CC recipients have been removed")));
        verify(scheduler).clearCcRecipients();
    }

    @Test
    void testListCcRecipients() throws Exception {
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/cc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("cc@example.com"));
    }

    // ---------------- Location-specific CCs ----------------
    @Test
    void testAddLocationCcValid() throws Exception {
        when(scheduler.addCcForLocation(eq("MVL"), anyString())).thenReturn(true);

        mockMvc.perform(post("/api/cc/locations/add").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC kavya@example.com for location MVL")));
    }

    @Test
    void testRemoveLocationCc() throws Exception {
        when(scheduler.removeCcForLocation(eq("MVL"), eq("kavya@example.com"))).thenReturn(true);

        mockMvc.perform(delete("/api/cc/locations/remove").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC kavya@example.com for location MVL")));
    }

    @Test
    void testClearLocationCcInvalid() throws Exception {
        mockMvc.perform(delete("/api/cc/locations/clear").with(csrf())
                .param("location", ""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testListLocationCcs() throws Exception {
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));

        mockMvc.perform(get("/api/cc/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Combined View ----------------
    @Test
    void testGetAllRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));
        when(scheduler.getLocationToMap()).thenReturn(Map.of("MVL", List.of("user@example.com")));
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipients_legacy.MVL").value("user@example.com"))
                .andExpect(jsonPath("$.recipients_multi.MVL[0]").value("user@example.com"))
                .andExpect(jsonPath("$.ccGlobal[0]").value("cc@example.com"))
                .andExpect(jsonPath("$.ccLocations.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Manual Send ----------------
    @Test
    void testSendSummaryReportNoRecipientsConfigured() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationToMap()).thenReturn(Collections.emptyMap());

        mockMvc.perform(post("/api/summary/send").with(csrf()).param("date", "2025-11-20"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().string(containsString("No recipients configured")));
    }

    @Test
    void testSendSummaryReportNoRecipientsMatched() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));
        when(scheduler.getLocationToMap()).thenReturn(Collections.emptyMap());

        mockMvc.perform(post("/api/summary/send").with(csrf())
                .param("date", "2025-11-20").param("locationsCsv", "UNKNOWN"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(containsString("No recipients matched")));
    }

    // ---------------- Cron Toggle ----------------
    @Test
    void testToggleCronEnable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job enabled")));
        verify(scheduler).setCronEnabled(true);
    }

    @Test
    void testToggleCronDisable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "false"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job disabled")));
        verify(scheduler).setCronEnabled(false);
    }

    // ---------------- Email Status ----------------
    @Test
    void testGetEmailStatusSuccess() throws Exception {
        when(emailService.getQuotaStatus()).thenReturn("5/100 emails sent today.");

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5/100 emails sent today")));
    }

    @Test
    void testGetEmailStatusFailure() throws Exception {
        when(emailService.getQuotaStatus()).thenThrow(new RuntimeException("Service down"));

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Unable to fetch email status: Service down")));
    }
}
		











        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		
        		/*package com.tamsen.rfidreporttest.controller;
//package com.tamsen.rfidreport.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import com.tamsen.rfidreport.controller.MainController;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.scheduler.EmailScheduler;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import java.util.*;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
//@WebMvcTest(controllers = MainController.class, excludeAutoConfiguration = SecurityAutoConfiguration.class)
@SpringBootTest(classes = com.tamsen.rfidreport.TamsenRfidApplication.class)
@AutoConfigureMockMvc
//@WebMvcTest(controllers = MainController.class, excludeAutoConfiguration = SecurityAutoConfiguration.class)
class MainControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean private EmployeeSwipeRepository repository;
    @MockBean private SummaryService summaryService;
    @MockBean private PdfReportGenerator pdfReportGenerator;
    @MockBean private Emailservices emailService;
    @MockBean private EmailScheduler scheduler;

    @BeforeEach
    void setUp() {
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationToMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationCcMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getCcRecipients()).thenReturn(Collections.emptyList());
        when(scheduler.buildCoverageMessage(anyList(), anyString())).thenReturn("Coverage message");

        doNothing().when(emailService).sendWithAttachments(
                (String[]) any(String[].class),
                (String[]) any(String[].class),
                anyString(),
                anyString(),
                (Map<String, byte[]>) any(Map.class)
        );

        when(scheduler.addCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.addToForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeToForLocation(anyString(), anyString())).thenReturn(true);
    }

    // ---------------- Recipients endpoints ----------------
    @Test
    void testAddRecipientValid() throws Exception {
        when(scheduler.addToForLocation(eq("MVL"), eq("user@example.com"))).thenReturn(true);

        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "user@example.com").param("location", "MVL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient user@example.com assigned")));

        verify(scheduler).addToForLocation("MVL", "user@example.com");
    }

    @Test
    void testAddRecipientInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "invalid").param("location", "MVL"))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).addToForLocation(anyString(), anyString());
    }

    @Test
    void testRemoveRecipientValid() throws Exception {
        when(scheduler.removeToForLocation(eq("MVL"), anyString())).thenReturn(true);

        mockMvc.perform(delete("/api/recipients/remove").with(csrf()).param("location", "MVL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient removed")));

        verify(scheduler).removeToForLocation("MVL", anyString());
    }

    @Test
    void testRemoveRecipientInvalidLocation() throws Exception {
        mockMvc.perform(delete("/api/recipients/remove").with(csrf()).param("location", ""))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).removeToForLocation(anyString(), anyString());
    }

    @Test
    void testListRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));

        mockMvc.perform(get("/api/recipients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL").value("user@example.com"));
    }

    @Test
    void testClearRecipients() throws Exception {
        mockMvc.perform(delete("/api/recipients/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All recipients cleared")));
        verify(scheduler).clearRecipients();
    }

    // ---------------- CC Management ----------------
    @Test
    void testAddCcValid() throws Exception {
        mockMvc.perform(post("/api/cc/add").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC recipient")));
        verify(scheduler).addCc("cc@example.com");
    }

    @Test
    void testRemoveCc() throws Exception {
        mockMvc.perform(delete("/api/cc/remove").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC recipient")));
        verify(scheduler).removeCc("cc@example.com");
    }

    @Test
    void testClearAllCcRecipients() throws Exception {
        mockMvc.perform(delete("/api/cc/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All CC recipients have been removed")));
        verify(scheduler).clearCcRecipients();
    }

    @Test
    void testListCcRecipients() throws Exception {
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/cc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("cc@example.com"));
    }

    // ---------------- Location-specific CCs ----------------
    @Test
    void testAddLocationCcValid() throws Exception {
        when(scheduler.addCcForLocation(eq("MVL"), anyString())).thenReturn(true);

        mockMvc.perform(post("/api/cc/locations/add").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC kavya@example.com for location MVL")));
    }

    @Test
    void testRemoveLocationCc() throws Exception {
        when(scheduler.removeCcForLocation(eq("MVL"), eq("kavya@example.com"))).thenReturn(true);

        mockMvc.perform(delete("/api/cc/locations/remove").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC kavya@example.com for location MVL")));
    }

    @Test
    void testClearLocationCcInvalid() throws Exception {
        mockMvc.perform(delete("/api/cc/locations/clear").with(csrf())
                .param("location", ""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testListLocationCcs() throws Exception {
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));

        mockMvc.perform(get("/api/cc/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Combined View ----------------
    @Test
    void testGetAllRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));
        when(scheduler.getLocationToMap()).thenReturn(Map.of("MVL", List.of("user@example.com")));
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipients_legacy.MVL").value("user@example.com"))
                .andExpect(jsonPath("$.recipients_multi.MVL[0]").value("user@example.com"))
                .andExpect(jsonPath("$.ccGlobal[0]").value("cc@example.com"))
                .andExpect(jsonPath("$.ccLocations.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Manual Send ----------------
    @Test
    void testSendSummaryReportNoRecipientsConfigured() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());

        mockMvc.perform(post("/api/summary/send").with(csrf()).param("date", "2025-11-20"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().string(containsString("No recipients configured")));
    }

    @Test
    void testSendSummaryReportNoRecipientsMatched() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));

        mockMvc.perform(post("/api/summary/send").with(csrf())
                .param("date", "2025-11-20").param("locationsCsv", "UNKNOWN"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(containsString("No recipients matched")));
    }

    // ---------------- Cron Toggle ----------------
    @Test
    void testToggleCronEnable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job enabled")));
        verify(scheduler).setCronEnabled(true);
    }

    @Test
    void testToggleCronDisable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "false"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job disabled")));
        verify(scheduler).setCronEnabled(false);
    }

    // ---------------- Email Status ----------------
    @Test
    void testGetEmailStatusSuccess() throws Exception {
        when(emailService.getQuotaStatus()).thenReturn("5/100 emails sent today.");

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5/100 emails sent today")));
    }

    @Test
    void testGetEmailStatusFailure() throws Exception {
        when(emailService.getQuotaStatus()).thenThrow(new RuntimeException("Service down"));

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Unable to fetch email status: Service down")));
    }
}

















/*package controller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import com.tamsen.rfidreport.TamsenRfidApplication;
import com.tamsen.rfidreport.controller.MainController;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.scheduler.EmailScheduler;
import com.tamsen.rfidreport.service.Emailservices;
import com.tamsen.rfidreport.service.PdfReportGenerator;
import com.tamsen.rfidreport.service.SummaryService;

import java.util.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Focused controller test that loads only MainController and mocks dependencies.
 */

//@SpringBootTest(classes = TamsenRfidApplication.class)
/*@WebMvcTest(controllers = MainController.class, excludeAutoConfiguration = SecurityAutoConfiguration.class)
@SpringBootTest(classes = TamsenRfidApplication.class)
@AutoConfigureMockMvc
class MainControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean private EmployeeSwipeRepository repository;
    @MockBean private SummaryService summaryService;
    @MockBean private PdfReportGenerator pdfReportGenerator;
    @MockBean private Emailservices emailService;
    @MockBean private EmailScheduler scheduler;
    @BeforeEach
    void setUp() {
        // default stubs used by many tests
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationToMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getLocationCcMap()).thenReturn(Collections.emptyMap());
        when(scheduler.getCcRecipients()).thenReturn(Collections.emptyList());
        when(scheduler.buildCoverageMessage(anyList(), anyString())).thenReturn("Coverage message");

        // email send no-op
        doNothing().when(emailService).sendWithAttachments(
                (String[]) any(String[].class),
                (String[]) any(String[].class),
                anyString(),
                anyString(),
                (Map<String, byte[]>) any(Map.class)
        );

        // scheduler boolean ops
        when(scheduler.addCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeCcForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.addToForLocation(anyString(), anyString())).thenReturn(true);
        when(scheduler.removeToForLocation(anyString(), anyString())).thenReturn(true);
    }

    // ---------------- Recipients endpoints ----------------
    @Test
    void testAddRecipientValid() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(new HashMap<>());
        // mock the actual method your EmailScheduler exposes
        when(scheduler.addToForLocation(eq("MVL"), eq("user@example.com"))).thenReturn(true);

        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "user@example.com").param("location", "MVL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient user@example.com assigned")));

        // verify the actual method was called
        verify(scheduler).addToForLocation("MVL", "user@example.com");
    }

    @Test
    void testAddRecipientInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/recipients/add").with(csrf())
                .param("email", "invalid").param("location", "MVL"))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).addToForLocation(anyString(), anyString());
    }

    @Test
    void testRemoveRecipientValid() throws Exception {
        // mock the actual remove method your EmailScheduler exposes
        when(scheduler.removeToForLocation(eq("MVL"), anyString())).thenReturn(true);
        // the controller earlier called removeRecipientForLocation which delegates to scheduler.removeRecipientForLocation.
        // In your MainControllerTest you should ensure the controller's delete mapping calls scheduler.removeRecipientForLocation.
        // If your controller delegates to scheduler.removeRecipientForLocation, mock that too. Otherwise, verify the scheduler call below.
        // Here we mock and verify removeToForLocation because EmailScheduler exposes that method.
        mockMvc.perform(delete("/api/recipients/remove").with(csrf()).param("location", "MVL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recipient removed")));

        verify(scheduler).removeToForLocation("MVL", anyString());
    }

    @Test
    void testRemoveRecipientInvalidLocation() throws Exception {
        mockMvc.perform(delete("/api/recipients/remove").with(csrf()).param("location", ""))
                .andExpect(status().isBadRequest());
        verify(scheduler, never()).removeToForLocation(anyString(), anyString());
    }

    @Test
    void testListRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));

        mockMvc.perform(get("/api/recipients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL").value("user@example.com"));
    }

    @Test
    void testClearRecipients() throws Exception {
        mockMvc.perform(delete("/api/recipients/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All recipients cleared")));
        verify(scheduler).clearRecipients();
    }

    // ---------------- CC Management ----------------

    @Test
    void testAddCcValid() throws Exception {
        when(scheduler.getCcRecipients()).thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/cc/add").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC recipient")));
        verify(scheduler).addCc("cc@example.com");
    }

    @Test
    void testRemoveCc() throws Exception {
        mockMvc.perform(delete("/api/cc/remove").with(csrf()).param("email", "cc@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC recipient")));
        verify(scheduler).removeCc("cc@example.com");
    }

    @Test
    void testClearAllCcRecipients() throws Exception {
        mockMvc.perform(delete("/api/cc/clear").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All CC recipients have been removed")));
        verify(scheduler).clearCcRecipients();
    }

    @Test
    void testListCcRecipients() throws Exception {
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/cc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("cc@example.com"));
    }

    // ---------------- Location-specific CCs ----------------

    @Test
    void testAddLocationCcDuplicate() throws Exception {
        when(scheduler.addCcForLocation(eq("MVL"), anyString())).thenReturn(false);

        mockMvc.perform(post("/api/cc/locations/add").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CC already exists for location")));
    }

    @Test
    void testAddLocationCcValid() throws Exception {
        when(scheduler.addCcForLocation(eq("MVL"), anyString())).thenReturn(true);

        mockMvc.perform(post("/api/cc/locations/add").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Added CC kavya@example.com for location MVL")));
    }

    @Test
    void testRemoveLocationCc() throws Exception {
        when(scheduler.removeCcForLocation(eq("MVL"), eq("kavya@example.com"))).thenReturn(true);

        mockMvc.perform(delete("/api/cc/locations/remove").with(csrf())
                .param("location", "MVL").param("email", "kavya@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Removed CC kavya@example.com for location MVL")));
    }

    @Test
    void testClearLocationCcInvalid() throws Exception {
        mockMvc.perform(delete("/api/cc/locations/clear").with(csrf())
                .param("location", ""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testListLocationCcs() throws Exception {
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));

        mockMvc.perform(get("/api/cc/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Combined View ----------------

    @Test
    void testGetAllRecipients() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));
        when(scheduler.getLocationToMap()).thenReturn(Map.of("MVL", List.of("user@example.com")));
        when(scheduler.getLocationCcMap()).thenReturn(Map.of("MVL", List.of("kavya@example.com")));
        when(scheduler.getCcRecipients()).thenReturn(List.of("cc@example.com"));

        mockMvc.perform(get("/api/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipients_legacy.MVL").value("user@example.com"))
                .andExpect(jsonPath("$.recipients_multi.MVL[0]").value("user@example.com"))
                .andExpect(jsonPath("$.ccGlobal[0]").value("cc@example.com"))
                .andExpect(jsonPath("$.ccLocations.MVL[0]").value("kavya@example.com"));
    }

    // ---------------- Manual Send ----------------

    @Test
    void testSendSummaryReportNoRecipientsConfigured() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Collections.emptyMap());

        mockMvc.perform(post("/api/summary/send").with(csrf()).param("date", "2025-11-20"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().string(containsString("No recipients configured")));
    }

    @Test
    void testSendSummaryReportNoRecipientsMatched() throws Exception {
        when(scheduler.getLocationRecipientMap()).thenReturn(Map.of("MVL", "user@example.com"));

        mockMvc.perform(post("/api/summary/send").with(csrf())
                .param("date", "2025-11-20").param("locationsCsv", "UNKNOWN"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(containsString("No recipients matched")));
    }


    // ---------------- Cron Toggle ----------------

    @Test
    void testToggleCronEnable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job enabled")));
        verify(scheduler).setCronEnabled(true);
    }

    @Test
    void testToggleCronDisable() throws Exception {
        mockMvc.perform(post("/api/cron/toggle").with(csrf()).param("enable", "false"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cron job disabled")));
        verify(scheduler).setCronEnabled(false);
    }

    // ---------------- Email Status ----------------

    @Test
    void testGetEmailStatusSuccess() throws Exception {
        when(emailService.getQuotaStatus()).thenReturn("5/100 emails sent today.");

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5/100 emails sent today")));
    }

    @Test
    void testGetEmailStatusFailure() throws Exception {
        when(emailService.getQuotaStatus()).thenThrow(new RuntimeException("Service down"));

        mockMvc.perform(get("/api/email/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Unable to fetch email status: Service down")));
    }
}

*/










































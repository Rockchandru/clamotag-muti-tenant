/*package com.tamsen.rfidreporttest.service;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import com.tamsen.rfidreport.service.EmailQuotaTracker;
import com.tamsen.rfidreport.service.Emailservices;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailservicesTest {

    private RestTemplate restTemplate;
    private EmailQuotaTracker quotaTracker;
    private Emailservices emailservices;

    @BeforeEach
    void setUp() {
        restTemplate = mock(RestTemplate.class);
        quotaTracker = mock(EmailQuotaTracker.class);

        emailservices = new Emailservices(restTemplate);
        emailservices.quotaTracker = quotaTracker;
        emailservices.setTestMode(true); // prevent exceptions from propagating
        emailservices.apiKey = "dummyKey";
        emailservices.apiUrl = "http://dummyurl.com/send";
    }

    // ---------------- Utility ----------------
    @Test
    void testIsValidEmail() {
        assertTrue(emailservices.isValidEmail("user@example.com"));
        assertFalse(emailservices.isValidEmail("invalid-email"));
        assertFalse(emailservices.isValidEmail(null));
    }

    @Test
    void testGetQuotaStatusDelegatesToTracker() {
        when(quotaTracker.getStatus()).thenReturn("5/100 emails sent today.");
        assertEquals("5/100 emails sent today.", emailservices.getQuotaStatus());
    }

    // ---------------- sendWithAttachment ----------------
    @Test
    void testSendWithAttachmentDelegatesToSendWithAttachments() {
        byte[] pdf = "dummy".getBytes();
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("OK", HttpStatus.OK));

        emailservices.sendWithAttachment(
                new String[]{"user@example.com"},
                new String[]{"cc@example.com"},
                "Subject",
                "Body",
                pdf,
                "file.pdf"
        );

        verify(restTemplate, times(1)).postForEntity(eq("http://dummyurl.com/send"), any(HttpEntity.class), eq(String.class));
    }

    // ---------------- sendWithAttachments ----------------
    @Test
    void testSendWithAttachmentsValidFlow() {
        byte[] pdf = "dummy".getBytes();
        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put("file.pdf", pdf);

        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("OK", HttpStatus.OK));

        emailservices.sendWithAttachments(
                new String[]{"user@example.com"},
                new String[]{"cc@example.com"},
                "Subject",
                "Body",
                attachments
        );

        verify(quotaTracker, times(1)).increment();
    }

    @Test
    void testSendWithAttachmentsInvalidRecipientStops() {
        emailservices.sendWithAttachments(
                new String[]{"invalid-email"},
                null,
                "Subject",
                "Body",
                null
        );
        verify(restTemplate, never()).postForEntity(anyString(), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void testSendWithAttachmentsNoRecipients() {
        emailservices.sendWithAttachments(
                new String[]{},
                null,
                "Subject",
                "Body",
                null
        );
        verify(restTemplate, never()).postForEntity(anyString(), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void testSendWithAttachmentsHandlesForbiddenException() {
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN, "Forbidden"));

        assertDoesNotThrow(() -> emailservices.sendWithAttachments(
                new String[]{"user@example.com"},
                null,
                "Subject",
                "Body",
                null
        ));
    }


    @Test
    void testSendWithAttachmentsHandlesHttpStatusCodeException() {
        HttpStatusCodeException ex = new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad Request");
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenThrow(ex);

        assertDoesNotThrow(() -> emailservices.sendWithAttachments(
                new String[]{"user@example.com"},
                null,
                "Subject",
                "Body",
                null
        ));
    }

    @Test
    void testSendWithAttachmentsHandlesUnexpectedException() {
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new RuntimeException("Unexpected"));

        assertDoesNotThrow(() -> emailservices.sendWithAttachments(
                new String[]{"user@example.com"},
                null,
                "Subject",
                "Body",
                null
        ));
    }

    @Test
    void testPayloadContainsAttachments() {
        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put("file.pdf", "content".getBytes());

        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>("OK", HttpStatus.OK));

        emailservices.sendWithAttachments(
                new String[]{"user@example.com"},
                null,
                "Subject",
                "Body",
                attachments
        );

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq("http://dummyurl.com/send"), captor.capture(), eq(String.class));
        String json = (String) captor.getValue().getBody();
        assertTrue(json.contains("\"attachments\""));
        assertTrue(json.contains("\"name\":\"file.pdf\""));
    }
}

*/
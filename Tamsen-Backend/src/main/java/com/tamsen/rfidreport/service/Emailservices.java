package com.tamsen.rfidreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.Base64;


@Service
public class Emailservices {

    @Autowired
    public EmailQuotaTracker quotaTracker;

    private static final Logger logger = LoggerFactory.getLogger(Emailservices.class);

    private final RestTemplate restTemplate;
    private boolean testMode = false;

    @Value("${zeptomail.api.key}")
    public String apiKey;

    @Value("${zeptomail.api.url}")
    public String apiUrl;

    public Emailservices(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public void setTestMode(boolean testMode) {
        this.testMode = testMode;
    }

    public String getQuotaStatus() {
        return quotaTracker.getStatus();
    }

    public boolean isValidEmail(String email) {
        return email != null && email.matches(".+@.+\\..+");
    }

    // Backward-compatible overloads

    public void sendWithAttachment(String[] to, String[] cc, String subject, String body, byte[] pdfBytes, String filename) {
        Map<String, byte[]> attachments = new LinkedHashMap<>();
        attachments.put(filename, pdfBytes);
        sendWithAttachments(to == null ? null : Arrays.asList(to),
                            cc == null ? null : Arrays.asList(cc),
                            subject, body, attachments);
    }

    public void sendWithAttachments(String[] to, String[] cc, String subject, String body, Map<String, byte[]> attachments) {
        sendWithAttachments(to == null ? null : Arrays.asList(to),
                            cc == null ? null : Arrays.asList(cc),
                            subject, body, attachments);
    }

    /**
     * Primary method that preserves input order for TO and CC lists.
     *
     * @param to          ordered list of TO addresses (first element is primary)
     * @param cc          ordered list of CC addresses (may be null/empty)
     * @param subject     subject text
     * @param body        HTML body
     * @param attachments map of filename -> bytes
     */
    public void sendWithAttachments(List<String> to, List<String> cc, String subject, String body, Map<String, byte[]> attachments) {
        try {
            // Validate recipients (preserve order during validation)
            if (to == null || to.isEmpty()) {
                logger.warn("❌ No TO recipients provided");
                if (!testMode) throw new IllegalArgumentException("No TO recipients provided");
                return;
            }
            for (String email : to) {
                if (!isValidEmail(email)) {
                    logger.warn("⚠️ Invalid TO email address: {}", email);
                    if (!testMode) throw new IllegalArgumentException("Invalid TO email: " + email);
                    return;
                }
            }
            if (cc != null) {
                for (String email : cc) {
                    if (!isValidEmail(email)) {
                        logger.warn("⚠️ Invalid CC email address: {}", email);
                        if (!testMode) throw new IllegalArgumentException("Invalid CC email: " + email);
                        return;
                    }
                }
            }

            // Build attachments payload array (preserve iteration order from Map)
            
            
            List<Map<String, Object>> attachmentList = new ArrayList<>();
            if (attachments != null && !attachments.isEmpty()) {
                for (Map.Entry<String, byte[]> entry : attachments.entrySet()) {
                    String filename = entry.getKey();
                    byte[] content = entry.getValue();
                    if (filename == null || filename.isBlank() || content == null) {
                        logger.warn("⚠️ Skipping invalid attachment entry: {}", filename);
                        continue;
                    }
                    String encoded = Base64.getEncoder().encodeToString(content);
                    Map<String, Object> att = new HashMap<>();
                    att.put("name", filename);
                    att.put("mime_type", "application/pdf");
                    att.put("content", encoded);
                    attachmentList.add(att);
                }
            }

            logger.info("📤 Sending email TO: {} | CC: {} | Subject: {} | Attachments: {}",
                    to, cc == null ? "[]" : cc, subject, attachmentList.size());

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));
            headers.set("Authorization", "Zoho-enczapikey " + apiKey);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("from", Map.of("address", "info@tamsen.in", "name", "Tamsen Support Team"));

            // Build "to" array preserving provided order
            List<Map<String, Object>> toList = new ArrayList<>();
            for (String email : to) {
                // ZeptoMail schema: list of recipient objects; keep order as-is
                toList.add(Map.of("email_address", Map.of("address", email)));
            }
            payload.put("to", toList);

            // Build "cc" array preserving provided order
            List<Map<String, Object>> ccList = new ArrayList<>();
            if (cc != null) {
                for (String email : cc) {
                    ccList.add(Map.of("email_address", Map.of("address", email)));
                }
            }
            payload.put("cc", ccList);

            payload.put("subject", subject);
            payload.put("htmlbody", body);
            
            

            // Attachments (ZeptoMail expects an array)
            payload.put("attachments", attachmentList.toArray(new Object[0]));

            ObjectMapper mapper = new ObjectMapper();
            String rawJson = mapper.writeValueAsString(payload);
            logger.debug("📤 Raw JSON payload: {}", rawJson);

            HttpEntity<String> request = new HttpEntity<>(rawJson, headers);
            ResponseEntity<String> response = restTemplate.postForEntity(apiUrl, request, String.class);

            logger.info("✅ ZeptoMail response: {}", response.getBody());
            quotaTracker.increment();
            logger.info("📊 Email usage today: {}", quotaTracker.getSentToday());

        } catch (HttpClientErrorException.Forbidden e) {
            String responseBody = e.getResponseBodyAsString();
            if (responseBody != null && (responseBody.contains("Trial mail sending limit exceeded") || responseBody.contains("Per day limit exhausted"))) {
                logger.error("🚫 ZeptoMail trial quota exceeded or per-day limit exhausted.");
            } else {
                logger.error("❌ Forbidden error: {}", responseBody);
            }
            if (!testMode) throw new RuntimeException("ZeptoMail quota exceeded or access denied.");
        } catch (HttpStatusCodeException e) {
            logger.error("❌ Email sending failed: {} : {}", e.getStatusCode(), e.getResponseBodyAsString());
            if (!testMode) throw new RuntimeException(e);
        } catch (Exception e) {
            logger.error("❌ Unexpected error sending email: {}", e.getMessage(), e);
            if (!testMode) throw new RuntimeException(e);
        }
        
        logger.info("EMAILSERVICE ENTER: subject='{}' to={} attachments={}", subject, to, attachments == null ? "[]" : attachments.keySet());

     // Defensive: detect mixed-location attachments by filename pattern and reject
     if (attachments != null && !attachments.isEmpty()) {
         Set<String> locs = new LinkedHashSet<>();
         for (String name : attachments.keySet()) {
             if (name == null) continue;
             String[] parts = name.split("_");
             if (parts.length >= 3) locs.add(parts[2].toUpperCase(Locale.ROOT));
             else locs.add("UNKNOWN");
         }
         if (locs.size() > 1) {
             logger.error("❌ Mixed-location attachments detected: {}. Rejecting send for subject={}", locs, subject);
             if (!testMode) throw new IllegalArgumentException("Attachments contain multiple locations: " + locs);
             return;
         }
     }

    }
}



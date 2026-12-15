package com.tamsen.rfidreport.util;

import com.tamsen.rfidreport.repository.CertificateRepository;
import com.tamsen.rfidreport.repository.RegistrationRepository;
import com.tamsen.rfidreport.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Year;

/**
 * Centralised sequential code generation.
 *
 * Session Code    : SES-2026-00001
 * Registration ID : REG-1001  (starts at 1001, global sequence)
 * Certificate No  : CERT-2026-00001
 *
 * All methods are synchronized to prevent race conditions under
 * concurrent requests. For high-volume deployments, replace with
 * a DB sequence or Redis counter.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CodeGeneratorUtil {

    private final SessionRepository sessionRepository;
    private final RegistrationRepository registrationRepository;
    private final CertificateRepository certificateRepository;

    /**
     * BUG FIX #3: generateSessionCode — loop until we find a code that does not
     * exist in the DB. This handles gaps (deleted sessions) and concurrent inserts.
     */
    public synchronized String generateSessionCode() {
        int year   = Year.now().getValue();
        long count = sessionRepository.count() + 1;
        String code = String.format("SES-%d-%05d", year, count);
        while (sessionRepository.existsBySessionCode(code)) {
            count++;
            code = String.format("SES-%d-%05d", year, count);
        }
        log.debug("[CODE_GEN] Session code generated: {}", code);
        return code;
    }

    /**
     * BUG FIX #3: generateRegistrationCode — use count()+1000 as base,
     * loop if there is a collision (handles re-runs and gaps).
     */
    public synchronized String generateRegistrationCode() {
        long base = registrationRepository.count() + 1001;
        String code = "REG-" + base;
        // Simple collision loop — REG codes are just display labels,
        // uniqueness is enforced by the DB unique constraint on the column.
        // If a collision occurs (very rare), increment until clear.
        while (registrationRepository.existsById(base - 1000)) {
            base++;
            code = "REG-" + base;
        }
        log.debug("[CODE_GEN] Registration code: {}", code);
        return code;
    }

    /**
     * Generates the next certificate number: CERT-{YEAR}-{5-digit-seq}.
     * Reads the most recently inserted certificate and increments its sequence.
     * If no certificates exist yet, starts at 00001.
     */
    public synchronized String generateCertificateNumber() {
        int year = Year.now().getValue();
        var latest = certificateRepository.findLatestCertificate(PageRequest.of(0, 1));
        long next = 1;
        if (!latest.isEmpty()) {
            String lastNum = latest.get(0).getCertificateNumber();
            try {
                // Format: CERT-2026-00001 → split on "-" → parts[2] = "00001"
                String[] parts = lastNum.split("-");
                next = Long.parseLong(parts[2]) + 1;
            } catch (Exception e) {
                // Fall back to total count + 1 if parsing fails
                next = certificateRepository.count() + 1;
                log.warn("[CODE_GEN] Could not parse cert number '{}', falling back to count", lastNum);
            }
        }
        String num = String.format("CERT-%d-%05d", year, next);
        log.debug("[CODE_GEN] Certificate number generated: {}", num);
        return num;
    }
}

/*package com.tamsen.rfidreporttest.util;

import org.junit.jupiter.api.Test;

import com.tamsen.rfidreport.util.CryptoUtil;

import java.security.GeneralSecurityException;

import static org.junit.jupiter.api.Assertions.*;

class CryptoUtilTest {

    @Test
    void testEncryptDecryptRoundTrip() throws Exception {
        String original = "HelloWorld123!";
        String encrypted = CryptoUtil.encrypt(original);
        assertNotNull(encrypted);
        assertNotEquals(original, encrypted);
        String decrypted = CryptoUtil.decrypt(encrypted);
        assertEquals(original, decrypted);
    }

    @Test
    void testDecryptInvalidDataThrowsException() {
        String invalidCiphertext = "NotBase64@@@";
        assertThrows(GeneralSecurityException.class, () -> CryptoUtil.decrypt(invalidCiphertext));
    }

    @Test
    void testEncryptDecryptEmptyString() throws Exception {
        String encrypted = CryptoUtil.encrypt("");
        String decrypted = CryptoUtil.decrypt(encrypted);
        assertEquals("", decrypted);
    }

    @Test
    void testEncryptProducesBase64Output() throws Exception {
        String encrypted = CryptoUtil.encrypt("TestMessage");
        assertTrue(encrypted.matches("^[A-Za-z0-9+/=]+$"));
    }
}


/*package util;

import com.tamsen.rfidreport.util.CryptoUtil;
import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;

import static org.junit.jupiter.api.Assertions.*;

class CryptoUtilTest {

    @Test
    void testEncryptDecrypt_roundTrip() throws Exception {
        String original = "test@example.com";
        String encrypted = CryptoUtil.encrypt(original);
        String decrypted = CryptoUtil.decrypt(encrypted);

        assertNotNull(encrypted);
        assertNotEquals(original, encrypted, "Encrypted text should differ from original");
        assertEquals(original, decrypted, "Decrypted text should match original");
    }

    @Test
    void testEncrypt_outputIsBase64() throws Exception {
        String encrypted = CryptoUtil.encrypt("hello");
        assertTrue(encrypted.matches("^[A-Za-z0-9+/=]+={0,2}$"), "Encrypted output should be Base64");
    }

    @Test
    void testDecrypt_invalidBase64ThrowsException() {
        assertThrows(GeneralSecurityException.class, () -> {
            CryptoUtil.decrypt("%%%INVALID%%%"); // not valid Base64
        });
    }

    @Test
    void testDecrypt_wrongKeyOrCorruptedDataThrowsException() {
        assertThrows(GeneralSecurityException.class, () -> {
            String encrypted = CryptoUtil.encrypt("secure");
            // Corrupt the Base64 string to break the cipher
            String corrupted = encrypted.substring(0, encrypted.length() - 4) + "ABCD";
            CryptoUtil.decrypt(corrupted);
        });
    }
}
*/
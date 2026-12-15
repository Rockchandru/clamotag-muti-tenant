package com.tamsen.rfidreport.util;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

public class CryptoUtil {
    private static final String SECRET_KEY = "MySuperSecretKey"; // 16-char for AES-128
    private static final String ALGORITHM = "AES";

    private static SecretKeySpec getKey() {
        return new SecretKeySpec(SECRET_KEY.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public static String encrypt(String data) throws GeneralSecurityException {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, getKey());
            byte[] encrypted = cipher.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new GeneralSecurityException("Encryption failed", e);
        }
    }

    public static String decrypt(String encryptedData) throws GeneralSecurityException {
        try {
            byte[] decoded = Base64.getDecoder().decode(encryptedData);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, getKey());
            byte[] decrypted = cipher.doFinal(decoded);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new GeneralSecurityException("Decryption failed", e); // ✅ always throw
        }
    }
}

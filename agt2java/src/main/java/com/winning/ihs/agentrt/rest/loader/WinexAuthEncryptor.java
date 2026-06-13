package com.winning.ihs.agentrt.rest.loader;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * WiNEX Portal confusion_login 凭据加密，与 MDT {@code winexEncrypt.ts} / Portal encryption.ts 一致。
 * <ul>
 *   <li>用户名：trim → AES-ECB</li>
 *   <li>密码：反转 → Base64 → AES-ECB</li>
 * </ul>
 */
public final class WinexAuthEncryptor {

    private static final String AES_KEY = "A991B63F50D4F70E";
    private static final String TRANSFORMATION = "AES/ECB/PKCS5Padding";

    private WinexAuthEncryptor() {}

    public static String encryptUsername(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return aesEncrypt(raw.trim());
    }

    public static String encryptPassword(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String reversed = new StringBuilder(raw).reverse().toString();
        String base64 = Base64.getEncoder().encodeToString(reversed.getBytes(StandardCharsets.UTF_8));
        return aesEncrypt(base64);
    }

    public static String resolveUsername(String value, boolean plaintextCredentials) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return plaintextCredentials ? encryptUsername(value) : value.trim();
    }

    public static String resolvePassword(String value, boolean plaintextCredentials) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return plaintextCredentials ? encryptPassword(value) : value;
    }

    private static String aesEncrypt(String plain) {
        try {
            SecretKeySpec key = new SecretKeySpec(AES_KEY.getBytes(StandardCharsets.UTF_8), "AES");
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new IllegalStateException("WinEX auth encrypt failed: " + e.getMessage(), e);
        }
    }
}

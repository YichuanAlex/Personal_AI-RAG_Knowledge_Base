package com.winning.ihs.agentrt.asset.bundle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/** 文件内容 SHA-256 校验和（hex）。 */
public final class BundleChecksum {

    private BundleChecksum() {}

    public static String calculateChecksum(String filePath) {
        try {
            Path path = Path.of(filePath);
            if (!Files.isRegularFile(path)) {
                return "";
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(Files.readAllBytes(path));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}

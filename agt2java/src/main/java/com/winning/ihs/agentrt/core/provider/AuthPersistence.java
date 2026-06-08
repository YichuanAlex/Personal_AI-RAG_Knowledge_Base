package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

/**
    * Provider 认证持久化 — 将 AuthState 序列化到 provider-auth.json 文件
    * 从 ProviderAuthManager 提取出来的独立持久化逻辑类
 */
class AuthPersistence {

    private static final Logger log = LoggerFactory.getLogger(AuthPersistence.class);

    private final Map<String, ProviderAuthManager.AuthState> authStates;
    private final Path authFilePath;

    AuthPersistence(Map<String, ProviderAuthManager.AuthState> authStates, Path authFilePath) {
        this.authStates = authStates;
        this.authFilePath = authFilePath;
    }

    void persistAuth() {
        try {
            Path parent = authFilePath.getParent();
            if (parent != null && !Files.exists(parent)) Files.createDirectories(parent);

            StringBuilder sb = new StringBuilder("{\n");
            boolean first = true;
            for (Map.Entry<String, ProviderAuthManager.AuthState> entry : authStates.entrySet()) {
                if (!first) sb.append(",\n");
                ProviderAuthManager.AuthState s = entry.getValue();
                sb.append("  \"").append(entry.getKey()).append("\": {");
                sb.append("\"accessToken\":\"").append(s.accessToken != null ? s.accessToken : "").append("\",");
                sb.append("\"refreshToken\":\"").append(s.refreshToken != null ? s.refreshToken : "").append("\",");
                sb.append("\"expiresAt\":\"").append(s.expiresAt != null ? s.expiresAt.toString() : "").append("\",");
                sb.append("\"scope\":\"").append(s.scope != null ? s.scope : "").append("\",");
                sb.append("\"authMethod\":\"").append(s.authMethod != null ? s.authMethod : "").append("\"}");
                first = false;
            }
            sb.append("\n}");
            Files.writeString(authFilePath, sb.toString());
        } catch (IOException e) {
            log.warn("Failed to persist auth: {}", e.getMessage());
        }
    }

    void loadPersistedAuth() {
        if (!Files.exists(authFilePath)) return;
        try {
            String content = Files.readString(authFilePath);
            int i = 0;
            while (i < content.length()) {
                int keyStart = content.indexOf('"', i);
                if (keyStart < 0) break;
                int keyEnd = content.indexOf('"', keyStart + 1);
                if (keyEnd < 0) break;
                String key = content.substring(keyStart + 1, keyEnd);

                int objStart = content.indexOf('{', keyEnd);
                if (objStart < 0) break;
                int objEnd = content.indexOf('}', objStart);
                if (objEnd < 0) break;
                String objContent = content.substring(objStart + 1, objEnd);

                ProviderAuthManager.AuthState state = new ProviderAuthManager.AuthState();
                state.accessToken = extractJsonString(objContent, "accessToken");
                state.refreshToken = extractJsonString(objContent, "refreshToken");
                String expiresAtStr = extractJsonString(objContent, "expiresAt");
                if (expiresAtStr != null && !expiresAtStr.isEmpty()) {
                    try { state.expiresAt = Instant.parse(expiresAtStr); } catch (Exception ignored) {}
                }
                state.scope = extractJsonString(objContent, "scope");
                state.authMethod = extractJsonString(objContent, "authMethod");
                authStates.put(key, state);
                i = objEnd + 1;
            }
        } catch (IOException e) {
            log.warn("Failed to load auth: {}", e.getMessage());
        }
    }

    static String extractJsonString(String json, String key) {
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx < 0) return null;
        int colonIdx = json.indexOf(':', idx + pattern.length());
        if (colonIdx < 0) return null;
        int startQuote = json.indexOf('"', colonIdx + 1);
        if (startQuote < 0) return null;
        int endQuote = json.indexOf('"', startQuote + 1);
        if (endQuote < 0) return null;
        String value = json.substring(startQuote + 1, endQuote);
        return value.isEmpty() ? null : value;
    }
}
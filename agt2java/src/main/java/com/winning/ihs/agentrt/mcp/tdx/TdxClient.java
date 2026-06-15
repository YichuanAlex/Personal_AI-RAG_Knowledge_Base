package com.winning.ihs.agentrt.mcp.tdx;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 通达信 HTTP 客户端 — 使用 java.net.HttpURLConnection，无需额外 web 依赖。
 */
public class TdxClient {

    private static final ObjectMapper OM = new ObjectMapper();
    private final TdxRuntimeConfig config;

    public TdxClient() {
        this(TdxConfig.getInstance());
    }

    TdxClient(TdxRuntimeConfig config) {
        this.config = config;
    }

    // ===== Headers =====

    Map<String, String> apiHeaders() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        if (config.apiKey() != null) h.put("token", config.apiKey());
        return h;
    }

    Map<String, String> wendaHeaders() {
        Map<String, String> h = new LinkedHashMap<>();
        String auth = config.wendaAuth();
        if (auth != null) {
            if (auth.toLowerCase().startsWith("tdx-auth ")) {
                h.put("Tdx-Auth", auth.substring("tdx-auth ".length()).trim());
            } else {
                h.put("Tdx-Auth", auth);
            }
        }
        if (config.apiKey() != null) h.put("token", config.apiKey());
        return h;
    }

    // ===== POST / GET =====

    Map<String, Object> postEntry(String entry, Object body) {
        return postEntry(entry, body, null);
    }

    Map<String, Object> postEntry(String entry, Object body, String overrideEndpoint) {
        String base = (overrideEndpoint != null && !overrideEndpoint.isBlank()) ? overrideEndpoint : config.apiEndpoint();
        String url = base + "?Entry=" + URLEncoder.encode(entry, StandardCharsets.UTF_8);
        return doPost(url, body, apiHeaders());
    }

    Map<String, Object> postJson(String url, Object body, Map<String, String> headers) {
        return doPost(url, body, headers);
    }

    Map<String, Object> getText(String url, Map<String, String> headers) {
        return doGet(url, headers);
    }

    // ===== HTTP 实现 =====

    private Map<String, Object> doPost(String url, Object body, Map<String, String> headers) {
        long start = System.currentTimeMillis();
        try {
            HttpURLConnection conn = (HttpURLConnection) new java.net.URI(url).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(config.timeoutSec() * 1000);
            conn.setReadTimeout(config.timeoutSec() * 1000);
            headers.forEach(conn::setRequestProperty);
            byte[] bodyBytes = OM.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
            conn.getOutputStream().write(bodyBytes);
            int status = conn.getResponseCode();
            String text = readResponse(conn);
            int elapsed = (int) (System.currentTimeMillis() - start);
            return wrapResult(status, text, url, elapsed);
        } catch (Exception e) {
            int elapsed = (int) (System.currentTimeMillis() - start);
            return Map.of("ok", false, "error", e.getMessage(), "url", url, "elapsed_ms", elapsed);
        }
    }

    private Map<String, Object> doGet(String url, Map<String, String> headers) {
        long start = System.currentTimeMillis();
        try {
            HttpURLConnection conn = (HttpURLConnection) new java.net.URI(url).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(config.timeoutSec() * 1000);
            conn.setReadTimeout(config.timeoutSec() * 1000);
            headers.forEach(conn::setRequestProperty);
            int status = conn.getResponseCode();
            String text = readResponse(conn);
            int elapsed = (int) (System.currentTimeMillis() - start);
            return wrapResult(status, text, url, elapsed);
        } catch (Exception e) {
            int elapsed = (int) (System.currentTimeMillis() - start);
            return Map.of("ok", false, "error", e.getMessage(), "url", url, "elapsed_ms", elapsed);
        }
    }

    private String readResponse(HttpURLConnection conn) throws IOException {
        InputStream is = conn.getResponseCode() >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        is.transferTo(bos);
        return bos.toString(StandardCharsets.UTF_8);
    }

    private Map<String, Object> wrapResult(int status, String text, String url, int elapsedMs) {
        LinkedHashMap<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", status >= 200 && status < 300);
        payload.put("status", status);
        payload.put("url", url);
        payload.put("elapsed_ms", elapsedMs);
        if (text != null && !text.isBlank()) {
            try {
                payload.put("data", OM.readValue(text, new TypeReference<Object>() {}));
            } catch (Exception e) {
                payload.put("data", Map.of("raw_text", text));
            }
        } else {
            payload.put("data", null);
        }
        if (status >= 400) {
            payload.put("error", (text != null && !text.isBlank()) ? text : "HTTP " + status);
        }
        return payload;
    }
}
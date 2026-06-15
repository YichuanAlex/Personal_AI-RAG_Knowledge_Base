package com.winning.ihs.agentrt.mcp.img;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Component
public class ImgRecognizeTool {

    private static final ObjectMapper OM = new ObjectMapper();
    private static final String DEFAULT_PROMPT =
            "请逐字转录图片中可见的全部文字（含英文、数字、符号、路径）。" +
            "若是终端/日志/界面截图，请按屏幕上的阅读顺序分行输出；" +
            "个别字看不清请用「无法辨认」占位。转录完成后用一两句话概括画面类型。";

    private static final Map<String, String> MIME_MAP = Map.of(
            ".png", "image/png",
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".gif", "image/gif",
            ".webp", "image/webp",
            ".bmp", "image/bmp",
            ".svg", "image/svg+xml",
            ".tiff", "image/tiff",
            ".tif", "image/tiff"
    );

    private final ImgConfig cfg;

    public ImgRecognizeTool(ImgConfig cfg) {
        this.cfg = cfg;
    }

    @McpTool(name = "recognize_image",
            description = "对单张图片做 OCR 逐字转录或问答：需传 image_path（本地图片路径）。" +
                    "聊天里直接贴图不会走本工具；要读截图文字时请调用本工具并给出图片本地路径。" +
                    "使用 OpenAI 兼容多模态接口。")
    public String recognizeImage(
            @McpToolParam(description = "本地图片绝对路径，或相对路径", required = true) String image_path
    ) {
        if (isBlank(image_path)) {
            return errorResult("必须提供 image_path（本地图片路径）");
        }

        try {
            Path path = Path.of(image_path);
            if (!path.isAbsolute()) {
                path = Path.of(System.getProperty("user.dir")).resolve(image_path);
            }

            // 构造图片 URL：filepath 模式直接传 file:/// URL，base64 模式转 data URI
            String imageUrl;
            if (cfg.isFilepathMode()) {
                imageUrl = path.toUri().toString();
            } else {
                String mime = detectMimeType(path.toString());
                byte[] bytes = Files.readAllBytes(path);
                String b64 = Base64.getEncoder().encodeToString(bytes);
                imageUrl = "data:" + mime + ";base64," + b64;
            }

            List<Map<String, Object>> contentParts = new ArrayList<>();
            Map<String, Object> textPart = new LinkedHashMap<>();
            textPart.put("type", "text");
            textPart.put("text", DEFAULT_PROMPT);

            Map<String, Object> imagePart = new LinkedHashMap<>();
            imagePart.put("type", "image_url");
            Map<String, Object> imageUrlObj = new LinkedHashMap<>();
            imageUrlObj.put("url", imageUrl);
            String detail = cfg.getImageDetail();
            if (!"auto".equals(detail)) {
                imageUrlObj.put("detail", detail);
            }
            imagePart.put("image_url", imageUrlObj);

            if (cfg.isImageFirst()) {
                contentParts.add(imagePart);
                contentParts.add(textPart);
            } else {
                contentParts.add(textPart);
                contentParts.add(imagePart);
            }

            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", "user");
            message.put("content", contentParts);

            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("model", cfg.getModel());
            requestBody.put("max_tokens", 8192);
            requestBody.put("temperature", 0.2);
            requestBody.put("stream", false);
            requestBody.put("messages", List.of(message));

            String apiUrl = cfg.getBaseUrl() + "/chat/completions";
            String responseText = callOpenAI(apiUrl, requestBody);

            String assistantText = extractAssistantText(responseText);
            if (assistantText.isEmpty() && cfg.isDebug()) {
                System.err.println("[img-mcp debug] 助手回复为空，原始响应: " +
                        responseText.substring(0, Math.min(4000, responseText.length())));
            }

            return assistantText;

        } catch (Exception e) {
            return errorResult("图片识别失败: " + e.getMessage());
        }
    }

    // ===== 内部方法 =====

    String detectMimeType(String filename) {
        if (isBlank(filename)) return "image/png";
        String lower = filename.toLowerCase();
        for (Map.Entry<String, String> e : MIME_MAP.entrySet()) {
            if (lower.endsWith(e.getKey())) return e.getValue();
        }
        return "image/png";
    }

    private String callOpenAI(String url, Map<String, Object> body) throws Exception {
        long start = System.currentTimeMillis();
        HttpURLConnection conn = (HttpURLConnection) new URI(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(60_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("Content-Type", "application/json");
        String apiKey = cfg.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        }

        byte[] bodyBytes = OM.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        conn.getOutputStream().write(bodyBytes);

        int status = conn.getResponseCode();
        InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String responseText = (is != null) ? readStream(is) : "";

        if (status >= 400) {
            throw new RuntimeException("OpenAI API HTTP " + status + ": " +
                    responseText.substring(0, Math.min(500, responseText.length())));
        }

        if (cfg.isDebug()) {
            int elapsed = (int) (System.currentTimeMillis() - start);
            System.err.println("[img-mcp debug] API 调用耗时 " + elapsed + "ms, status=" + status);
        }

        return responseText;
    }

    @SuppressWarnings("unchecked")
    private String extractAssistantText(String responseJson) {
        try {
            Map<String, Object> resp = OM.readValue(responseJson, new TypeReference<>() {});
            List<Map<String, Object>> choices = (List<Map<String, Object>>) resp.get("choices");
            if (choices == null || choices.isEmpty()) return "";

            Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
            if (message == null) return "";

            Object content = message.get("content");
            if (content instanceof String s) return s;

            if (content instanceof List<?> parts) {
                StringBuilder sb = new StringBuilder();
                for (Object part : parts) {
                    if (part instanceof String s) sb.append(s);
                    else if (part instanceof Map<?, ?> m && m.get("text") instanceof String s) sb.append(s);
                }
                if (!sb.isEmpty()) return sb.toString();
            }

            Object refusal = message.get("refusal");
            if (refusal instanceof String s && !s.isEmpty()) return "[refusal] " + s;

            Object reasoning = message.get("reasoning_content");
            if (reasoning instanceof String s && !s.isEmpty()) return s;

            return "";
        } catch (Exception e) {
            return "[解析响应失败] " + e.getMessage();
        }
    }

    private String readStream(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        is.transferTo(bos);
        return bos.toString(StandardCharsets.UTF_8);
    }

    private String errorResult(String msg) { return "[ERROR] " + msg; }

    private boolean isBlank(String s) { return s == null || s.isBlank(); }
}
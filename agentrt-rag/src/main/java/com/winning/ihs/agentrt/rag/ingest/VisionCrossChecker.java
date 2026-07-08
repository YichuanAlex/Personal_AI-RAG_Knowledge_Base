package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 视觉交叉质检 —— 用视觉大模型对比原始 PDF 页面与解析产物。
 *
 * <p>流程：PDF 原始页截图 + parsed markdown → 视觉模型 → 准确性评分 + 问题清单。
 *
 * <p>支持的视觉模型（OpenAI 兼容协议）：
 *   Doubao Vision Pro（豆包，推荐中文文档）
 *   Qwen-VL-Max（通义千问，OCR 领先）
 *   GPT-4o / Claude Vision（通用）
 */
public class VisionCrossChecker {

    private static final Logger log = LoggerFactory.getLogger(VisionCrossChecker.class);

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final String PROMPT_TEMPLATE = """
        你是文档解析质量审核专家。请将左侧解析后的 Markdown 文本与右侧原始 PDF 页面截图进行逐项比对。

        评分维度（每项 0-100）：
        1. 文本完整性 — 是否有遗漏段落、文字或数字
        2. 结构保真度 — 标题层级、段落边界是否准确
        3. 表格准确性 — 表格行列数、单元格内容是否正确（如有）
        4. 公式/符号 — 数学公式、特殊符号是否保留（如有）
        5. 中文文本质量 — 是否有乱码、缺字、错位

        请按以下 JSON 格式回复（不要包含其他文字）：
        {
          "overallScore": 85,
          "textCompleteness": 90,
          "structureFidelity": 85,
          "tableAccuracy": 80,
          "formulaQuality": 75,
          "chineseQuality": 95,
          "summary": "简要总结主要发现",
          "issues": ["具体问题1", "具体问题2"],
          "passed": true
        }
        """;

    private final RagProperties.Vision config;
    private final HttpClient httpClient;

    public VisionCrossChecker(RagProperties.Vision config) {
        this.config = config;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public boolean isEnabled() {
        return config.isEnabled()
                && config.getApiKey() != null && !config.getApiKey().isBlank()
                && config.getModel() != null && !config.getModel().isBlank();
    }

    public VisionCheckResult check(byte[] pdfBytes, String parsedMarkdown, String title) {
        if (!isEnabled()) {
            return VisionCheckResult.skipped();
        }
        if (pdfBytes == null || pdfBytes.length == 0) {
            return VisionCheckResult.skipped("empty_bytes");
        }
        if (parsedMarkdown == null || parsedMarkdown.isBlank()) {
            return VisionCheckResult.skipped("empty_markdown");
        }

        try {
            List<String> pageImages = renderPagesAsBase64(pdfBytes, config.getMaxPages());
            if (pageImages.isEmpty()) {
                log.warn("VisionCrossChecker: failed to render PDF pages for '{}', falling back to text-only check", title);
                return textOnlyCheck(parsedMarkdown, title);
            }

            return visionCheck(pageImages, parsedMarkdown, title);
        } catch (Exception e) {
            log.error("VisionCrossChecker: check failed for '{}': {}", title, e.getMessage(), e);
            return VisionCheckResult.error(e.getMessage());
        }
    }

    private VisionCheckResult visionCheck(List<String> pageImages, String parsedMarkdown, String title) {
        try {
            String imageUrl = "data:image/png;base64," + pageImages.get(0);

            List<Map<String, Object>> messages = new ArrayList<>();

            Map<String, Object> userContent = new LinkedHashMap<>();
            userContent.put("role", "user");

            List<Map<String, Object>> contentParts = new ArrayList<>();

            Map<String, Object> textPart = new LinkedHashMap<>();
            textPart.put("type", "text");
            textPart.put("text", PROMPT_TEMPLATE + "\n\n解析后的 Markdown：\n```markdown\n"
                    + truncate(parsedMarkdown, 6000) + "\n```");
            contentParts.add(textPart);

            Map<String, Object> imagePart = new LinkedHashMap<>();
            imagePart.put("type", "image_url");
            Map<String, String> imageUrlMap = new LinkedHashMap<>();
            imageUrlMap.put("url", imageUrl);
            imagePart.put("image_url", imageUrlMap);
            contentParts.add(imagePart);

            userContent.put("content", contentParts);
            messages.add(userContent);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", config.getModel());
            body.put("messages", messages);
            body.put("max_tokens", 1024);
            body.put("temperature", 0.0);

            String requestJson = objectMapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/chat/completions"))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey())
                    .timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                log.error("VisionCrossChecker: API error {} for '{}': {}", response.statusCode(), title, response.body());
                return VisionCheckResult.error("API error " + response.statusCode());
            }

            return parseVisionResponse(response.body(), title);
        } catch (Exception e) {
            log.error("VisionCrossChecker: vision API failed for '{}': {}", title, e.getMessage(), e);
            return VisionCheckResult.error(e.getMessage());
        }
    }

    private VisionCheckResult textOnlyCheck(String parsedMarkdown, String title) {
        int charCount = parsedMarkdown.length();
        int lineCount = parsedMarkdown.split("\n").length;
        long tableCount = parsedMarkdown.lines().filter(l -> l.trim().startsWith("|")).count();
        long headingCount = parsedMarkdown.lines().filter(l -> l.trim().startsWith("#")).count();

        double score = Math.min(100.0,
                20 + (Math.min(charCount, 5000) / 5000.0 * 30)
                        + (Math.min(lineCount, 200) / 200.0 * 20)
                        + (Math.min(tableCount, 5) / 5.0 * 15)
                        + (Math.min(headingCount, 10) / 10.0 * 15));

        return new VisionCheckResult(
                false, true, score, score, score, 0, 0, score,
                "Text-only heuristic (no vision API available)",
                List.of(), title);
    }

    private VisionCheckResult parseVisionResponse(String json, String title) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode choice = root.path("choices").get(0);
            String content = choice.path("message").path("content").asText("");

            String jsonStr = extractJson(content);
            JsonNode result = objectMapper.readTree(jsonStr);

            double overallScore = result.path("overallScore").asDouble(0);
            double textCompleteness = result.path("textCompleteness").asDouble(0);
            double structureFidelity = result.path("structureFidelity").asDouble(0);
            double tableAccuracy = result.path("tableAccuracy").asDouble(0);
            double formulaQuality = result.path("formulaQuality").asDouble(0);
            double chineseQuality = result.path("chineseQuality").asDouble(0);
            String summary = result.path("summary").asText("");
            boolean passed = result.path("passed").asBoolean(overallScore >= config.getMinScore() * 100);

            List<String> issues = new ArrayList<>();
            JsonNode issuesNode = result.path("issues");
            if (issuesNode.isArray()) {
                for (JsonNode issue : issuesNode) {
                    issues.add(issue.asText());
                }
            }

            return new VisionCheckResult(
                    true, passed, overallScore, textCompleteness, structureFidelity,
                    tableAccuracy, formulaQuality, chineseQuality,
                    summary, issues, title);
        } catch (Exception e) {
            log.error("VisionCrossChecker: failed to parse vision response for '{}': {}", title, e.getMessage(), e);
            return VisionCheckResult.error("parse error: " + e.getMessage());
        }
    }

    private static String extractJson(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return content.substring(start, end + 1);
        }
        return "{}";
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "\n... (truncated)";
    }

    private static List<String> renderPagesAsBase64(byte[] pdfBytes, int maxPages) {
        List<String> images = new ArrayList<>();
        try (PDDocument pdDoc = Loader.loadPDF(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(pdDoc);
            int pages = Math.min(pdDoc.getNumberOfPages(), maxPages);
            for (int i = 0; i < pages; i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, 150f, ImageType.RGB);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(image, "png", baos);
                images.add(Base64.getEncoder().encodeToString(baos.toByteArray()));
            }
        } catch (Exception e) {
            log.debug("VisionCrossChecker: PDF page rendering failed: {}", e.getMessage());
        }
        return images;
    }

    public record VisionCheckResult(
            boolean visionApiUsed,
            boolean passed,
            double overallScore,
            double textCompleteness,
            double structureFidelity,
            double tableAccuracy,
            double formulaQuality,
            double chineseQuality,
            String summary,
            List<String> issues,
            String title
    ) {
        public static VisionCheckResult skipped() { return skipped("disabled"); }
        public static VisionCheckResult skipped(String reason) {
            return new VisionCheckResult(false, true, 0, 0, 0, 0, 0, 0, reason, List.of(), "");
        }
        public static VisionCheckResult error(String msg) {
            return new VisionCheckResult(false, false, 0, 0, 0, 0, 0, 0, msg, List.of(msg), "");
        }
    }
}

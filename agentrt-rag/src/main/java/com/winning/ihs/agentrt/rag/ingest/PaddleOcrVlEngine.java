package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * PaddleOCR-VL 文档解析引擎 —— 通过 Python paddleocr pipeline 服务做版面级解析。
 *
 * <p>链路：Java → HTTP multipart → Python pipeline(:8128)
 *   ├─ PP-DocLayoutV3 版面检测 + 区域分类
 *   ├─ 图片/流程图区域 → 裁切成 PNG 存盘(不做文字 OCR,避免污染 RAG)
 *   └─ 文字/表格/公式区域 → llama-server(:8127) VL 识别 → markdown</p>
 *
 * <p>相比整页 OCR:流程图/示意图被正确识别为图片而非错乱重复文本,对 RAG 召回是决定性改进。</p>
 *
 * <p>产物:每页一个 TEXT block(含 markdown,图以 ![](path) 占位) + 每张裁切图一个 IMAGE block。</p>
 */
public class PaddleOcrVlEngine implements ParserEngine {

    private static final Logger log = LoggerFactory.getLogger(PaddleOcrVlEngine.class);

    private final String pipelineUrl;
    private final int timeoutSeconds;
    private final int maxPages;
    private final boolean available;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;

    public PaddleOcrVlEngine(String pipelineUrl, int timeoutSeconds, int maxPages) {
        this.pipelineUrl = pipelineUrl != null && pipelineUrl.endsWith("/")
                ? pipelineUrl.substring(0, pipelineUrl.length() - 1) : pipelineUrl;
        this.timeoutSeconds = timeoutSeconds;
        this.maxPages = maxPages;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)  // 禁用 h2c upgrade,否则 uvicorn 解析 body 失败
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(HttpClient.Builder.NO_PROXY)
                .build();
        this.available = probe();
        if (!available) {
            log.warn("PaddleOcrVlEngine: unavailable — pipeline service not reachable at {}/health", this.pipelineUrl);
        } else {
            log.info("PaddleOcrVlEngine: available — pipelineUrl={}", this.pipelineUrl);
        }
    }

    private boolean probe() {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(pipelineUrl + "/health"))
                    .timeout(Duration.ofSeconds(5))
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String name() { return "paddleocr-vl"; }

    @Override
    public String version() { return "1.6-pipeline"; }

    @Override
    public boolean isAvailable() { return available; }

    @Override
    public boolean healthCheck() { return probe(); }

    @Override
    public String description() {
        return "PaddleOCR-VL pipeline (layout+图裁切, " + pipelineUrl + ")";
    }

    @Override
    public List<String> supportedMimeTypes() {
        return List.of(
            "application/pdf",
            "image/png", "image/jpeg", "image/tiff", "image/bmp", "image/webp"
        );
    }

    @Override
    public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                Map<String, Object> processConfig) {
        String docId = (processConfig != null && processConfig.get("docId") instanceof String s && !s.isBlank())
                ? s : "doc-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            ParseProgress.report(0, 0, 0);
            JsonNode root = callPipeline(rawBytes, fileName, docId);

            int pageCount = root.path("pageCount").asInt(0);
            String imageDir = root.path("imageDir").asText("");
            String rawJsonPath = imageDir.isBlank() ? null
                    : imageDir + "/page_1/res.json";
            JsonNode pagesNode = root.path("pages");
            if (!pagesNode.isArray() || pagesNode.isEmpty()) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                        "pipeline returned no pages");
            }

            List<DocumentBlock> blocks = new ArrayList<>();
            for (JsonNode page : pagesNode) {
                int pageNo = page.path("page").asInt(1);
                JsonNode regions = page.path("regions");
                if (regions.isArray()) {
                    for (JsonNode r : regions) {
                        blocks.add(regionToBlock(r, pageNo, imageDir, blocks));
                    }
                }
                String markdown = page.path("markdown").asText("");
                ParseProgress.report(pageNo, pageCount, markdown != null ? markdown.length() : 0);
            }

            if (blocks.isEmpty()) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                        "all pages produced empty output");
            }

            log.info("PaddleOcrVlEngine: '{}' parsed {} pages, {} blocks (imageDir={})",
                    fileName, pageCount, blocks.size(), imageDir);

            return new ParsedArtifact(
                    docId, fileName, mimeType, name(), version(),
                    null, pageCount,
                    null, null, null, null, null, rawJsonPath,
                    blocks, null,
                    ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now()
            );
        } catch (Exception e) {
            log.error("PaddleOcrVlEngine: parse failed for '{}': {}", fileName, e.getMessage(), e);
            return ParsedArtifact.failed(fileName, mimeType, name(), version(), e.getMessage());
        }
    }

    private DocumentBlock regionToBlock(JsonNode r, int pageNo, String imageDir,
                                         List<DocumentBlock> existingBlocks) {
        String regionId = r.path("regionId").asText("");
        String label = r.path("label").asText("text");
        String text = r.has("text") && !r.path("text").isNull() ? r.path("text").asText() : null;
        String html = r.has("html") && !r.path("html").isNull() ? r.path("html").asText() : null;
        String cropPath = r.has("cropPath") && !r.path("cropPath").isNull()
                ? r.path("cropPath").asText() : null;

        DocumentBlock.BlockType type = labelToBlockType(label);
        String blockId = regionId.isBlank()
                ? "p" + pageNo + ":b" + existingBlocks.size()
                : regionId;
        int order = r.path("readingOrderIndex").asInt(existingBlocks.size());

        double[] bbox = bbox(r.path("bbox"));

        String assetPath = type == DocumentBlock.BlockType.IMAGE ? cropPath : null;
        String blockText = type == DocumentBlock.BlockType.IMAGE ? null : text;
        String markdown;
        if (type == DocumentBlock.BlockType.IMAGE && cropPath != null && !cropPath.isBlank()) {
            markdown = "<img src=\"" + cropPath + "\">";
        } else {
            markdown = type == DocumentBlock.BlockType.TABLE ? null : text;
        }
        String blockHtml = type == DocumentBlock.BlockType.TABLE ? html : null;

        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("source", "paddleocr-vl");
        if (imageDir != null && !imageDir.isBlank()) meta.put("imageDir", imageDir);
        if (bbox != null) meta.put("bbox", Arrays.toString(bbox));
        meta.put("rawLabel", label);
        String hRole = headingRole(label);
        if (hRole != null) {
            meta.put("role", hRole);
            meta.put("headingLevel", String.valueOf(headingLevelOf(label)));
        } else if (type == DocumentBlock.BlockType.HEADER) {
            meta.put("blockRole", "header");
        } else if (type == DocumentBlock.BlockType.FOOTER) {
            meta.put("blockRole", "footer");
        } else if (type == DocumentBlock.BlockType.PAGE_NUMBER) {
            meta.put("blockRole", "page_number");
        }

        return new DocumentBlock(
                blockId, type,
                pageNo, order, blockText, markdown, blockHtml, bbox,
                List.of(), assetPath,
                meta,
                DocumentBlock.BlockQuality.ACCEPTED
        );
    }

    private static DocumentBlock.BlockType labelToBlockType(String label) {
        return switch (label) {
            case "doc_title", "section_heading", "paragraph_heading", "title" -> DocumentBlock.BlockType.HEADING;
            case "header" -> DocumentBlock.BlockType.HEADER;
            case "footer" -> DocumentBlock.BlockType.FOOTER;
            case "page_number" -> DocumentBlock.BlockType.PAGE_NUMBER;
            case "table" -> DocumentBlock.BlockType.TABLE;
            case "figure", "image" -> DocumentBlock.BlockType.IMAGE;
            case "formula" -> DocumentBlock.BlockType.EQUATION;
            default -> DocumentBlock.BlockType.TEXT;
        };
    }

    /** canonical 标题角色。非标题返回 null。 */
    private static String headingRole(String label) {
        return switch (label) {
            case "doc_title" -> "DOCUMENT_TITLE";
            case "section_heading", "title" -> "SECTION_HEADING";
            case "paragraph_heading" -> "PARAGRAPH_HEADING";
            default -> null;
        };
    }

    /** 标题层级 1=文档标题 2=章节 3=段落级。0=非标题。供 HierarchicalChunker 建树。 */
    private static int headingLevelOf(String label) {
        return switch (label) {
            case "doc_title" -> 1;
            case "section_heading", "title" -> 2;
            case "paragraph_heading" -> 3;
            default -> 0;
        };
    }

    /** 调 pipeline /parse-json,base64 JSON 上传(避开 multipart 兼容问题)。 */
    private JsonNode callPipeline(byte[] rawBytes, String fileName, String docId) throws Exception {
        try {
            return callPipelineStream(rawBytes, fileName, docId);
        } catch (Exception e) {
            log.warn("PaddleOcrVlEngine: stream parse unavailable, fallback to parse-json: {}", e.getMessage());
            return callPipelineJson(rawBytes, fileName, docId);
        }
    }

    private JsonNode callPipelineStream(byte[] rawBytes, String fileName, String docId) throws Exception {
        String safeName = fileName != null && !fileName.isBlank() ? fileName : "document.pdf";
        com.fasterxml.jackson.databind.node.ObjectNode payload = mapper.createObjectNode();
        payload.put("docId", docId);
        payload.put("fileName", safeName);
        payload.put("contentBase64", Base64.getEncoder().encodeToString(rawBytes));
        payload.put("maxPages", maxPages);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(pipelineUrl + "/parse-stream"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                .build();

        HttpResponse<java.io.InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() != 200) {
            throw new RuntimeException("pipeline stream HTTP " + resp.statusCode() + ": "
                    + resp.statusCode());
        }

        com.fasterxml.jackson.databind.node.ObjectNode completed = null;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                JsonNode event = mapper.readTree(line);
                String type = event.path("type").asText("");
                if ("block.detected".equals(type) || "block.parsed".equals(type)) {
                    ParseProgress.event(type, docId, event.path("page").asInt(0),
                            event.path("blockType").asText("unknown"),
                            bbox(event.path("bbox")), textOrNull(event, "markdown"),
                            textOrNull(event, "html"), textOrNull(event, "imagePath"),
                            event.path("confidence").asDouble(0));
                } else if ("page.started".equals(type)) {
                    ParseProgress.event(type, docId, event.path("page").asInt(0), "page",
                            null, null, null, null, 1.0);
                } else if ("page.completed".equals(type)) {
                    ParseProgress.event(type, docId, event.path("page").asInt(0), "page",
                            null, null, null, null, 1.0);
                    ParseProgress.report(event.path("page").asInt(0), event.path("pageCount").asInt(0),
                            event.path("chars").asInt(0));
                } else if ("job.failed".equals(type)) {
                    throw new RuntimeException(event.path("error").asText("pipeline stream failed"));
                } else if ("job.completed".equals(type)) {
                    completed = mapper.createObjectNode();
                    completed.put("docId", docId);
                    completed.put("pageCount", event.path("pageCount").asInt(0));
                    completed.set("pages", event.path("pages"));
                    completed.put("imageDir", event.path("imageDir").asText(""));
                    completed.put("elapsedMs", event.path("elapsedMs").asLong(0));
                }
            }
        }
        if (completed == null) throw new RuntimeException("pipeline stream missing job.completed");
        return completed;
    }

    private JsonNode callPipelineJson(byte[] rawBytes, String fileName, String docId) throws Exception {
        String safeName = fileName != null && !fileName.isBlank() ? fileName : "document.pdf";
        com.fasterxml.jackson.databind.node.ObjectNode payload = mapper.createObjectNode();
        payload.put("docId", docId);
        payload.put("fileName", safeName);
        payload.put("contentBase64", Base64.getEncoder().encodeToString(rawBytes));
        payload.put("maxPages", maxPages);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(pipelineUrl + "/parse-json"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                .build();

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new RuntimeException("pipeline HTTP " + resp.statusCode() + ": "
                    + truncate(resp.body(), 400));
        }
        return mapper.readTree(resp.body());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode val = node.path(field);
        return val.isMissingNode() || val.isNull() ? null : val.asText();
    }

    private static double[] bbox(JsonNode node) {
        if (!node.isArray() || node.size() < 4) return null;
        return new double[]{node.get(0).asDouble(), node.get(1).asDouble(), node.get(2).asDouble(), node.get(3).asDouble()};
    }

    private static double[] boxFromPath(String path) {
        if (path == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("box_(\\d+)_(\\d+)_(\\d+)_(\\d+)").matcher(path);
        if (!m.find()) return null;
        return new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4))};
    }

    private static String truncate(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }
}

package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/**
 * Docling 外部解析器 —— 通过 ProcessBuilder 调用 Python CLI。
 *
 * <p>输出格式：导出 Docling JSON (export_to_dict) 到 stdout，Java 侧解析映射为 ParsedArtifact。
 *
 * <p>DocItemLabel → BlockType 映射：
 * text→TEXT, section_header→HEADING, table→TABLE, picture→IMAGE,
 * code→CODE, formula→EQUATION, page_header→HEADER, page_footer→FOOTER,
 * footnote→TEXT, list_item→LIST, title→HEADING
 */
public class DoclingParserEngine implements ParserEngine {

    private static final Logger log = LoggerFactory.getLogger(DoclingParserEngine.class);

    private final String pythonPath;
    private final int timeoutSeconds;
    private final boolean available;
    private final String unavailableReason;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DoclingParserEngine(String pythonPath, int timeoutSeconds) {
        this.pythonPath = pythonPath;
        this.timeoutSeconds = timeoutSeconds;
        String[] cmd = resolvePythonCommand("/dev/null");
        ProbeResult probe = probeAvailability(cmd);
        this.available = probe.available;
        this.unavailableReason = probe.reason;
        if (!available) {
            log.warn("DoclingParserEngine: unavailable — {}", unavailableReason);
        } else {
            log.info("DoclingParserEngine: available — python={} docling-version={}", probe.pythonBin, probe.doclingVersion);
        }
    }

    private record ProbeResult(boolean available, String reason, String pythonBin, String doclingVersion) {}

    private ProbeResult probeAvailability(String[] command) {
        try {
            String pythonBin = pythonPath != null && !pythonPath.isBlank() ? pythonPath : "python3";
            String probeScript = """
import sys
try:
    import docling
    from docling.document_converter import DocumentConverter
except ImportError:
    print("NO_MODULE", flush=True)
    sys.exit(0)
except Exception as e:
    print("ERROR:" + str(e), flush=True)
    sys.exit(1)
print("OK:installed", flush=True)
""";
            ProcessBuilder pb = new ProcessBuilder(pythonBin, "-c", probeScript);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.redirectErrorStream(true);

            Process process = pb.start();
            String output;
            try (var is = process.getInputStream()) {
                output = new String(is.readAllBytes(), StandardCharsets.UTF_8).trim();
            }
            boolean finished = process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new ProbeResult(false, "Python probe timed out", pythonBin, "");
            }
            if (process.exitValue() != 0) {
                return new ProbeResult(false, "Python probe failed: " + output, pythonBin, "");
            }
            if (output.startsWith("OK:")) {
                return new ProbeResult(true, "", pythonBin, "installed");
            }
            if (output.contains("NO_MODULE")) {
                return new ProbeResult(false, "docling package not installed (pip install docling)", pythonBin, "");
            }
            return new ProbeResult(false, "unknown probe response: " + output, pythonBin, "");
        } catch (Exception e) {
            return new ProbeResult(false, "probe exception: " + e.getMessage(), "", "");
        }
    }

    @Override
    public String name() { return "docling"; }

    @Override
    public String version() { return "2.25.0"; }

    @Override
    public boolean isAvailable() { return available; }

    @Override
    public List<String> supportedMimeTypes() {
        return List.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "image/png", "image/jpeg", "image/tiff", "image/bmp"
        );
    }

    @Override
    public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                Map<String, Object> processConfig) {
        Path tempInput = null;
        try {
            String ext = inferExtension(mimeType, fileName);
            tempInput = Files.createTempFile("docling_", "." + ext);
            Files.write(tempInput, rawBytes);

            String[] command = resolvePythonCommand(tempInput.toString());

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.redirectErrorStream(false);

            Process process = pb.start();

            String stdout;
            try (var is = process.getInputStream()) {
                stdout = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }

            String stderr;
            try (var es = process.getErrorStream()) {
                stderr = new String(es.readAllBytes(), StandardCharsets.UTF_8);
            }

            if (!stderr.isEmpty()) {
                log.debug("Docling stderr: {}", stderr);
            }

            boolean finished = process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                    "Docling timeout after " + timeoutSeconds + "s");
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                    "Docling exit code " + exitCode + ": " + stderr);
            }

            if (stdout.isBlank()) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                    "Docling produced empty output");
            }

            return parseDoclingJson(stdout, fileName, mimeType, rawBytes);

        } catch (Exception e) {
            log.error("Docling parse failed for '{}': {}", fileName, e.getMessage(), e);
            return ParsedArtifact.failed(fileName, mimeType, name(), version(), e.getMessage());
        } finally {
            deleteTempFile(tempInput);
        }
    }

    private ParsedArtifact parseDoclingJson(String json, String fileName, String mimeType,
                                            byte[] rawBytes) {
        try {
            JsonNode root = objectMapper.readTree(json);
            String docId = UUID.randomUUID().toString();
            String fileHash = computeHash(rawBytes);

            JsonNode body = root.path("body");
            List<DocumentBlock> blocks = new ArrayList<>();
            int[] orderCounter = {0};

            iterateDocNode(body, blocks, orderCounter, 1, new ArrayList<>(), "");

            JsonNode nameNode = root.path("name");
            String docName = nameNode.isMissingNode() ? fileName : nameNode.asText(fileName);

            JsonNode pagesNode = root.path("pages");
            int pageCount = pagesNode.size();

            StringBuilder markdownBuilder = new StringBuilder();
            for (DocumentBlock block : blocks) {
                if (block.quality() == DocumentBlock.BlockQuality.REJECTED) continue;
                String md = block.markdown();
                if (md != null && !md.isEmpty()) {
                    markdownBuilder.append(md).append("\n\n");
                }
            }

            return new ParsedArtifact(
                docId, fileName, mimeType, name(), version(), fileHash, pageCount,
                null, null, null, null, null, null,
                blocks, null,
                ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now()
            );
        } catch (Exception e) {
            log.error("Docling JSON parse failed for '{}': {}", fileName, e.getMessage(), e);
            return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                "JSON parse error: " + e.getMessage());
        }
    }

    private void iterateDocNode(JsonNode node, List<DocumentBlock> blocks, int[] orderCounter,
                                int defaultPage, List<String> headingPath, String prefix) {
        if (node == null || node.isMissingNode()) return;

        JsonNode items = node.path("children");
        if (items.isMissingNode()) return;

        Iterator<JsonNode> it = items.iterator();
        while (it.hasNext()) {
            JsonNode item = it.next();
            processDocItem(item, blocks, orderCounter, defaultPage, headingPath, prefix);
        }
    }

    private void processDocItem(JsonNode item, List<DocumentBlock> blocks, int[] orderCounter,
                                int defaultPage, List<String> headingPath, String prefix) {
        if (item == null || item.isMissingNode()) return;

        String label = item.path("label").asText("text");
        String text = resolveDocText(item);
        int page = resolveDocPage(item, defaultPage);

        List<String> currentHeadingPath = new ArrayList<>(headingPath);

        DocumentBlock.BlockType blockType = mapLabel(label);
        boolean isHeading = blockType == DocumentBlock.BlockType.HEADING;

        String blockId = prefix + ":b" + orderCounter[0];
        String blockMarkdown = isHeading ? buildHeadingMarkdown(text, currentHeadingPath.size() + 1) : text;
        String assetPath = null;
        if (blockType == DocumentBlock.BlockType.IMAGE) {
            JsonNode imageNode = item.path("image");
            if (!imageNode.isMissingNode()) {
                String uri = imageNode.path("uri").asText(null);
                if (uri != null && !uri.isBlank()) {
                    assetPath = uri;
                    blockMarkdown = "<img src=\"" + uri + "\">";
                }
            }
        }
        DocumentBlock block = new DocumentBlock(
            blockId, blockType, page, orderCounter[0]++,
            text, blockMarkdown,
            null, null, currentHeadingPath, assetPath, Map.of("label", label), null
        );
        blocks.add(block);

        if (isHeading) {
            currentHeadingPath.add(text);
        }

        iterateDocNode(item, blocks, orderCounter, page, currentHeadingPath, blockId);
    }

    private String resolveDocText(JsonNode item) {
        JsonNode textNode = item.path("text");
        if (!textNode.isMissingNode() && !textNode.isNull()) {
            return textNode.asText("");
        }
        JsonNode contentNode = item.path("content");
        if (!contentNode.isMissingNode() && !contentNode.isNull()) {
            return contentNode.asText("");
        }
        return "";
    }

    private int resolveDocPage(JsonNode item, int defaultPage) {
        JsonNode prov = item.path("prov");
        if (!prov.isMissingNode() && prov.isArray() && !prov.isEmpty()) {
            JsonNode firstProv = prov.get(0);
            JsonNode pageNo = firstProv.path("page_no");
            if (!pageNo.isMissingNode()) {
                return pageNo.asInt(defaultPage);
            }
        }
        return defaultPage;
    }

    private DocumentBlock.BlockType mapLabel(String label) {
        return switch (label.toLowerCase().replace("-", "_")) {
            case "text", "paragraph" -> DocumentBlock.BlockType.TEXT;
            case "section_header", "title" -> DocumentBlock.BlockType.HEADING;
            case "table" -> DocumentBlock.BlockType.TABLE;
            case "picture", "image", "figure" -> DocumentBlock.BlockType.IMAGE;
            case "code" -> DocumentBlock.BlockType.CODE;
            case "formula", "equation", "math" -> DocumentBlock.BlockType.EQUATION;
            case "page_header", "header" -> DocumentBlock.BlockType.HEADER;
            case "page_footer", "footer" -> DocumentBlock.BlockType.FOOTER;
            case "page_number" -> DocumentBlock.BlockType.PAGE_NUMBER;
            case "footnote" -> DocumentBlock.BlockType.TEXT;
            case "list_item", "list" -> DocumentBlock.BlockType.LIST;
            default -> DocumentBlock.BlockType.TEXT;
        };
    }

    private String buildHeadingMarkdown(String text, int level) {
        return "#".repeat(Math.max(1, Math.min(level, 6))) + " " + text;
    }

    private String inferExtension(String mimeType, String fileName) {
        if (fileName != null && fileName.contains(".")) {
            return fileName.substring(fileName.lastIndexOf('.') + 1);
        }
        return switch (mimeType) {
            case "application/pdf" -> "pdf";
            case "image/png" -> "png";
            case "image/jpeg" -> "jpg";
            case "image/tiff" -> "tiff";
            default -> "bin";
        };
    }

    private String[] resolvePythonCommand(String inputPath) {
        if (pythonPath != null && !pythonPath.isBlank()) {
            return new String[]{pythonPath, "-c", buildPythonScript(inputPath)};
        }
        return new String[]{"python3", "-c", buildPythonScript(inputPath)};
    }

    private String buildPythonScript(String inputPath) {
        return """
import json, sys
from docling.document_converter import DocumentConverter
converter = DocumentConverter()
result = converter.convert('%s')
doc_dict = result.document.export_to_dict(mode='json')
json.dump(doc_dict, sys.stdout, ensure_ascii=False)
""".formatted(inputPath);
    }

    private static String computeHash(byte[] bytes) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder("sha256:");
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "sha256:unknown";
        }
    }

    private static void deleteTempFile(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            LoggerFactory.getLogger(DoclingParserEngine.class)
                .debug("Failed to delete temp file: {}", path, e);
        }
    }
}

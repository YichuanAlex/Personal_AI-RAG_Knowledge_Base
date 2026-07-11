package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.ParserEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class OpenDataLoaderParserEngine implements ParserEngine {

    private static final Logger log = LoggerFactory.getLogger(OpenDataLoaderParserEngine.class);

    private static final Pattern FMX_PATTERN = Pattern.compile("^fmx_.*");
    private static final Pattern CJK_PATTERN = Pattern.compile("[\\u4e00-\\u9fff\\u3400-\\u4dbf\\uf900-\\ufaff]");

    private final String jarPath;
    private final String artifactBaseDir;
    private final boolean available;
    private final ObjectMapper mapper = new ObjectMapper();

    public OpenDataLoaderParserEngine(String jarPath) {
        this(jarPath, null);
    }

    public OpenDataLoaderParserEngine(String jarPath, String artifactBaseDir) {
        this.jarPath = jarPath;
        this.artifactBaseDir = artifactBaseDir;
        this.available = checkAvailable();
    }

    private boolean checkAvailable() {
        File jar = new File(jarPath);
        if (!jar.exists() || !jar.isFile()) {
            log.warn("OpenDataLoaderParserEngine: unavailable - jar not found at {}", jarPath);
            return false;
        }
        try {
            Process proc = new ProcessBuilder("java", "-version")
                    .redirectErrorStream(true).start();
            int exit = proc.waitFor();
            if (exit != 0) {
                log.warn("OpenDataLoaderParserEngine: unavailable - java not executable");
                return false;
            }
        } catch (Exception e) {
            log.warn("OpenDataLoaderParserEngine: unavailable - java check failed: {}", e.getMessage());
            return false;
        }
        log.info("OpenDataLoaderParserEngine: available - jar={}", jarPath);
        return true;
    }

    @Override
    public String name() { return "opendataloader"; }

    @Override
    public String version() { return "2.4.7"; }

    @Override
    public boolean isAvailable() { return available; }

    @Override
    public boolean healthCheck() { return isAvailable(); }

    @Override
    public String description() {
        return "OpenDataLoader (local CLI, " + jarPath + ")";
    }

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/pdf");
    }

    @Override
    public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                Map<String, Object> processConfig) {
        if (!available) {
            return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                    "OpenDataLoader jar not available");
        }
        String docId = (processConfig != null && processConfig.get("docId") instanceof String s && !s.isBlank())
                ? s : "doc-" + UUID.randomUUID().toString().substring(0, 8);
        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("odl-");
            String safeName = (fileName != null ? fileName.replaceAll("[/\\\\]", "_") : "document.pdf");
            if (!safeName.toLowerCase().endsWith(".pdf")) {
                safeName = safeName + ".pdf";
            }
            Path pdfPath = tempDir.resolve(safeName);
            Files.write(pdfPath, rawBytes);

            Path outDir = tempDir.resolve("out");
            Files.createDirectories(outDir);

            int exitCode = runCli(pdfPath.toFile(), outDir.toFile());
            if (exitCode != 0) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                        "ODL CLI exited with code " + exitCode);
            }

            String baseName = stripExtension(pdfPath.getFileName().toString());
            Path jsonPath = outDir.resolve(baseName + ".json");
            Path mdPath = outDir.resolve(baseName + ".md");
            Path imagesDir = outDir.resolve(baseName + "_images");

            if (!Files.exists(jsonPath)) {
                return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                        "ODL did not produce JSON output");
            }

            JsonNode root = mapper.readTree(jsonPath.toFile());
            int pageCount = root.path("number of pages").asInt(0);

            List<DocumentBlock> rawBlocks = new ArrayList<>();
            JsonNode kids = root.path("kids");
            if (kids.isArray()) {
                traverseKids(kids, rawBlocks, new ArrayList<>());
            }
            rawBlocks.sort(Comparator.comparingInt(DocumentBlock::pageNumber)
                    .thenComparingInt(DocumentBlock::order));

            List<DocumentBlock> cleaned = cleanBlocks(rawBlocks, pageCount);
            cleaned.sort(Comparator.comparingInt(DocumentBlock::pageNumber)
                    .thenComparingInt(DocumentBlock::order));

            boolean hasBlockContent = cleaned.stream().anyMatch(b ->
                    b.text() != null && !b.text().isBlank() && b.quality() != DocumentBlock.BlockQuality.REJECTED);

            String assetDir = Files.exists(imagesDir) ? imagesDir.toAbsolutePath().toString() : null;

            // 图片持久化：ODL 把裁切图写在临时目录，finally 会删除。
            // 必须在删除前拷进可服务的 <artifactBaseDir>/<docId>/，否则前端 parse-image 全部 404。
            if (assetDir != null && artifactBaseDir != null && !artifactBaseDir.isBlank()) {
                try {
                    Path destImages = Path.of(artifactBaseDir, docId).resolve(baseName + "_images");
                    int copied = copyDir(imagesDir, destImages);
                    assetDir = destImages.toAbsolutePath().toString();
                    log.info("OpenDataLoader: 持久化 {} 张图片 -> {}", copied, destImages);
                } catch (Exception e) {
                    log.warn("OpenDataLoader: 图片持久化失败 docId={}: {}", docId, e.getMessage());
                }
            }

            log.info("OpenDataLoader: '{}' parsed {} pages, {} raw -> {} clean blocks",
                    fileName, pageCount, rawBlocks.size(), cleaned.size());

            ParsedArtifact.ArtifactStatus status = hasBlockContent
                    ? ParsedArtifact.ArtifactStatus.SUCCESS
                    : ParsedArtifact.ArtifactStatus.PARTIAL;

            return new ParsedArtifact(
                    docId, fileName, mimeType, name(), version(),
                    null, pageCount,
                    mdPath.toAbsolutePath().toString(),
                    null, null, null, assetDir, jsonPath.toAbsolutePath().toString(),
                    cleaned, null,
                    status, null, Instant.now()
            );
        } catch (Exception e) {
            log.error("OpenDataLoader: parse failed for '{}': {}", fileName, e.getMessage(), e);
            return ParsedArtifact.failed(fileName, mimeType, name(), version(), e.getMessage());
        } finally {
            if (tempDir != null) {
                try { deleteDir(tempDir.toFile()); } catch (Exception ignored) {}
            }
        }
    }

    private int runCli(File pdfFile, File outDir) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add("java");
        cmd.add("-Djava.awt.headless=true");
        cmd.add("-jar");
        cmd.add(jarPath);
        cmd.add("-o");
        cmd.add(outDir.getAbsolutePath());
        cmd.add("-f");
        cmd.add("json,markdown");
        cmd.add("--include-header-footer");
        cmd.add(pdfFile.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(new File(".").getAbsoluteFile());
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        StringBuilder output = new StringBuilder();
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(proc.getInputStream(),
                java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
        }
        int code = proc.waitFor();
        if (code != 0) {
            log.warn("OpenDataLoader CLI exit code={} for {}, output:\n{}", code, pdfFile.getName(), output);
        }
        return code;
    }

    private void traverseKids(JsonNode kids, List<DocumentBlock> blocks, List<String> headingPath) {
        if (kids == null || !kids.isArray()) return;
        for (JsonNode kid : kids) {
            if (!kid.isObject()) continue;
            JsonNode subKids = kid.path("kids");
            boolean hasSubKids = subKids.isArray() && subKids.size() > 0;
            if (hasSubKids) {
                List<String> subPath = new ArrayList<>(headingPath);
                String type = kid.path("type").asText("");
                if ("heading".equals(type)) {
                    String content = kid.path("content").asText("");
                    if (!content.isBlank()) {
                        subPath.add(content);
                    }
                }
                traverseKids(subKids, blocks, subPath);
            }
            if (kid.has("content") || "image".equals(kid.path("type").asText(""))) {
                DocumentBlock block = kidToBlock(kid, blocks.size(), headingPath);
                if (block != null) {
                    blocks.add(block);
                }
            }
        }
    }

    private DocumentBlock kidToBlock(JsonNode kid, int order, List<String> headingPath) {
        String type = kid.path("type").asText("unknown");
        String content = kid.has("content") && !kid.path("content").isNull()
                ? kid.path("content").asText() : null;
        String id = kid.has("id") ? String.valueOf(kid.path("id").asLong()) : null;
        int pageNum = kid.path("page number").asInt(1);
        double[] bbox = parseBbox(kid.path("bounding box"));

        DocumentBlock.BlockType blockType = typeToBlockType(type);
        String markdown = null;
        String assetPath = null;

        if ("image".equals(type)) {
            assetPath = kid.path("source").asText(null);
            markdown = assetPath != null ? "![](" + assetPath.replace("\\", "/") + ")" : null;
        } else {
            markdown = content;
        }

        Map<String, String> meta = new LinkedHashMap<>();
        if (kid.has("font")) meta.put("font", kid.path("font").asText());
        if (kid.has("font size")) meta.put("fontSize", kid.path("font size").asText());
        if (kid.has("text color")) meta.put("textColor", kid.path("text color").asText());
        if (kid.has("pdfua_tag")) meta.put("pdfuaTag", kid.path("pdfua_tag").asText());
        if (id != null) meta.put("regionId", id);
        if (bbox != null) meta.put("bbox", Arrays.toString(bbox));
        meta.put("source", "opendataloader");

        return new DocumentBlock(
                id, blockType, pageNum, order, content, markdown, null, bbox,
                new ArrayList<>(headingPath), assetPath, meta,
                DocumentBlock.BlockQuality.ACCEPTED
        );
    }

    private List<DocumentBlock> cleanBlocks(List<DocumentBlock> blocks, int pageCount) {
        if (blocks.isEmpty()) return blocks;

        List<DocumentBlock> result = new ArrayList<>();
        Map<String, Integer> textPageCount = new HashMap<>();

        for (DocumentBlock b : blocks) {
            if (b.text() != null && !b.text().isBlank()) {
                textPageCount.merge(b.text().trim(), 1, Integer::sum);
            }
        }

        int hfThreshold = Math.max(2, pageCount / 2);

        for (DocumentBlock b : blocks) {
            String text = b.text();
            DocumentBlock.BlockType finalType = b.type();
            Map<String, String> meta = new LinkedHashMap<>(b.metadata() != null ? b.metadata() : Map.of());
            List<String> hp = new ArrayList<>(b.headingPath() != null ? b.headingPath() : List.of());

            if (text != null && FMX_PATTERN.matcher(text).matches()) {
                continue;
            }

            if (text != null && !text.isBlank()) {
                String trimmed = text.trim();
                Integer count = textPageCount.get(trimmed);
                if (count != null && count >= hfThreshold) {
                    finalType = DocumentBlock.BlockType.HEADER;
                    meta.put("blockRole", "header");
                    meta.put("headerFooterDedup", "true");
                    hp.clear();
                }
            }

            result.add(new DocumentBlock(
                    b.id(), finalType, b.pageNumber(), b.order(), b.text(),
                    b.markdown(), b.html(), b.bbox(),
                    hp, b.assetPath(), meta,
                    b.quality()
            ));
        }
        return result;
    }

    static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static double[] parseBbox(JsonNode node) {
        if (!node.isArray() || node.size() < 4) return null;
        return new double[]{node.get(0).asDouble(), node.get(1).asDouble(),
                node.get(2).asDouble(), node.get(3).asDouble()};
    }

    static DocumentBlock.BlockType typeToBlockType(String type) {
        return switch (type) {
            case "heading" -> DocumentBlock.BlockType.HEADING;
            case "paragraph", "caption", "textBlock" -> DocumentBlock.BlockType.TEXT;
            case "table" -> DocumentBlock.BlockType.TABLE;
            case "list" -> DocumentBlock.BlockType.LIST;
            case "image", "figure" -> DocumentBlock.BlockType.IMAGE;
            case "footer" -> DocumentBlock.BlockType.FOOTER;
            case "header" -> DocumentBlock.BlockType.HEADER;
            case "page number" -> DocumentBlock.BlockType.PAGE_NUMBER;
            default -> DocumentBlock.BlockType.UNKNOWN;
        };
    }

    static void deleteDir(File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteDir(f);
                else f.delete();
            }
        }
        dir.delete();
    }

    /** 递归拷贝目录，返回拷贝的文件数。 */
    static int copyDir(Path src, Path dest) throws IOException {
        Files.createDirectories(dest);
        int[] count = {0};
        try (var stream = Files.walk(src)) {
            for (Path p : (Iterable<Path>) stream::iterator) {
                Path target = dest.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                    count[0]++;
                }
            }
        }
        return count[0];
    }
}

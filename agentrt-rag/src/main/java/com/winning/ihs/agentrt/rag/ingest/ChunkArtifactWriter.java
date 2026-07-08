package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.HierarchicalChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * 切块白盒产物落盘 — 为 hierarchical chunk 输出等价于解析环 blocks.jsonl / parsed.md 的可读中间产物。
 *
 * <p>产出文件（位于 {@code <artifactDir>/<docId>/}）：
 * <ul>
 *   <li>{@code chunks.jsonl} — 每行一个 chunk JSON，字段齐全，供人肉像素级评审</li>
 *   <li>{@code chunks.md} — 按 chunkLevel 缩进的切块树，一眼看清整篇文档的切分结构</li>
 *   <li>{@code chunk-ledger.json} — 台账报告（委托 ChunkLedgerReport）</li>
 * </ul>
 */
public class ChunkArtifactWriter {

    private static final Logger log = LoggerFactory.getLogger(ChunkArtifactWriter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RagProperties.Artifact config;

    public ChunkArtifactWriter(RagProperties.Artifact cfg) {
        this.config = cfg;
    }

    // ========== Public API ==========

    /**
     * 落 chunks.jsonl + chunks.md。
     *
     * @param docId  文档 ID
     * @param chunks 切块列表（非 null 即可为空）
     */
    public void write(String docId, List<HierarchicalChunk> chunks) {
        if (docId == null || docId.isEmpty()) return;
        if (!config.isEnabled()) return;
        if (chunks == null) return;

        try {
            Path docDir = resolveDir(docId);
            Files.createDirectories(docDir);

            writeJsonl(docDir, chunks);
            writeMarkdown(docDir, docId, chunks);
        } catch (Exception e) {
            log.warn("Chunk artifact write failed for {}: {}", docId, e.getMessage());
        }
    }

    /**
     * 落 chunk-ledger.json。
     * ChunkLedgerReport 由 Flash-3 产出完整实现，当前仅序列化其 toJson()。
     *
     * @param docId  文档 ID
     * @param report 台账报告
     */
    public void writeLedger(String docId, ChunkLedgerReport report) {
        if (docId == null || docId.isEmpty()) return;
        if (!config.isEnabled()) return;
        if (report == null) return;

        try {
            Path docDir = resolveDir(docId);
            Files.createDirectories(docDir);
            Files.writeString(docDir.resolve("chunk-ledger.json"), report.toJson());
        } catch (Exception e) {
            log.warn("Chunk ledger write failed for {}: {}", docId, e.getMessage());
        }
    }

    // ========== JSONL ==========

    private void writeJsonl(Path docDir, List<HierarchicalChunk> chunks) throws Exception {
        StringBuilder sb = new StringBuilder(chunks.size() * 256);
        for (HierarchicalChunk chunk : chunks) {
            sb.append(encodeChunk(chunk)).append('\n');
        }
        Files.writeString(docDir.resolve("chunks.jsonl"), sb.toString());
    }

    private String encodeChunk(HierarchicalChunk chunk) {
        ObjectNode obj = MAPPER.createObjectNode();

        // chunkId
        String chunkId = "chunk_" + chunk.seq();
        obj.put("chunkId", chunkId);
        obj.put("seq", chunk.seq());
        obj.put("chunkLevel", chunk.chunkLevel());

        // parent / children
        if (chunk.parentChunkId() != null) {
            obj.put("parentChunkId", chunk.parentChunkId());
        }
        ArrayNode childArr = obj.putArray("childrenChunkIds");
        if (chunk.childrenChunkIds() != null) {
            chunk.childrenChunkIds().forEach(childArr::add);
        }

        // headingPath
        ArrayNode hpArr = obj.putArray("headingPath");
        if (chunk.headingPath() != null) {
            chunk.headingPath().forEach(hpArr::add);
        }

        // page / region / bbox
        obj.put("pageNo", chunk.pageNo());

        ArrayNode regArr = obj.putArray("regionIds");
        if (chunk.regionIds() != null) {
            chunk.regionIds().forEach(regArr::add);
        }

        if (chunk.bbox() != null) {
            ArrayNode bboxArr = obj.putArray("bbox");
            for (double v : chunk.bbox()) bboxArr.add(v);
        }

        // token / role
        obj.put("tokenCount", chunk.tokenCount());
        obj.put("blockRole", resolveBlockRole(chunk));

        // contentHash
        obj.put("contentHash", sha256(chunk.content()));

        // sourceSpans
        if (chunk.sourceSpans() != null) {
            obj.put("sourceSpans", chunk.sourceSpans());
        }

        // content (last for readability)
        if (chunk.content() != null) {
            obj.put("content", chunk.content());
        }

        return obj.toString();
    }

    // ========== MD ==========

    private void writeMarkdown(Path docDir, String docId, List<HierarchicalChunk> chunks) throws Exception {
        StringBuilder sb = new StringBuilder(chunks.size() * 512);

        sb.append("# Chunk Tree\n\n");
        sb.append("docId: ").append(docId).append("  \n");
        sb.append("total chunks: ").append(chunks.size()).append("  \n\n");
        sb.append("---\n\n");

        for (HierarchicalChunk chunk : chunks) {
            appendChunkMd(sb, chunk);
        }

        Files.writeString(docDir.resolve("chunks.md"), sb.toString());
    }

    private void appendChunkMd(StringBuilder sb, HierarchicalChunk chunk) {
        int level = chunk.chunkLevel();
        String indent = "  ".repeat(Math.min(level, 20));
        String childIndent = "  ".repeat(Math.min(level + 1, 20));

        String tag = resolveTag(chunk);
        String chunkId = "chunk_" + chunk.seq();

        // separator
        sb.append(indent).append("=".repeat(70)).append('\n');

        // header line
        sb.append(indent).append("**[").append(chunkId).append("]**");
        sb.append(" | Level ").append(chunk.chunkLevel());
        sb.append(" | ").append(chunk.tokenCount()).append(" tokens");
        if (chunk.pageNo() > 0) {
            sb.append(" | p.").append(chunk.pageNo());
        }
        sb.append(" | ").append(tag).append('\n');

        // headingPath
        List<String> hp = chunk.headingPath();
        if (hp != null && !hp.isEmpty()) {
            sb.append(indent).append("  Heading: ").append(String.join(" > ", hp)).append('\n');
        }

        // parent / children
        if (chunk.parentChunkId() != null) {
            sb.append(indent).append("  Parent: ").append(chunk.parentChunkId());
        } else {
            sb.append(indent).append("  Parent: (none)");
        }
        sb.append(" | Children: ");
        List<String> cids = chunk.childrenChunkIds();
        if (cids == null || cids.isEmpty()) {
            sb.append("(none)");
        } else {
            sb.append(String.join(", ", cids));
        }
        sb.append('\n');

        // regionIds
        List<String> rids = chunk.regionIds();
        if (rids != null && !rids.isEmpty()) {
            sb.append(indent).append("  Regions: ").append(String.join(", ", rids)).append('\n');
        }

        // content
        sb.append(indent).append("  ").append("─".repeat(68)).append('\n');

        String content = chunk.content();
        if (content != null && !content.isEmpty()) {
            // Truncate very long content in MD view
            if (content.length() > 2000) {
                sb.append(indent).append("  ").append(content, 0, 2000).append("\n");
                sb.append(indent).append("  ").append("… [truncated, ").append(content.length()).append(" chars total]").append('\n');
            } else {
                // Indent each line of content
                for (String line : content.split("\n")) {
                    sb.append(childIndent).append(line).append('\n');
                }
            }
        } else {
            sb.append(childIndent).append("(empty)").append('\n');
        }
        sb.append('\n');
    }

    // ========== Helpers ==========

    /** 从 metadata 中判定 blockRole，缺省为 "body"。 */
    private static String resolveBlockRole(HierarchicalChunk chunk) {
        if (chunk.metadata() != null) {
            String role = chunk.metadata().get("role");
            if (role != null) return role;
        }
        return "body";
    }

    /** 产出 MD 标签。 */
    private static String resolveTag(HierarchicalChunk chunk) {
        String role = resolveBlockRole(chunk);
        if ("header".equals(role)) return "[HEADER]";
        if ("footer".equals(role)) return "[FOOTER]";
        // Check if content looks like a table
        // (heuristic: contains markdown table separator)
        if (chunk.content() != null && chunk.content().contains("|---")) {
            return "[TABLE]";
        }
        return "[BODY]";
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(s != null ? s.getBytes(StandardCharsets.UTF_8) : new byte[0]);
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    private Path resolveDir(String docId) {
        return Path.of(config.getDir(), docId);
    }
}
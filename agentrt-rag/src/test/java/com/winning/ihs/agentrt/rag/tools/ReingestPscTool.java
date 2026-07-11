package com.winning.ihs.agentrt.rag.tools;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.BgeEmbedder;
import com.winning.ihs.agentrt.rag.ingest.HierarchicalChunker;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 单文档 reingest 工具(非 CI 单测)。从持久化 blocks.jsonl 重放 statement-aware 切分并写库,
 * 避免全量 83 篇重新 OCR。运行:
 *   mvn -pl agentrt-rag -Dtest=ReingestPscTool#run -DfailIfNoTests=false test
 */
@Tag("tool")
public class ReingestPscTool {

    static final String DOC_ID = "ui-eaf5bc0e";
    static final String SCOPE = "rag_uploads";
    static final String COLLECTION = "default";
    static final String TITLE = "《2022年美国肝病学会临床实践指南：原发性硬化性胆管炎和胆管癌的管理》摘译.pdf";
    static final String SOURCE_URI = "origin:" + TITLE;
    static final Path BLOCKS = Path.of(System.getProperty("user.dir"))
            .resolve("../backend/.run/data/rag-parse/" + DOC_ID + "/blocks.jsonl");

    static final ObjectMapper M = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    final JiebaSegmenter seg = new JiebaSegmenter();

    @Test
    void run() throws Exception {
        // 1. 读取持久化 blocks
        List<DocumentBlock> blocks = new ArrayList<>();
        for (String line : Files.readAllLines(BLOCKS)) {
            if (line.isBlank()) continue;
            blocks.add(M.readValue(line, DocumentBlock.class));
        }
        System.out.println("[reingest] loaded blocks=" + blocks.size() + " from " + BLOCKS.normalize());

        ParsedArtifact artifact = ParsedArtifact.success(TITLE, "application/pdf", "paddleocr-vl", "1.0",
                blocks.stream().mapToInt(DocumentBlock::pageNumber).max().orElse(0), null, blocks);

        // 2. statement-aware 切分
        ChunkOptions opts = new ChunkOptions(500, 80, false, true, 800, 0.12, true, true);
        HierarchicalChunker chunker = new HierarchicalChunker();
        List<HierarchicalChunk> hChunks = chunker.chunk(artifact, opts);

        // 3. before/after 展示
        printBreakdown(hChunks);

        // 4. embed + upsert
        RagProperties props = new RagProperties();
        props.getEmbedding().setApiKey(env("SILICONFLOW_API_KEY", "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd"));
        props.getEmbedding().setBaseUrl("https://api.siliconflow.cn");
        props.getEmbedding().setModel("BAAI/bge-m3");
        BgeEmbedder embedder = new BgeEmbedder(props);

        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(env("AGENTRT_DB_URL", "jdbc:postgresql://172.17.1.56:5432/agttest?ssl=false&sslmode=disable"));
        ds.setUsername(env("AGENTRT_DB_USER", "postgres"));
        ds.setPassword(env("AGENTRT_DB_PASS", "Postgres@123"));
        ds.setMaximumPoolSize(2);
        PgVectorStore store = new PgVectorStore(props, ds);

        List<String> texts = hChunks.stream()
                .map(hc -> (hc.contextPrefix() != null ? hc.contextPrefix() + "\n" : "") + hc.content())
                .collect(Collectors.toList());
        List<float[]> embs = embedder.embedBatch(texts);

        List<VectorRecord> records = new ArrayList<>();
        for (int i = 0; i < hChunks.size(); i++) {
            HierarchicalChunk hc = hChunks.get(i);
            boolean isParent = hc.metadata() != null && "parent".equals(hc.metadata().get("chunkRole"));
            String chunkId = DOC_ID + "#" + hc.seq();
            Map<String, String> meta = new LinkedHashMap<>();
            if (hc.metadata() != null) meta.putAll(hc.metadata());
            String parentId = translate(hc.parentChunkId());
            List<String> childIds = hc.childrenChunkIds().stream().map(this::translate).toList();
            if (parentId != null) meta.put("parentChunkId", parentId);
            if (!childIds.isEmpty()) meta.put("childrenChunkIds", jsonArr(childIds));
            if (hc.chunkLevel() > 0) meta.put("chunkLevel", String.valueOf(hc.chunkLevel()));
            if (!hc.headingPath().isEmpty()) meta.put("headingPath", String.join(" > ", hc.headingPath()));
            if (hc.pageNo() > 0) meta.put("pageNo", String.valueOf(hc.pageNo()));

            // A4: Parent 上下文块不参与 primary 检索 —— 不嵌入 + 空分词, 既不入 dense 也不入 lexical FTS,
            // 仍可经 getChunkById 作为 small-to-big / 上下文目标解析。
            float[] emb = isParent ? null : embs.get(i);
            String tokens = isParent ? "" : tokenize(hc.content());

            records.add(new VectorRecord(
                    chunkId, DOC_ID, COLLECTION, SCOPE, hc.seq(),
                    hc.content(), hc.contextPrefix(),
                    emb, hc.tokenCount(), meta, SOURCE_URI,
                    PgVectorStore.hashContent(hc.content()), TITLE, tokens,
                    parentId, childIds.isEmpty() ? null : jsonArr(childIds), hc.chunkLevel() > 0 ? hc.chunkLevel() : null,
                    hc.headingPath().isEmpty() ? null : jsonArr(hc.headingPath()),
                    hc.pageNo() > 0 ? hc.pageNo() : null,
                    hc.regionIds().isEmpty() ? null : jsonArr(hc.regionIds()), null, hc.sourceSpans()));
        }

        int deleted = store.deleteByDoc(DOC_ID, SCOPE, COLLECTION);
        store.upsert(records);
        System.out.println("[reingest] deleted old=" + deleted + " upserted=" + records.size());
        ds.close();
    }

    private void printBreakdown(List<HierarchicalChunk> chunks) {
        int parent = 0, evidence = 0, normal = 0;
        for (var c : chunks) {
            String role = c.metadata() != null ? c.metadata().get("chunkRole") : null;
            if ("parent".equals(role)) parent++;
            else if ("evidence".equals(role)) evidence++;
            else normal++;
        }
        System.out.println("========== CHUNK BREAKDOWN ==========");
        System.out.println("after: total=" + chunks.size() + " parent=" + parent
                + " evidence=" + evidence + " normal=" + normal);
        for (var c : chunks) {
            String role = c.metadata() != null ? c.metadata().getOrDefault("chunkRole", "normal") : "normal";
            String ord = c.metadata() != null ? c.metadata().getOrDefault("statementOrdinal", "") : "";
            String head = c.content().replaceAll("\\s+", " ");
            System.out.printf("  seq=%d L%d %-8s ord=%-3s p=%d :: %s%n",
                    c.seq(), c.chunkLevel(), role, ord, c.pageNo(),
                    head.substring(0, Math.min(60, head.length())));
        }
        System.out.println("=====================================");
    }

    private String translate(String local) {
        if (local == null || !local.startsWith("chunk_")) return local;
        try { return DOC_ID + "#" + Integer.parseInt(local.substring(6)); }
        catch (NumberFormatException e) { return local; }
    }
    private String jsonArr(List<String> xs) {
        return "[" + xs.stream().map(x -> "\"" + x + "\"").collect(Collectors.joining(",")) + "]";
    }
    private String tokenize(String t) {
        if (t == null || t.isEmpty()) return "";
        return seg.sentenceProcess(t).stream().filter(w -> !w.isBlank()).collect(Collectors.joining(" "));
    }
    private static String env(String k, String def) {
        String v = System.getenv(k);
        return v != null && !v.isBlank() ? v : def;
    }
}

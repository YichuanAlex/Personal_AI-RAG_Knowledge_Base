package com.winning.ihs.agentrt.rag.ingest;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 文档摄入管线 —— 线性流水：Reader → Chunker → (Contextualizer) → Jieba分词 → Embedder → VectorStore.upsert。
 */
public class IngestionPipeline {

    private static final Logger log = LoggerFactory.getLogger(IngestionPipeline.class);

    private final RagChunker chunker;
    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagProperties properties;
    private final JiebaSegmenter segmenter = new JiebaSegmenter();
    private final Contextualizer contextualizer;
    private final PdfDocumentReader pdfReader;
    private final MedicalEntityTagger tagger;

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                             RagVectorStore vectorStore, RagProperties properties,
                             Contextualizer contextualizer, PdfDocumentReader pdfReader,
                             MedicalEntityTagger tagger) {
        this.chunker = chunker;
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.contextualizer = contextualizer;
        this.pdfReader = pdfReader;
        this.tagger = tagger;
    }

    public IngestResult execute(IngestRequest request) {
        List<String> failures = new ArrayList<>();
        String docId = request.docId();
        String collection = notEmpty(request.collection(), "default");
        String scope = request.workspaceScope() != null ? request.workspaceScope() : "";
        IngestOptions options = request.options() != null ? request.options() : IngestOptions.DEFAULT;

        // ① Reader: 解析为 ParsedDocument
        ParsedDocument parsed = readDocument(request.source());

        // ② Chunker: 切块
        ChunkOptions chunkOpts = new ChunkOptions(
                properties.getChunk().getSizeTokens(),
                properties.getChunk().getOverlapTokens(),
                options.contextualEnabled() && properties.getChunk().getContextual().isEnabled()
        );
        List<Chunk> chunks = chunker.chunk(parsed, chunkOpts);
        log.info("Ingestion: docId={} parsed into {} chunks", docId, chunks.size());

        // ③ Contextualizer: LLM 生成上下文前缀（Phase 2）
        if (options.contextualEnabled() && properties.getChunk().getContextual().isEnabled()
                && contextualizer != null) {
            List<String> prefixes = contextualizer.contextualize(chunks, parsed.title());
            for (int i = 0; i < chunks.size() && i < prefixes.size(); i++) {
                String prefix = prefixes.get(i);
                if (prefix != null && !prefix.isEmpty()) {
                    Chunk old = chunks.get(i);
                    chunks.set(i, new Chunk(old.seq(), old.content(), prefix, old.tokenCount(), old.metadata()));
                }
            }
            long withPrefix = chunks.stream().filter(c -> c.contextPrefix() != null).count();
            log.info("Ingestion: docId={} contextualized {}/{} chunks", docId, withPrefix, chunks.size());
        }

        // ③.5 Medical entity tagging: 为每个 chunk 标疾病/药物/科室（Phase 3）
        Map<Integer, Map<String, String>> medicalTags = new LinkedHashMap<>();
        if (tagger != null) {
            for (Chunk c : chunks) {
                Map<String, String> tags = tagger.tag(c.content());
                if (!tags.isEmpty()) {
                    medicalTags.put(c.seq(), tags);
                }
            }
            if (!medicalTags.isEmpty()) {
                log.info("Ingestion: docId={} tagged {} chunks with medical entities", docId, medicalTags.size());
            }
        }

        // ④ Embedder: 批量向量化
        List<String> texts = chunks.stream()
                .map(c -> (c.contextPrefix() != null ? c.contextPrefix() + "\n" : "") + c.content())
                .toList();

        List<float[]> embeddings;
        try {
            embeddings = embedder.embedBatch(texts);
        } catch (Exception e) {
            log.warn("Embedding failed for docId={}, fallback to BM25-only: {}", docId, e.getMessage());
            // embedding 不可用时仍入库（embedding 列空），检索期走 BM25 兜底
            embeddings = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) embeddings.add(null);
            failures.add("embedding failed: " + e.getMessage());
        }

        // ⑤ 构建 VectorRecord 并写库
        // 若允许覆盖，先删旧
        if (options.allowOverwrite()) {
            vectorStore.deleteByDoc(docId, scope, collection);
        }

        List<VectorRecord> records = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            String chunkId = docId + "#" + c.seq();
            float[] emb = i < embeddings.size() ? embeddings.get(i) : null;

            // 合并文档级 metadata + chunk 级 metadata + 医疗实体标签
            Map<String, String> mergedMeta = new LinkedHashMap<>();
            if (parsed.metadata() != null) mergedMeta.putAll(parsed.metadata());
            if (c.metadata() != null) mergedMeta.putAll(c.metadata());
            Map<String, String> medTags = medicalTags.get(c.seq());
            if (medTags != null) mergedMeta.putAll(medTags);

            records.add(new VectorRecord(
                    chunkId, docId, collection, scope, c.seq(),
                    c.content(), c.contextPrefix(),
                    emb, c.tokenCount(),
                    mergedMeta,
                    parsed.sourceUri(),
                    PgVectorStore.hashContent(c.content()),
                    parsed.title(),
                    tokenizeChinese(c.content())       // jieba 分词，空格分隔
            ));
        }

        vectorStore.upsert(records);

        int embeddedCount = (int) embeddings.stream().filter(Objects::nonNull).count();
        String format = parsed.metadata() != null ? parsed.metadata().getOrDefault("format", "text") : "text";
        int parsedChars = parsed.content() != null ? parsed.content().length() : 0;
        String status = failures.isEmpty() ? (chunks.isEmpty() ? "failed" : "success")
                : (chunks.isEmpty() ? "failed" : "partial");

        return new IngestResult(1, chunks.size(), embeddedCount,
                format, parsedChars, status, failures);
    }

    /** 支持纯文本/Markdown/PDF/HTML。PDF 走 PdfDocumentReader，HTML 走 HtmlDocumentReader。 */
    private ParsedDocument readDocument(DocumentSource source) {
        String title = source.title() != null ? source.title() : "untitled";
        String format = source.format() != null ? source.format().toLowerCase() : "text";

        if ("pdf".equals(format)) {
            // 优先用 rawBytes，其次尝试从 content 恢复（旧协议兼容）
            byte[] pdfBytes = source.rawBytes() != null && source.rawBytes().length > 0
                    ? source.rawBytes()
                    : (source.content() != null ? source.content().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1) : null);
            if (pdfBytes != null) {
                ParsedDocument parsed = readPdf(pdfBytes, title, source.uri());
                if (parsed != null) return parsed;
            }
            log.warn("PDF parsing failed, falling back to raw content for '{}'", title);
        }

        if ("html".equals(format)) {
            ParsedDocument parsed = readHtml(source.content(), title, source.uri());
            if (parsed != null) return parsed;
            log.warn("HTML parsing failed, falling back to raw content for '{}'", title);
        }

        return new ParsedDocument(title, source.content(), Map.of(), source.uri());
    }

    private ParsedDocument readPdf(byte[] pdfBytes, String title, String uri) {
        if (pdfReader == null) {
            log.warn("PdfDocumentReader not available, skipping PDF: '{}'", title);
            return null;
        }
        return pdfReader.read(pdfBytes, title, uri);
    }

    /** HTML 清洗：去 script/style，保留标题/段落/列表/表格/链接文本。 */
    private ParsedDocument readHtml(String html, String title, String uri) {
        if (html == null || html.isBlank()) return null;
        try {
            // 去 script/style 标签及其内容
            String cleaned = html.replaceAll("(?si)<script[^>]*>.*?</script>", " ")
                    .replaceAll("(?si)<style[^>]*>.*?</style>", " ")
                    .replaceAll("<[^>]+>", " ")
                    .replaceAll("&nbsp;", " ")
                    .replaceAll("&amp;", "&")
                    .replaceAll("&lt;", "<")
                    .replaceAll("&gt;", ">")
                    .replaceAll("&quot;", "\"")
                    .replaceAll("&#\\d+;", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            if (cleaned.isEmpty()) {
                log.warn("HTML cleaned to empty for '{}'", title);
                return null;
            }
            log.info("HTML reader extracted {} chars from '{}'", cleaned.length(), title);
            return new ParsedDocument(title, cleaned, Map.of("format", "html"), uri);
        } catch (Exception e) {
            log.warn("HTML parse failed for '{}': {}", title, e.getMessage());
            return null;
        }
    }

    private static String notEmpty(String val, String defaultVal) {
        return val != null && !val.isEmpty() ? val : defaultVal;
    }

    /** jieba 中文分词，输出空格分隔的 token 串，用于 BM25 全文检索索引。 */
    private String tokenizeChinese(String text) {
        if (text == null || text.isEmpty()) return "";
        return segmenter.sentenceProcess(text).stream()
                .filter(w -> !w.isBlank())
                .collect(Collectors.joining(" "));
    }
}

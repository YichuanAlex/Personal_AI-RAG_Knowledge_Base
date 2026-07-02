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
 * 文档摄入管线 —— 线性流水：ReaderRegistry → Chunker → (Contextualizer) → Jieba分词 → Embedder → VectorStore.upsert。
 *
 * <p>P1 重构：走 {@link ReaderRegistry} 分发不同格式到对应 Reader（Tika/JSoup/PDFBox/...）。
 * 删除旧的内联正则 HTML 清洗方法。</p>
 */
public class IngestionPipeline {

    private static final Logger log = LoggerFactory.getLogger(IngestionPipeline.class);

    private final RagChunker chunker;
    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagProperties properties;
    private final JiebaSegmenter segmenter = new JiebaSegmenter();
    private final Contextualizer contextualizer;
    private final ReaderRegistry readerRegistry;
    private final MedicalEntityTagger tagger;

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                             RagVectorStore vectorStore, RagProperties properties,
                             Contextualizer contextualizer, ReaderRegistry readerRegistry,
                             MedicalEntityTagger tagger) {
        this.chunker = chunker;
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.contextualizer = contextualizer;
        this.readerRegistry = readerRegistry;
        this.tagger = tagger;
    }


    public IngestResult execute(IngestRequest request) {
        List<String> failures = new ArrayList<>();
        String docId = request.docId();
        String collection = notEmpty(request.collection(), "default");
        String scope = request.workspaceScope() != null ? request.workspaceScope() : "";
        IngestOptions options = request.options() != null ? request.options() : IngestOptions.DEFAULT;

        // ① Reader: 解析为 ParsedDocument（通过 ReaderRegistry）
        ParsedDocument parsed = readDocument(request.source());

        // ② Chunker: 切块
        ChunkOptions chunkOpts = new ChunkOptions(
                properties.getChunk().getSizeTokens(),
                properties.getChunk().getOverlapTokens(),
                options.contextualEnabled() && properties.getChunk().getContextual().isEnabled()
        );
        List<Chunk> chunks = chunker.chunk(parsed, chunkOpts);
        log.info("Ingestion: docId={} parsed into {} chunks", docId, chunks.size());

        // ③ Contextualizer: LLM 生成上下文前缀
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

        // ③.5 Medical entity tagging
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
            embeddings = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) embeddings.add(null);
            failures.add("embedding failed: " + e.getMessage());
        }

        // ⑤ 构建 VectorRecord 并写库
        if (options.allowOverwrite()) {
            vectorStore.deleteByDoc(docId, scope, collection);
        }

        List<VectorRecord> records = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            String chunkId = docId + "#" + c.seq();
            float[] emb = i < embeddings.size() ? embeddings.get(i) : null;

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
                    tokenizeChinese(c.content())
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

    /**
     * 通过 ReaderRegistry 解析文档。
     * <ol>
     *   <li>优先 rawBytes：Tika.detect() → MIME → Registry.resolve() → Reader.read()</li>
     *   <li>无 rawBytes：从 format hint 推断 MIME（如 "html"→"text/html"）→ Registry.resolve()</li>
     *   <li>无 rawBytes 且无 format：纯文本 content 字符串透传</li>
     *   <li>Reader 返回 null：降级到 content 字符串透传</li>
     * </ol>
     */
    private ParsedDocument readDocument(DocumentSource source) {
        String title = source.title() != null ? source.title() : "untitled";
        String uri = source.uri();

        // 路径 A：有 rawBytes → 走 ReaderRegistry
        byte[] rawBytes = source.rawBytes();
        if (rawBytes != null && rawBytes.length > 0) {
            String mimeType = detectMime(rawBytes);
            RagDocumentReader reader = readerRegistry.resolve(mimeType);
            if (reader != null) {
                try {
                    ParsedDocument parsed = reader.read(rawBytes, title, uri);
                    if (parsed != null) {
                        log.info("Ingestion: docId format={} mime={} reader={} chars={}",
                                parsed.metadata() != null ? parsed.metadata().get("format") : "?",
                                mimeType,
                                reader.getClass().getSimpleName(),
                                parsed.content() != null ? parsed.content().length() : 0);
                        return parsed;
                    }
                    // P3: PDFBox 返回 null（扫描件无文本层）→ 尝试 OCR
                    if ("application/pdf".equals(mimeType)) {
                        RagDocumentReader ocrReader = readerRegistry.resolve("image/png");
                        if (ocrReader != null && !ocrReader.getClass().getSimpleName().contains("Noop")) {
                            log.info("Ingestion: PDF reader returned null for '{}', trying OCR fallback", title);
                            ParsedDocument ocrParsed = ocrReader.read(rawBytes, title, uri);
                            if (ocrParsed != null) return ocrParsed;
                        }
                    }
                } catch (Exception e) {
                    log.warn("Ingestion: reader {} threw for '{}': {}",
                            reader.getClass().getSimpleName(), title, e.getMessage());
                }
            }
            log.warn("Ingestion: no reader resolved for mime={} '{}', falling back to raw content", mimeType, title);
            // 兜底：尝试将 rawBytes 解码为 UTF-8 文本
            String fallback = fallbackText(rawBytes);
            if (fallback != null && !fallback.isBlank()) {
                return new ParsedDocument(title, fallback, Map.of("format", "text", "extractionMethod", "native"), uri);
            }
            return null;
        }

        // 路径 B：无 rawBytes → 从 format hint 推断
        String content = source.content();
        if (content == null || content.isBlank()) {
            log.warn("Ingestion: empty content for '{}'", title);
            return new ParsedDocument(title, "", Map.of("format", "text"), uri);
        }

        String formatHint = source.format() != null ? source.format().toLowerCase().trim() : "text";
        String mimeType = formatToMime(formatHint);

        // 若有 Reader 且是非 text 格式，尝试走 Reader
        if (!"text".equals(formatHint) && !"markdown".equals(formatHint) && !"md".equals(formatHint)) {
            RagDocumentReader reader = readerRegistry.resolve(mimeType);
            if (reader != null) {
                try {
                    byte[] contentBytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    ParsedDocument parsed = reader.read(contentBytes, title, uri);
                    if (parsed != null) return parsed;
                } catch (Exception e) {
                    log.warn("Ingestion: reader {} failed for content-based '{}': {}",
                            reader.getClass().getSimpleName(), title, e.getMessage());
                }
            }
        }

        // 路径 C：纯文本/Markdown/兜底 → 直接透传
        return new ParsedDocument(title, content, Map.of("format", formatHint), uri);
    }

    private static final org.apache.tika.Tika tika = new org.apache.tika.Tika();

    /** 用 Tika 检测字节的 MIME 类型。 */
    private String detectMime(byte[] bytes) {
        try {
            return tika.detect(bytes);
        } catch (Exception e) {
            log.debug("Tika.detect failed: {}", e.getMessage());
            return "application/octet-stream";
        }
    }

    /** format hint → MIME 映射。 */
    private String formatToMime(String format) {
        return switch (format) {
            case "html", "htm" -> "text/html";
            case "pdf" -> "application/pdf";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "epub" -> "application/epub+zip";
            case "csv" -> "text/csv";
            case "xml" -> "application/xml";
            default -> "text/plain";
        };
    }

    /** 将 rawBytes 解码为 UTF-8 文本的兜底方法。 */
    private String fallbackText(byte[] bytes) {
        try {
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static String notEmpty(String val, String defaultVal) {
        return val != null && !val.isEmpty() ? val : defaultVal;
    }

    private String tokenizeChinese(String text) {
        if (text == null || text.isEmpty()) return "";
        return segmenter.sentenceProcess(text).stream()
                .filter(w -> !w.isBlank())
                .collect(Collectors.joining(" "));
    }
}

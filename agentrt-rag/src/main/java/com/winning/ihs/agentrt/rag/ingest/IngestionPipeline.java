package com.winning.ihs.agentrt.rag.ingest;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 文档摄入管线 —— 线性流水：ReaderRegistry → Chunker → (Contextualizer) → Jieba分词 → Embedder → VectorStore.upsert。
 */
public class IngestionPipeline {

    private static final Logger log = LoggerFactory.getLogger(IngestionPipeline.class);
    private static final org.apache.tika.Tika tika = new org.apache.tika.Tika();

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

        ParsedDocument parsed = readDocument(request.source());
        if (parsed == null || parsed.content() == null || parsed.content().isBlank()) {
            return new IngestResult(0, 0, 0, request.source().format(), 0, "failed", List.of("empty or unparseable document"));
        }

        ChunkOptions chunkOpts = new ChunkOptions(
                properties.getChunk().getSizeTokens(),
                properties.getChunk().getOverlapTokens(),
                options.contextualEnabled() && properties.getChunk().getContextual().isEnabled()
        );
        List<Chunk> chunks = chunker.chunk(parsed, chunkOpts);
        log.info("Ingestion: docId={} parsed into {} chunks", docId, chunks.size());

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
        }

        Map<Integer, Map<String, String>> medicalTags = new LinkedHashMap<>();
        if (tagger != null) {
            for (Chunk c : chunks) {
                Map<String, String> tags = tagger.tag(c.content());
                if (!tags.isEmpty()) medicalTags.put(c.seq(), tags);
            }
        }

        List<String> texts = chunks.stream()
                .map(c -> (c.contextPrefix() != null ? c.contextPrefix() + "\n" : "") + c.content())
                .toList();

        List<float[]> embeddings;
        try { embeddings = embedder.embedBatch(texts); }
        catch (Exception e) {
            embeddings = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) embeddings.add(null);
            failures.add("embedding failed: " + e.getMessage());
        }

        if (options.allowOverwrite()) vectorStore.deleteByDoc(docId, scope, collection);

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
            records.add(new VectorRecord(chunkId, docId, collection, scope, c.seq(),
                    c.content(), c.contextPrefix(), emb, c.tokenCount(),
                    mergedMeta, parsed.sourceUri(), PgVectorStore.hashContent(c.content()),
                    parsed.title(), tokenizeChinese(c.content())));
        }

        vectorStore.upsert(records);
        int embeddedCount = (int) embeddings.stream().filter(Objects::nonNull).count();
        String status = failures.isEmpty() ? "success" : "partial";
        return new IngestResult(1, chunks.size(), embeddedCount, "text", parsed.content().length(), status, failures);
    }

    private ParsedDocument readDocument(DocumentSource source) {
        String title = source.title() != null ? source.title() : "untitled";
        String uri = source.uri();
        byte[] rawBytes = source.rawBytes();

        if (rawBytes != null && rawBytes.length > 0) {
            String mimeType = detectMime(rawBytes);
            RagDocumentReader reader = readerRegistry != null ? readerRegistry.resolve(mimeType) : null;
            if (reader != null) {
                try {
                    ParsedDocument parsed = reader.read(rawBytes, title, uri);
                    if (parsed != null) return parsed;
                } catch (Exception e) { log.warn("Reader {} failed: {}", reader.getClass().getSimpleName(), e.getMessage()); }
            }
            String fallback = fallbackText(rawBytes);
            if (fallback != null && !fallback.isBlank()) return new ParsedDocument(title, fallback, Map.of("format", "text"), uri);
            return null;
        }

        String content = source.content();
        if (content == null || content.isBlank()) return new ParsedDocument(title, "", Map.of("format", "text"), uri);
        String formatHint = source.format() != null ? source.format().toLowerCase().trim() : "text";
        if (!"text".equals(formatHint) && !"markdown".equals(formatHint) && !"md".equals(formatHint)) {
            RagDocumentReader reader = readerRegistry != null ? readerRegistry.resolve(formatToMime(formatHint)) : null;
            if (reader != null) {
                try {
                    byte[] contentBytes = content.getBytes(StandardCharsets.UTF_8);
                    ParsedDocument parsed = reader.read(contentBytes, title, uri);
                    if (parsed != null) return parsed;
                } catch (Exception e) { log.warn("Reader {} failed: {}", reader.getClass().getSimpleName(), e.getMessage()); }
            }
        }
        return new ParsedDocument(title, content, Map.of("format", formatHint), uri);
    }

    private String detectMime(byte[] bytes) {
        try { return tika.detect(bytes); }
        catch (Exception e) { return "application/octet-stream"; }
    }

    private String formatToMime(String format) {
        return switch (format) {
            case "html", "htm" -> "text/html";
            case "pdf" -> "application/pdf";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            default -> "text/plain";
        };
    }

    private String fallbackText(byte[] bytes) {
        try { return new String(bytes, StandardCharsets.UTF_8); } catch (Exception e) { return null; }
    }

    private static String notEmpty(String val, String defaultVal) { return val != null && !val.isEmpty() ? val : defaultVal; }

    private String tokenizeChinese(String text) {
        if (text == null || text.isEmpty()) return "";
        return segmenter.sentenceProcess(text).stream().filter(w -> !w.isBlank()).collect(java.util.stream.Collectors.joining(" "));
    }
}

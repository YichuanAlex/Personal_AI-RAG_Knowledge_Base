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
    private static final String BLOCK_OFFSETS_META = "_blockOffsets";

    private static final String ANSI_RED = "\u001b[31m";
    private static final String ANSI_YELLOW = "\u001b[33m";
    private static final String ANSI_GREEN = "\u001b[32m";
    private static final String ANSI_RESET = "\u001b[0m";

    private final RagChunker chunker;
    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagProperties properties;
    private final JiebaSegmenter segmenter = new JiebaSegmenter();
    private final Contextualizer contextualizer;
    private final ReaderRegistry readerRegistry;
    private final MedicalEntityTagger tagger;
    private final ParserEngineRegistry parserEngineRegistry;
    private final QualityGate qualityGate;
    private final VisionCrossChecker visionChecker;
    private final ArtifactPersister artifactPersister;

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                              RagVectorStore vectorStore, RagProperties properties,
                              Contextualizer contextualizer, ReaderRegistry readerRegistry,
                              MedicalEntityTagger tagger) {
        this(chunker, embedder, vectorStore, properties, contextualizer, readerRegistry, tagger,
                null, null, null, null);
    }

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                              RagVectorStore vectorStore, RagProperties properties,
                              Contextualizer contextualizer, ReaderRegistry readerRegistry,
                              MedicalEntityTagger tagger,
                              ParserEngineRegistry parserEngineRegistry,
                              QualityGate qualityGate) {
        this(chunker, embedder, vectorStore, properties, contextualizer, readerRegistry, tagger,
                parserEngineRegistry, qualityGate, null, null);
    }

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                              RagVectorStore vectorStore, RagProperties properties,
                              Contextualizer contextualizer, ReaderRegistry readerRegistry,
                              MedicalEntityTagger tagger,
                              ParserEngineRegistry parserEngineRegistry,
                              QualityGate qualityGate,
                              VisionCrossChecker visionChecker) {
        this(chunker, embedder, vectorStore, properties, contextualizer, readerRegistry, tagger,
                parserEngineRegistry, qualityGate, visionChecker, null);
    }

    public IngestionPipeline(RagChunker chunker, RagEmbedder embedder,
                              RagVectorStore vectorStore, RagProperties properties,
                              Contextualizer contextualizer, ReaderRegistry readerRegistry,
                              MedicalEntityTagger tagger,
                              ParserEngineRegistry parserEngineRegistry,
                              QualityGate qualityGate,
                              VisionCrossChecker visionChecker,
                              ArtifactPersister artifactPersister) {
        this.chunker = chunker;
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.contextualizer = contextualizer;
        this.readerRegistry = readerRegistry;
        this.tagger = tagger;
        this.parserEngineRegistry = parserEngineRegistry;
        this.qualityGate = qualityGate;
        this.visionChecker = visionChecker;
        this.artifactPersister = artifactPersister;
    }


    public IngestResult execute(IngestRequest request) {
        List<String> failures = new ArrayList<>();
        String docId = request.docId();
        String collection = notEmpty(request.collection(), "default");
        String scope = request.workspaceScope() != null ? request.workspaceScope() : "";
        IngestOptions options = request.options() != null ? request.options() : IngestOptions.DEFAULT;

        ReadResult readResult = readDocument(request.source(), docId);
        ParsedDocument parsed = readResult.document;
        if (parsed == null) {
            log.error("{}FATAL:{} readDocument returned null for docId={}. Parser is unavailable or failed.",
                    ANSI_RED, ANSI_RESET, docId);
            return new IngestResult(1, 0, 0, "unknown", 0, "failed",
                    List.of("parser_unavailable"), "none", "0", false,
                    IngestResult.QualityInfo.EMPTY);
        }

        ParsedArtifact artifact = readResult.artifact;
        Map<String, String> parsedMeta = parsed.metadata() != null ? parsed.metadata() : Map.of();
        String parserName = parsedMeta.getOrDefault("_parserName", "unknown");
        String parserVersion = parsedMeta.getOrDefault("_parserVersion", "0");
        boolean parserAvailable = "true".equals(parsedMeta.get("_parserAvailable"));

        // ①.5 KB-scoped 幂等去重: 同 (collection, scope) 内相同 normalized content 的其它文档 → SKIP / REPLACE。
        // SKIP(默认): 阻止同一 PDF 重复上传得到第二份。
        // REPLACE(forceReingest=true): 删旧重灌 —— 供 parser/chunker 修复后重新处理, content hash 相同不阻止重处理。
        // 不同 KB 允许存在相同文档。
        String docHash = normalizedDocHash(parsed.content());
        String ingestDecision = "INSERT";
        if (docHash != null) {
            List<String> dupDocIds = vectorStore.findDocIdsByContentHash(docHash, scope, collection).stream()
                    .filter(id -> id != null && !id.equals(docId))
                    .collect(Collectors.toList());
            if (!dupDocIds.isEmpty()) {
                if (!options.forceReingest()) {
                    log.warn("{}Ingestion:{} docId={} decision=SKIP —— KB(collection={}, scope={}) 内已存在相同内容文档 {} (contentHash={}). 传 forceReingest=true 可覆盖。",
                            ANSI_YELLOW, ANSI_RESET, docId, collection, scope, dupDocIds, docHash);
                    return new IngestResult(1, 0, 0, "duplicate",
                            parsed.content() != null ? parsed.content().length() : 0,
                            "skipped_duplicate",
                            List.of("duplicate_of:" + String.join(",", dupDocIds)),
                            "dedup", "0", true, IngestResult.QualityInfo.EMPTY);
                }
                ingestDecision = "REPLACE";
                for (String dup : dupDocIds) {
                    int del = vectorStore.deleteByDoc(dup, scope, collection);
                    log.warn("{}Ingestion:{} docId={} decision=REPLACE —— 删除同 KB 重复文档 {} ({} chunks)",
                            ANSI_YELLOW, ANSI_RESET, docId, dup, del);
                }
            }
        }
        log.info("Ingestion: docId={} ingestDecision={} contentHash={}", docId, ingestDecision, docHash);

        // ② Chunker: 切块
        ChunkOptions chunkOpts = new ChunkOptions(
                properties.getChunk().getSizeTokens(),
                properties.getChunk().getOverlapTokens(),
                options.contextualEnabled() && properties.getChunk().getContextual().isEnabled(),
                properties.getChunk().isHierarchicalEnabled(),
                properties.getChunk().getMaxTokensHardLimit(),
                properties.getChunk().getForcedSplitOverlapRatio(),
                properties.getChunk().isRepeatTableHeader(),
                properties.getChunk().isKeepHeaderFooterBlocks()
        );

        // ParserEngine 路径且 blocks 非空时走 hierarchical chunking
        boolean hasBlocks = artifact != null && artifact.blocks() != null && !artifact.blocks().isEmpty();
        List<HierarchicalChunk> hChunks;
        if (hasBlocks && chunkOpts.hierarchicalEnabled()) {
            hChunks = chunker.chunk(artifact, chunkOpts);
        } else {
            List<Chunk> flatChunks = chunker.chunk(parsed, chunkOpts);
            hChunks = flatChunks.stream()
                    .map(c -> HierarchicalChunk.fromChunk(c, null, List.of(), 0, List.of(), List.of(), null, 0, null))
                    .toList();
        }
        List<Chunk> chunks = hChunks.stream().map(HierarchicalChunk::toChunk).toList();
        log.info("Ingestion: docId={} parsed into {} chunks (hierarchical={})", docId, chunks.size(), chunkOpts.hierarchicalEnabled());

        // ②.5 Chunk artifact white-box dump (only for hierarchical path with artifact)
        if (hasBlocks && chunkOpts.hierarchicalEnabled() && artifact != null) {
            try {
                var propsArtifact = properties.getArtifact();
                // ChunkArtifactWriter — written by Flash-2, loaded reflectively until available
                Class<?> writerClass = Class.forName("com.winning.ihs.agentrt.rag.ingest.ChunkArtifactWriter");
                Object writer = writerClass.getDeclaredConstructor(propsArtifact.getClass()).newInstance(propsArtifact);
                writerClass.getMethod("write", String.class, List.class).invoke(writer, docId, hChunks);
                // ChunkLedger — written by Flash-3
                Class<?> ledgerClass = Class.forName("com.winning.ihs.agentrt.rag.ingest.ChunkLedger");
                Object rep = ledgerClass.getMethod("inspect", Object.class, List.class).invoke(null, artifact, hChunks);
                writerClass.getMethod("writeLedger", String.class, Object.class).invoke(writer, docId, rep);
                log.info("Ingestion: chunk artifact + ledger written for docId={} (hierarchical={})", docId, hChunks.size());
            } catch (ClassNotFoundException e) {
                log.info("Ingestion: ChunkArtifactWriter/ChunkLedger not yet available, skipping artifact dump for docId={}", docId);
            } catch (Exception e) {
                log.warn("Ingestion: chunk artifact write failed for docId={}: {}", docId, e.getMessage());
            }
        }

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
        for (int i = 0; i < hChunks.size(); i++) {
            HierarchicalChunk hc = hChunks.get(i);
            Chunk c = hc.toChunk();
            String chunkId = docId + "#" + c.seq();
            float[] emb = i < embeddings.size() ? embeddings.get(i) : null;

            Map<String, String> mergedMeta = new LinkedHashMap<>();
            if (parsed.metadata() != null) mergedMeta.putAll(parsed.metadata());
            if (c.metadata() != null) mergedMeta.putAll(c.metadata());
            if (parsedMeta.containsKey(BLOCK_OFFSETS_META)) {
                mergedMeta.putAll(resolveBlockMeta(parsed.content(), c.content(), parsedMeta.get(BLOCK_OFFSETS_META)));
                mergedMeta.remove(BLOCK_OFFSETS_META);
            }
            Map<String, String> medTags = medicalTags.get(c.seq());
            if (medTags != null) mergedMeta.putAll(medTags);

            String dbParentId = translateChunkId(hc.parentChunkId(), docId);
            List<String> dbChildrenIds = translateChunkIds(hc.childrenChunkIds(), docId);

            if (dbParentId != null) mergedMeta.put("parentChunkId", dbParentId);
            if (!dbChildrenIds.isEmpty())
                mergedMeta.put("childrenChunkIds", "[" + String.join(",", dbChildrenIds.stream().map(id -> "\"" + id + "\"").toList()) + "]");
            if (hc.chunkLevel() > 0) mergedMeta.put("chunkLevel", String.valueOf(hc.chunkLevel()));
            if (hc.headingPath() != null && !hc.headingPath().isEmpty())
                mergedMeta.put("headingPath", String.join(" > ", hc.headingPath()));
            if (hc.pageNo() > 0) mergedMeta.put("pageNo", String.valueOf(hc.pageNo()));

            String childrenJson = !dbChildrenIds.isEmpty()
                    ? "[" + String.join(",", dbChildrenIds.stream().map(id -> "\"" + id + "\"").toList()) + "]"
                    : null;
            String headingPathJson = hc.headingPath() != null && !hc.headingPath().isEmpty()
                    ? "[" + String.join(",", hc.headingPath().stream().map(h -> "\"" + h + "\"").toList()) + "]"
                    : null;
            String regionIdsJson = hc.regionIds() != null && !hc.regionIds().isEmpty()
                    ? "[" + String.join(",", hc.regionIds().stream().map(id -> "\"" + id + "\"").toList()) + "]"
                    : null;
            String bboxJson = hc.bbox() != null
                    ? "[" + hc.bbox()[0] + "," + hc.bbox()[1] + "," + hc.bbox()[2] + "," + hc.bbox()[3] + "]"
                    : null;

            records.add(new VectorRecord(
                    chunkId, docId, collection, scope, c.seq(),
                    c.content(), c.contextPrefix(),
                    emb, c.tokenCount(),
                    mergedMeta,
                    parsed.sourceUri(),
                    PgVectorStore.hashContent(c.content()),
                    parsed.title(),
                    tokenizeChinese(c.content()),
                    dbParentId,
                    childrenJson,
                    hc.chunkLevel(),
                    headingPathJson,
                    hc.pageNo() > 0 ? hc.pageNo() : null,
                    regionIdsJson,
                    bboxJson,
                    hc.sourceSpans()
            ));
        }

        vectorStore.upsert(records);
        // 记录文档级 content hash, 供后续 KB 去重比对
        if (docHash != null) {
            vectorStore.setDocContentHash(docId, docHash);
        }

        int embeddedCount = (int) embeddings.stream().filter(Objects::nonNull).count();
        String format = parsed.metadata() != null ? parsed.metadata().getOrDefault("format", "text") : "text";
        int parsedChars = parsed.content() != null ? parsed.content().length() : 0;
        String status = failures.isEmpty() ? (chunks.isEmpty() ? "failed" : "success")
                : (chunks.isEmpty() ? "failed" : "partial");

        IngestResult.QualityInfo quality = computeQuality(chunks, embeddedCount, parsedChars);

        return new IngestResult(1, chunks.size(), embeddedCount,
                format, parsedChars, status, failures,
                parserName, parserVersion, parserAvailable,
                quality);
    }

    private IngestResult.QualityInfo computeQuality(List<Chunk> chunks, int embeddedCount, int parsedChars) {
        if (chunks.isEmpty()) return IngestResult.QualityInfo.EMPTY;
        List<String> warnings = new ArrayList<>();
        int totalChars = 0;
        int maxChars = 0;
        int shortCount = 0;
        int emptyCount = 0;
        int chineseChars = 0;
        int totalNonWs = 0;

        for (Chunk c : chunks) {
            String text = c.content() != null ? c.content() : "";
            int len = text.length();
            totalChars += len;
            if (len > maxChars) maxChars = len;
            if (len < 20) shortCount++;
            if (text.isBlank()) emptyCount++;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (Character.isWhitespace(ch)) continue;
                totalNonWs++;
                if (Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                        || Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                        || (ch >= 0x4E00 && ch <= 0x9FFF)
                        || (ch >= 0x3400 && ch <= 0x4DBF)) {
                    chineseChars++;
                }
            }
        }

        int avgChars = totalChars / chunks.size();
        double embeddingRatio = (double) embeddedCount / chunks.size();
        double chineseCharRatio = totalNonWs > 0 ? (double) chineseChars / totalNonWs : 0;

        double contentScore = Math.min(1.0, (double) avgChars / 500.0);
        double embedScore = embeddingRatio;
        double shortPenalty = 1.0 - Math.min(0.5, (double) shortCount / chunks.size() * 0.5);
        double qualityScore = Math.round((contentScore * 0.35 + embedScore * 0.4 + shortPenalty * 0.25) * 100.0);

        if (embeddingRatio < 0.5) warnings.add("low_embedding_rate");
        if (shortCount > chunks.size() / 3) warnings.add("many_short_chunks");
        if (emptyCount > 0) warnings.add("empty_chunks_detected");
        if (chineseCharRatio < 0.1 && parsedChars > 500) warnings.add("low_chinese_content");

        return new IngestResult.QualityInfo(
                qualityScore, embeddingRatio, chineseCharRatio, avgChars, maxChars,
                shortCount, emptyCount, warnings);
    }

    /** readDocument 返回结果：携带 ParsedDocument 和可选的 ParsedArtifact。 */
    private record ReadResult(ParsedDocument document, ParsedArtifact artifact) {}

    /**
     * 通过 ReaderRegistry 解析文档。
     * <ol>
     *   <li>优先 rawBytes：Tika.detect() → MIME → Registry.resolve() → Reader.read()</li>
     *   <li>无 rawBytes：从 format hint 推断 MIME（如 "html"→"text/html"）→ Registry.resolve()</li>
     *   <li>无 rawBytes 且无 format：纯文本 content 字符串透传</li>
     *   <li>Reader 返回 null：降级到 content 字符串透传</li>
     * </ol>
     */
    private ReadResult readDocument(DocumentSource source, String docId) {
        String title = source.title() != null ? source.title() : "untitled";
        String uri = source.uri();

        byte[] rawBytes = source.rawBytes();
        if (rawBytes != null && rawBytes.length > 0) {
            String mimeType = detectMime(rawBytes);

            if ("application/pdf".equals(mimeType)) {
                ReadResult nativePdf = tryNativePdfText(rawBytes, title, uri, docId, mimeType);
                if (nativePdf != null) {
                    return nativePdf;
                }
            }

            if (parserEngineRegistry != null && !parserEngineRegistry.all().isEmpty()) {
                ParserEngine engine = parserEngineRegistry.resolveByMime(mimeType);
                if (engine != null) {
                    String engineMetaKey = engine.name() + ":" + engine.version();
                    try {
                        ParsedArtifact artifact = engine.parse(rawBytes, title, mimeType, Map.of("docId", docId));
                        if (artifact != null && artifact.status() != ParsedArtifact.ArtifactStatus.FAILED) {
                            ParsedArtifact gated = qualityGate != null ? qualityGate.inspect(artifact) : artifact;
                            if (gated != null) {
                                if (artifactPersister != null) {
                                    artifactPersister.persist(gated);
                                }
                                if (gated.qualityReport() != null && gated.qualityReport().gate().indexable()) {
                                    ParsedDocument parsed = toLegacyWithBlockMeta(gated);
                                    Map<String, String> meta = new LinkedHashMap<>(parsed.metadata() != null ? parsed.metadata() : Map.of());
                                    meta.put("_parserName", engine.name());
                                    meta.put("_parserVersion", engine.version());
                                    meta.put("_parserAvailable", "true");
                                    ParsedDocument enriched = new ParsedDocument(parsed.title(), parsed.content(), meta, parsed.sourceUri());
                                    log.info("{}Ingestion:{} ParserEngine '{}' SUCCESS for '{}', blocks={}",
                                            ANSI_GREEN, ANSI_RESET, engineMetaKey, title,
                                            gated.blocks() != null ? gated.blocks().size() : 0);
                                    ParsedDocument visionChecked = withVisionCheck(enriched, rawBytes, title);
                                    return new ReadResult(visionChecked, gated);
                                }
                                log.error("{}Ingestion:{} ParserEngine '{}' quality gate REJECTED '{}': {}",
                                        ANSI_RED, ANSI_RESET, engineMetaKey, title,
                                        gated.qualityReport().gate().reason());
                            }
                        } else {
                            log.error("{}Ingestion:{} ParserEngine '{}' FAILED for '{}': {}",
                                    ANSI_RED, ANSI_RESET, engineMetaKey, title,
                                    artifact != null ? artifact.errorMessage() : "null result");
                        }
                    } catch (Exception e) {
                        log.error("{}Ingestion:{} ParserEngine '{}' THREW for '{}': {}",
                                ANSI_RED, ANSI_RESET, engineMetaKey, title, e.getMessage());
                    }
                    if ("application/pdf".equals(mimeType)) {
                        log.error("{}FATAL:{} PDF parser engine '{}' failed and no reader fallback for PDF. "
                                + "Check: (1) Is the OCR llama-server reachable? (2) See engine error above.",
                                ANSI_RED, ANSI_RESET, engineMetaKey);
                        return new ReadResult(null, null);
                    }
                    log.warn("{}WARN:{} ParserEngine '{}' failed for '{}' ({}), falling back to ReaderRegistry. "
                            + "Images and structured tables WILL BE LOST in the fallback reader path.",
                            ANSI_YELLOW, ANSI_RESET, engineMetaKey, title, mimeType);
                    log.info("Ingestion: ParserEngine '{}' failed, falling back to ReaderRegistry for mime={}",
                            engineMetaKey, mimeType);
                }
            }

            RagDocumentReader reader = readerRegistry.resolve(mimeType);
            if (reader != null) {
                try {
                    ParsedDocument parsed = reader.read(rawBytes, title, uri);
                    if (parsed != null) {
                        Map<String, String> meta = new LinkedHashMap<>(parsed.metadata() != null ? parsed.metadata() : Map.of());
                        meta.put("_parserName", reader.getClass().getSimpleName());
                        meta.put("_parserVersion", "1.0");
                        meta.put("_parserAvailable", "true");
                        ParsedDocument enriched = new ParsedDocument(parsed.title(), parsed.content(), meta, parsed.sourceUri());
                        log.info("Ingestion: docId format={} mime={} reader={} chars={}",
                                enriched.metadata().get("format"), mimeType,
                                reader.getClass().getSimpleName(),
                                enriched.content() != null ? enriched.content().length() : 0);
                        String readerName = reader.getClass().getSimpleName();
                        ParsedDocument qualityChecked = checkContentQuality(enriched, docId, readerName, mimeType, rawBytes, title);
                        if (qualityChecked == null) {
                            log.warn("Ingestion: reader {} output rejected by quality gate for '{}'",
                                    readerName, title);
                            return new ReadResult(null, null);
                        }
                        return new ReadResult(withVisionCheck(qualityChecked, rawBytes, title), null);
                    }
                    if ("application/pdf".equals(mimeType)) {
                        log.error("{}FATAL:{} No PDF parser available (paddle-ocr-vl failed or unavailable, docling disabled). "
                                + "Ensure the OCR llama-server is running.",
                                ANSI_RED, ANSI_RESET);
                        return new ReadResult(null, null);
                    }
                } catch (Exception e) {
                    log.warn("Ingestion: reader {} threw for '{}': {}",
                            reader.getClass().getSimpleName(), title, e.getMessage());
                }
            }
            log.error("{}FATAL:{} no parser or reader resolved for mime={} '{}'",
                    ANSI_RED, ANSI_RESET, mimeType, title);
            return new ReadResult(null, null);
        }

        // 路径 B：无 rawBytes → 从 format hint 推断
        String content = source.content();
        if (content == null || content.isBlank()) {
            log.warn("Ingestion: empty content for '{}'", title);
            return new ReadResult(new ParsedDocument(title, "", Map.of("format", "text", "_parserName", "none", "_parserVersion", "0", "_parserAvailable", "true"), uri), null);
        }

        String formatHint = source.format() != null ? source.format().toLowerCase().trim() : "text";
        String mimeType = formatToMime(formatHint);

        if (!"text".equals(formatHint) && !"markdown".equals(formatHint) && !"md".equals(formatHint)) {
            RagDocumentReader reader = readerRegistry.resolve(mimeType);
            if (reader != null) {
                try {
                    byte[] contentBytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    ParsedDocument parsed = reader.read(contentBytes, title, uri);
                    if (parsed != null) {
                        String rName = reader.getClass().getSimpleName();
                        return new ReadResult(checkContentQuality(parsed, docId, rName, mimeType, null, title), null);
                    }
                } catch (Exception e) {
                    log.warn("Ingestion: reader {} failed for content-based '{}': {}",
                            reader.getClass().getSimpleName(), title, e.getMessage());
                }
            }
        }

        ParsedDocument plainDoc = new ParsedDocument(title, content, Map.of("format", formatHint, "_parserName", "raw", "_parserVersion", "0", "_parserAvailable", "true"), uri);
        return new ReadResult(checkContentQuality(plainDoc, docId, "raw", mimeType, null, title), null);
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

    private static final java.util.Random qualitySampler = new java.util.Random();

    /**
     * 对非 ParserEngine 路径的纯文本内容做质量检查和落盘。
     * @return null 表示 enforce 模式被拒绝；非 null 表示通过（或 observe 模式）
     */
    private ParsedDocument checkContentQuality(ParsedDocument parsed, String docId, String parserName,
                                                String mimeType, byte[] rawBytes, String title) {
        if (qualityGate == null || !properties.getQuality().isEnabled()
                || "off".equalsIgnoreCase(properties.getQuality().getMode())) {
            return parsed;
        }
        if (parsed == null || parsed.content() == null) return parsed;

        double sampleRate = properties.getQuality().getSampleRate();
        if (sampleRate < 1.0 && qualitySampler.nextDouble() > sampleRate) {
            return parsed;
        }

        try {
            ParsedArtifact gated = qualityGate.inspectContent(parsed.content(), docId, parserName, mimeType);
            if (gated != null && artifactPersister != null) {
                artifactPersister.persist(gated);
            }
            if (gated != null && gated.qualityReport() != null && !gated.qualityReport().gate().indexable()) {
                log.warn("Ingestion: quality gate rejected '{}' (ReaderRegistry path): {}",
                        title, gated.qualityReport().gate().reason());
                return null;
            }
        } catch (Exception e) {
            log.warn("Ingestion: content quality check failed for '{}': {}", title, e.getMessage());
        }
        return parsed;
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

    /** 文档级 normalized content hash: 去除所有空白后哈希, 对小幅重解析差异鲁棒。 */
    private static String normalizedDocHash(String content) {
        if (content == null || content.isBlank()) return null;
        String normalized = content.replaceAll("\\s+", "");
        if (normalized.isEmpty()) return null;
        return PgVectorStore.hashContent(normalized);
    }

    private String tokenizeChinese(String text) {
        if (text == null || text.isEmpty()) return "";
        return segmenter.sentenceProcess(text).stream()
                .filter(w -> !w.isBlank())
                .collect(Collectors.joining(" "));
    }

    private ParsedDocument withVisionCheck(ParsedDocument parsed, byte[] rawBytes, String title) {
        if (parsed == null || visionChecker == null || !visionChecker.isEnabled()) return parsed;
        try {
            VisionCrossChecker.VisionCheckResult result = visionChecker.check(rawBytes, parsed.content(), title);
            if (result.visionApiUsed()) {
                Map<String, String> meta = new LinkedHashMap<>(parsed.metadata() != null ? parsed.metadata() : Map.of());
                meta.put("visionChecked", "true");
                meta.put("visionScore", String.format("%.1f", result.overallScore()));
                meta.put("visionPassed", String.valueOf(result.passed()));
                if (!result.summary().isBlank()) {
                    meta.put("visionSummary", result.summary());
                }
                if (result.issues() != null && !result.issues().isEmpty()) {
                    meta.put("visionIssueCount", String.valueOf(result.issues().size()));
                }
                ParsedDocument enriched = new ParsedDocument(
                        parsed.title(), parsed.content(), meta, parsed.sourceUri());
                if (!result.passed() || result.overallScore() < 70) {
                    log.warn("Ingestion: vision cross-check LOW for '{}': score={}, passed={}, issues={}, summary={}",
                            title, result.overallScore(), result.passed(),
                            result.issues() != null ? result.issues().size() : 0, result.summary());
                } else {
                    log.info("Ingestion: vision cross-check for '{}': score={}, passed={}, summary={}",
                            title, result.overallScore(), result.passed(), result.summary());
                }
                return enriched;
            }
        } catch (Exception e) {
            log.warn("Ingestion: vision cross-check failed for '{}': {}", title, e.getMessage());
        }
        return parsed;
    }

    private ReadResult tryNativePdfText(byte[] rawBytes, String title, String uri, String docId, String mimeType) {
        RagDocumentReader reader = readerRegistry.resolve(mimeType);
        if (reader == null) {
            return null;
        }
        try {
            ParsedDocument parsed = reader.read(rawBytes, title, uri);
            if (!hasUsefulNativePdfText(parsed)) {
                log.info("Ingestion: native PDF text extraction insufficient for '{}', falling back to ParserEngine",
                        title);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>(parsed.metadata() != null ? parsed.metadata() : Map.of());
            meta.put("_parserName", reader.getClass().getSimpleName());
            meta.put("_parserVersion", "1.0");
            meta.put("_parserAvailable", "true");
            meta.put("pdfTextLayer", "true");
            ParsedDocument enriched = new ParsedDocument(parsed.title(), parsed.content(), meta, parsed.sourceUri());

            String readerName = reader.getClass().getSimpleName();
            ParsedDocument qualityChecked = checkContentQuality(enriched, docId, readerName, mimeType, rawBytes, title);
            if (qualityChecked == null) {
                log.warn("Ingestion: native PDF text extraction rejected by quality gate for '{}', falling back to ParserEngine",
                        title);
                return null;
            }

            log.info("{}Ingestion:{} native PDF text layer accepted for '{}', chars={}, skipping OCR",
                    ANSI_GREEN, ANSI_RESET, title,
                    qualityChecked.content() != null ? qualityChecked.content().length() : 0);
            return new ReadResult(withVisionCheck(qualityChecked, rawBytes, title), null);
        } catch (Exception e) {
            log.warn("Ingestion: native PDF text extraction threw for '{}': {}, falling back to ParserEngine",
                    title, e.getMessage());
            return null;
        }
    }

    private static boolean hasUsefulNativePdfText(ParsedDocument parsed) {
        if (parsed == null || parsed.content() == null) {
            return false;
        }
        return parsed.content().replaceAll("\\s+", "").length() >= 500;
    }

    private ParsedDocument toLegacyWithBlockMeta(ParsedArtifact artifact) {
        ParsedDocument legacy = artifact.toLegacyDocument();
        Map<String, String> meta = new LinkedHashMap<>(legacy.metadata() != null ? legacy.metadata() : Map.of());
        String offsets = blockOffsets(artifact);
        if (!offsets.isBlank()) meta.put(BLOCK_OFFSETS_META, offsets);
        return new ParsedDocument(legacy.title(), legacy.content(), meta, legacy.sourceUri());
    }

    static String blockOffsets(ParsedArtifact artifact) {
        if (artifact == null || artifact.blocks() == null || artifact.blocks().isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        int pos = 0;
        for (DocumentBlock block : artifact.blocks()) {
            if (block == null || block.quality() == DocumentBlock.BlockQuality.REJECTED) continue;
            String md = block.markdown();
            if (md == null || md.isEmpty()) continue;
            int start = pos;
            int end = start + md.length();
            if (!out.isEmpty()) out.append('\n');
            out.append(escapeOffset(block.id())).append('\t')
                    .append(block.pageNumber()).append('\t')
                    .append(block.type() != null ? block.type().name() : "UNKNOWN").append('\t')
                    .append(block.order()).append('\t')
                    .append(start).append('\t')
                    .append(end);
            pos = end + 2;
        }
        return out.toString();
    }

    static Map<String, String> resolveBlockMeta(String documentText, String chunkText, String offsetData) {
        if (documentText == null || chunkText == null || chunkText.isBlank() || offsetData == null || offsetData.isBlank()) {
            return Map.of();
        }
        int chunkStart = documentText.indexOf(chunkText);
        if (chunkStart < 0) {
            String probe = chunkText.length() > 80 ? chunkText.substring(0, 80) : chunkText;
            chunkStart = documentText.indexOf(probe);
        }
        if (chunkStart < 0) return Map.of();
        int chunkEnd = chunkStart + chunkText.length();

        for (String line : offsetData.split("\\n")) {
            String[] parts = line.split("\\t", -1);
            if (parts.length != 6) continue;
            int start = parseInt(parts[4], -1);
            int end = parseInt(parts[5], -1);
            if (start < 0 || end < start) continue;
            if (chunkStart < end && chunkEnd > start) {
                Map<String, String> meta = new LinkedHashMap<>();
                meta.put("block_id", unescapeOffset(parts[0]));
                meta.put("page_number", parts[1]);
                meta.put("block_type", parts[2]);
                meta.put("block_order", parts[3]);
                return meta;
            }
        }
        return Map.of();
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); }
        catch (Exception e) { return fallback; }
    }

    /** 将 HierarchicalChunker 的本地 chunk ID ("chunk_N") 翻译为 DB 行 ID ("{docId}#N")。 */
    static String translateChunkId(String localId, String docId) {
        if (localId == null || !localId.startsWith("chunk_")) return localId;
        try {
            int seq = Integer.parseInt(localId.substring(6));
            return docId + "#" + seq;
        } catch (NumberFormatException e) {
            return localId;
        }
    }

    static List<String> translateChunkIds(List<String> localIds, String docId) {
        if (localIds == null || localIds.isEmpty()) return List.of();
        return localIds.stream()
                .map(id -> translateChunkId(id, docId))
                .toList();
    }

    private static String escapeOffset(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unescapeOffset(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (escaping) {
                if (ch == 't') out.append('\t');
                else if (ch == 'n') out.append('\n');
                else out.append(ch);
                escaping = false;
            } else if (ch == '\\') {
                escaping = true;
            } else {
                out.append(ch);
            }
        }
        if (escaping) out.append('\\');
        return out.toString();
    }
}

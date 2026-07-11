package com.winning.ihs.agentic.modules.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.knowledge.dto.*;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Knowledge 管理 Service —— 委托 RagService.Holder.INSTANCE，只做 DTO 装配 + 鉴权前置委托 + directory→scope 映射。
 * 照搬 MemoryManagementService 范式，不对引擎写入逻辑做任何重编。
 */
@Service
public class KnowledgeManagementService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeManagementService.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    @Autowired(required = false)
    private RagProperties ragProperties;

    @Autowired
    private KnowledgeIngestJobService ingestJobService;

    @Autowired(required = false)
    private com.winning.ihs.agentrt.rag.spi.ParserEngineRegistry parserEngineRegistry;

    public static final String SCOPE_ALL = "__all__";

    /**
     * 将前端 directory 映射为 workspaceScope。
     * 沿用记忆系统规则：directory 即 scope；空 → ""（全局）。
     * 若 directory == "__all__" → 返回 ""（全 scope）。
     */
    private static String resolveScope(String directory) {
        if (SCOPE_ALL.equals(directory)) return "";
        return directory != null && !directory.isBlank() ? directory : "";
    }

    private static void requireDirectory(String directory) {
        if (directory == null || directory.isBlank()) {
            throw new IllegalArgumentException("directory is required");
        }
    }

    private RagService rag() {
        RagService svc = RagService.Holder.INSTANCE;
        if (svc == null) throw new IllegalStateException("RAG service not available");
        return svc;
    }

    // ==================== Summary ====================

    public KnowledgeSummaryView summary(String directory) {
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();

        ListDocsRequest req = new ListDocsRequest("", scope, "", 0, 1000);
        List<KnowledgeDoc> docs = svc.listDocs(req);

        KnowledgeSummaryView view = new KnowledgeSummaryView();
        view.setDirectory(directory);
        view.setTotalDocCount(docs.size());
        view.setTotalChunkCount(docs.stream().mapToInt(KnowledgeDoc::chunkCount).sum());
        view.setCollectionCount((int) docs.stream().map(KnowledgeDoc::collection).distinct().count());
        view.setCollections(docs.stream().map(KnowledgeDoc::collection).distinct().sorted().toList());
        return view;
    }

    // ==================== List ====================

    public PageResponse<KnowledgeDocView> list(KnowledgeListRequest req) {
        String directory = req.getDirectory();
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();

        int page = req.getPage() != null && req.getPage() > 0 ? req.getPage() : 1;
        int size = req.getSize() != null && req.getSize() > 0 ? req.getSize() : 20;
        int offset = (page - 1) * size;

        ListDocsRequest listReq = new ListDocsRequest(
                req.getCollection() != null ? req.getCollection() : "",
                scope,
                req.getKeyword() != null ? req.getKeyword() : "",
                offset, size
        );
        List<KnowledgeDoc> docs = svc.listDocs(listReq);

        List<KnowledgeDocView> views = docs.stream().map(d -> toView(d, directory)).toList();
        return PageResponse.of(views, views.size(), page, size);
    }

    // ==================== Upload ====================

    public KnowledgeUploadResult upload(KnowledgeUploadRequest req) {
        requireDirectory(req.getDirectory());
        String scope = resolveScope(req.getDirectory());
        RagService svc = rag();

        boolean hasContent = req.getContent() != null && !req.getContent().isBlank();
        boolean hasRawBytes = req.getRawBytes() != null && req.getRawBytes().length > 0;
        if (!hasContent && !hasRawBytes) {
            throw new IllegalArgumentException("content or rawBytes is required");
        }

        String docId = "ui-" + UUID.randomUUID().toString().substring(0, 8);
        String title = req.getTitle() != null && !req.getTitle().isBlank() ? req.getTitle() : "untitled";
        String collection = req.getCollection() != null && !req.getCollection().isBlank() ? req.getCollection() : "default";
        String format = req.getFormat() != null && !req.getFormat().isBlank() ? req.getFormat().toLowerCase() : "markdown";

        DocumentSource source = new DocumentSource(req.getContent(),
                req.getRawBytes(), title, "_origin:ui", format);
        IngestOptions options = new IngestOptions(false, true);
        IngestRequest ingestReq = new IngestRequest(collection, scope, docId, source, options);

        IngestResult result = svc.ingest(ingestReq);
        log.info("Knowledge upload: docId={} title={} chunks={} status={}", docId, title, result.chunks(), result.status());

        KnowledgeUploadResult r = new KnowledgeUploadResult();
        r.setDocId(docId);
        r.setChunks(result.chunks());
        r.setEmbedded(result.embedded());
        r.setFormat(result.format());
        r.setParsedChars(result.parsedChars());
        r.setStatus(result.status());
        r.setFailures(result.failures());
        if (result.quality() != null) {
            KnowledgeUploadResult.QualityInfo q = new KnowledgeUploadResult.QualityInfo();
            q.setQualityScore(result.quality().qualityScore());
            q.setEmbeddingRatio(result.quality().embeddingRatio());
            q.setChineseCharRatio(result.quality().chineseCharRatio());
            q.setAvgChunkChars(result.quality().avgChunkChars());
            q.setMaxChunkChars(result.quality().maxChunkChars());
            q.setShortChunks(result.quality().shortChunks());
            q.setEmptyChunks(result.quality().emptyChunks());
            q.setWarnings(result.quality().warnings());
            r.setQuality(q);
        }
        return r;
    }

    // ==================== Async Upload (返回 jobId, 后台摄入) ====================

    /** 异步文本摄入:立即返回 jobId,后台执行,前端轮询 ingestStatus。 */
    public String uploadAsync(KnowledgeUploadRequest req) {
        requireDirectory(req.getDirectory());
        String scope = resolveScope(req.getDirectory());
        RagService svc = rag();

        boolean hasContent = req.getContent() != null && !req.getContent().isBlank();
        boolean hasRawBytes = req.getRawBytes() != null && req.getRawBytes().length > 0;
        if (!hasContent && !hasRawBytes) {
            throw new IllegalArgumentException("content or rawBytes is required");
        }

        String docId = "ui-" + UUID.randomUUID().toString().substring(0, 8);
        String title = req.getTitle() != null && !req.getTitle().isBlank() ? req.getTitle() : "untitled";
        String collection = req.getCollection() != null && !req.getCollection().isBlank() ? req.getCollection() : "default";
        String format = req.getFormat() != null && !req.getFormat().isBlank() ? req.getFormat().toLowerCase() : "markdown";

        DocumentSource source = new DocumentSource(req.getContent(),
                req.getRawBytes(), title, "_origin:ui", format);
        IngestOptions options = new IngestOptions(false, true);
        IngestRequest ingestReq = new IngestRequest(collection, scope, docId, source, options);

        return ingestJobService.submit(svc, ingestReq, docId, title);
    }

    /** 异步文件摄入(multipart):立即返回 jobId。 */
    public String uploadFileAsync(String directory, MultipartFile file, String title, String collection) {
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }

        String originalFilename = file.getOriginalFilename();
        String inferredTitle = title != null && !title.isBlank() ? title
                : (originalFilename != null ? originalFilename : "untitled");
        String coll = collection != null && !collection.isBlank() ? collection : "default";
        String format = inferFormat(originalFilename);

        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (Exception e) {
            throw new RuntimeException("Failed to read uploaded file", e);
        }

        String textContent = isBinaryFormat(format) ? null : new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8);
        String docId = "ui-" + UUID.randomUUID().toString().substring(0, 8);

        DocumentSource source = new DocumentSource(
                textContent, rawBytes, inferredTitle,
                originalFilename != null ? "_origin:" + originalFilename : "_origin:ui",
                format);
        IngestOptions options = new IngestOptions(false, true);
        IngestRequest ingestReq = new IngestRequest(coll, scope, docId, source, options);

        return ingestJobService.submit(svc, ingestReq, docId, inferredTitle);
    }

    /** 查询异步摄入进度。 */
    public com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestJob ingestStatus(String jobId) {
        return ingestJobService.status(jobId);
    }

    public List<com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestEvent> ingestEvents(String jobId, long afterSeq) {
        return ingestJobService.events(jobId, afterSeq);
    }

    // ==================== Upload File (multipart) ====================

    public KnowledgeUploadResult uploadFile(String directory, MultipartFile file, String title, String collection) {
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }

        String originalFilename = file.getOriginalFilename();
        String inferredTitle = title != null && !title.isBlank() ? title
                : (originalFilename != null ? originalFilename : "untitled");
        String coll = collection != null && !collection.isBlank() ? collection : "default";
        String format = inferFormat(originalFilename);

        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (Exception e) {
            throw new RuntimeException("Failed to read uploaded file", e);
        }

        String textContent = isBinaryFormat(format) ? null : new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8);
        String docId = "ui-" + UUID.randomUUID().toString().substring(0, 8);

        DocumentSource source = new DocumentSource(
                textContent, rawBytes, inferredTitle,
                originalFilename != null ? "_origin:" + originalFilename : "_origin:ui",
                format);
        IngestOptions options = new IngestOptions(false, true);
        IngestRequest ingestReq = new IngestRequest(coll, scope, docId, source, options);

        IngestResult result = svc.ingest(ingestReq);
        log.info("Knowledge upload file: docId={} title={} file={} chunks={} status={}",
                docId, inferredTitle, originalFilename, result.chunks(), result.status());

        KnowledgeUploadResult r = new KnowledgeUploadResult();
        r.setDocId(docId);
        r.setChunks(result.chunks());
        r.setEmbedded(result.embedded());
        r.setFormat(result.format());
        r.setParsedChars(result.parsedChars());
        r.setStatus(result.status());
        r.setFailures(result.failures());
        if (result.quality() != null) {
            KnowledgeUploadResult.QualityInfo q = new KnowledgeUploadResult.QualityInfo();
            q.setQualityScore(result.quality().qualityScore());
            q.setEmbeddingRatio(result.quality().embeddingRatio());
            q.setChineseCharRatio(result.quality().chineseCharRatio());
            q.setAvgChunkChars(result.quality().avgChunkChars());
            q.setMaxChunkChars(result.quality().maxChunkChars());
            q.setShortChunks(result.quality().shortChunks());
            q.setEmptyChunks(result.quality().emptyChunks());
            q.setWarnings(result.quality().warnings());
            r.setQuality(q);
        }
        return r;
    }

    private static String inferFormat(String filename) {
        if (filename == null) return "text";
        String lower = filename.toLowerCase();
        if (lower.endsWith(".pdf")) return "pdf";
        if (lower.endsWith(".docx") || lower.endsWith(".doc")) return "docx";
        if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) return "xlsx";
        if (lower.endsWith(".pptx") || lower.endsWith(".ppt")) return "pptx";
        if (lower.endsWith(".png")) return "png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "jpg";
        if (lower.endsWith(".tiff") || lower.endsWith(".tif")) return "tiff";
        if (lower.endsWith(".bmp")) return "bmp";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "html";
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) return "markdown";
        if (lower.endsWith(".txt")) return "text";
        return "text";
    }

    /** 二进制格式:不可用 UTF-8 解码为文本,须走 rawBytes + 引擎/reader。 */
    private static boolean isBinaryFormat(String format) {
        return switch (format) {
            case "pdf", "docx", "xlsx", "pptx", "png", "jpg", "tiff", "bmp" -> true;
            default -> false;
        };
    }

    // ==================== Delete ====================

    public void delete(String docId, String directory) {
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();
        svc.delete(new DeleteRequest(docId, "", scope));
        log.info("Knowledge delete: docId={}", docId);
    }

    // ==================== Detail ====================

    public DocumentDetailResponse getDetail(String docId, String directory) {
        requireDirectory(directory);
        RagService svc = rag();
        String scope = resolveScope(directory);

        var allDocs = svc.listDocs(new ListDocsRequest("", scope, "", 0, 100));
        KnowledgeDoc doc = allDocs.stream().filter(d -> d.docId().equals(docId)).findFirst().orElse(null);

        List<KnowledgeChunk> chunks = svc.listChunks(docId);

        // 优先从解析产物目录读原始 markdown（含图片标签），回退到 chunk 拼接
        String sourceContent = loadRawParsedMarkdown(docId);
        if (sourceContent == null || sourceContent.isBlank()) {
            StringBuilder sb = new StringBuilder();
            for (var c : chunks) {
                if (!sb.isEmpty()) sb.append("\n");
                sb.append(c.content());
            }
            sourceContent = sb.toString();
        }

        DocumentDetailResponse r = new DocumentDetailResponse();
        r.setDocId(docId);
        r.setTitle(doc != null ? doc.title() : "untitled");
        r.setCollection(doc != null ? doc.collection() : "default");
        r.setSourceUri(doc != null ? doc.sourceUri() : "");
        r.setChunkCount(chunks.size());
        r.setSourceContent(sourceContent);
        r.setQualityReport(loadQualityReport(docId));
        r.setChunks(chunks.stream().map(c -> {
            DocumentDetailResponse.ChunkView cv = new DocumentDetailResponse.ChunkView();
            cv.setSeq(c.seq());
            cv.setContent(c.content());
            cv.setContextPrefix(c.contextPrefix());
            cv.setTokenCount(c.tokenCount());
            return cv;
        }).toList());
        return r;
    }

    private DocumentDetailResponse.QualityReportView loadQualityReport(String docId) {
        if (docId == null || docId.isBlank() || docId.contains("..")) return null;
        for (java.nio.file.Path docDir : artifactDocDirs(docId)) {
            java.nio.file.Path path = docDir.resolve("quality.json");
            if (!java.nio.file.Files.exists(path)) continue;
            try {
                return mapper.readValue(java.nio.file.Files.readString(path), DocumentDetailResponse.QualityReportView.class);
            } catch (Exception e) {
                log.debug("loadQualityReport: docId={} path={} error={}", docId, path, e.getMessage());
            }
        }
        return null;
    }

    // ==================== Retrieve Test ====================

    public List<KnowledgeRetrieveHit> retrieveTest(KnowledgeRetrieveTestRequest req) {
        requireDirectory(req.getDirectory());
        String scope = resolveScope(req.getDirectory());
        RagService svc = rag();

        if (req.getQuery() == null || req.getQuery().isBlank()) {
            return List.of();
        }

        RetrieveMode mode = switch (req.getMode() != null ? req.getMode().toLowerCase() : "") {
            case "vector_only" -> RetrieveMode.VECTOR_ONLY;
            case "lexical_only", "bm25_only" -> RetrieveMode.LEXICAL_ONLY;
            case "hybrid_rerank" -> RetrieveMode.HYBRID_RERANK;
            default -> RetrieveMode.HYBRID;
        };
        // 后端 clamp：topK 1–50，minScore 0–1，NaN→默认
        int topK = clamp(req.getTopK(), 1, 50, 5);
        double minScore = clamp(req.getMinScore(), 0.0, 1.0, 0.1);

        RagQuery query = new RagQuery(req.getQuery(), scope,
                req.getCollection() != null ? req.getCollection() : "",
                null, topK, minScore, mode, true);

        try {
            // 走 debug 通路以拿到真实执行 trace(rerank 状态 + 全链路 rank), 保证 score source 不谎报。
            com.winning.ihs.agentrt.rag.api.DebugRetrieveResult dbg = svc.retrieveDebug(query);
            List<KnowledgePassage> passages = List.of();
            com.winning.ihs.agentrt.rag.api.RetrievalTrace trace = null;
            for (var st : dbg.stages()) {
                if ("finalPassages".equals(st.stageName()) && st.data() instanceof List<?> l) {
                    @SuppressWarnings("unchecked")
                    List<KnowledgePassage> ps = (List<KnowledgePassage>) l;
                    passages = ps;
                } else if ("retrievalTrace".equals(st.stageName())
                        && st.data() instanceof com.winning.ihs.agentrt.rag.api.RetrievalTrace t) {
                    trace = t;
                }
            }

            String rerankStatus = trace != null && trace.rerank() != null ? trace.rerank().status() : null;
            String scoreSource = resolveScoreSource(mode, rerankStatus);
            Map<String, com.winning.ihs.agentrt.rag.api.RetrievalTrace.TracedCandidate> traceById = new java.util.HashMap<>();
            if (trace != null && trace.candidates() != null) {
                for (var tc : trace.candidates()) traceById.put(tc.id(), tc);
            }

            List<KnowledgeRetrieveHit> hits = new ArrayList<>();
            int finalRank = 0;
            for (KnowledgePassage p : passages) {
                finalRank++;
                KnowledgeRetrieveHit hit = new KnowledgeRetrieveHit();
                hit.setId(p.id());
                hit.setDocId(p.docId());
                hit.setContent(p.content());
                hit.setScore(p.score());
                hit.setSourceUri(p.sourceUri());
                hit.setScoreSource(scoreSource);
                hit.setFinalRank(finalRank);
                var tc = traceById.get(p.id());
                if (tc != null) {
                    hit.setDenseRank(tc.denseRank());
                    hit.setLexicalRank(tc.lexicalRank());
                    hit.setRrfRank(tc.rrfRank());
                    hit.setRerankRank(tc.rerankRank());
                    hit.setPageNo(tc.pageNo() > 0 ? tc.pageNo() : null);
                    hit.setHeadingPath(tc.headingPath());
                }
                hits.add(hit);
            }
            return hits;
        } catch (Exception e) {
            log.error("retrieveTest failed: {}", e.getMessage(), e);
            throw new RuntimeException("RAG retrieval failed: " + e.getMessage(), e);
        }
    }

    /** 依据实际执行的 rerank 状态推导真实分数来源, 不按请求 mode 谎报。 */
    private static String resolveScoreSource(RetrieveMode mode, String rerankStatus) {
        return switch (mode) {
            case VECTOR_ONLY -> "dense_cosine";
            case LEXICAL_ONLY, BM25_ONLY -> "bm25";
            case HYBRID_RERANK -> "RERANK_ACTIVE".equals(rerankStatus)
                    ? "reranker_relevance"
                    : "rrf_fusion_rerank_degraded";
            default -> "rrf_fusion";
        };
    }

    /**
     * RAG 健康摘要 —— 供前端展示 provider / 开关状态。
     */
    public Map<String, Object> health() {
        RagService svc = rag();
        RagHealth h = svc.health();
        return Map.of(
                "ready", h.canRetrieve(),
                "embedderReady", h.embedderReady(),
                "vectorStoreReady", h.vectorStoreReady(),
                "lexicalReady", h.lexicalRetrieverReady(),
                "rerankerReady", h.rerankerReady(),
                "providerInfo", h.providerInfo()
        );
    }

    /**
     * 文档解析引擎状态 —— 前端状态面板用。
     * 暴露:当前生效的 PDF 解析方案、各引擎实时健康、模型信息。
     */
    public Map<String, Object> parserStatus() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (parserEngineRegistry == null) {
            out.put("available", false);
            out.put("reason", "ParserEngineRegistry 未装配");
            out.put("engines", List.of());
            return out;
        }

        List<Map<String, Object>> engines = new ArrayList<>();
        String pdfEngineName = null;
        for (var engine : parserEngineRegistry.all()) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("name", engine.name());
            e.put("version", engine.version());
            e.put("description", engine.description());
            boolean healthy;
            try {
                healthy = engine.healthCheck();
            } catch (Exception ex) {
                healthy = false;
            }
            e.put("healthy", healthy);
            e.put("mimeTypes", engine.supportedMimeTypes());
            engines.add(e);
        }

        // 解析出 application/pdf 当前路由到哪个引擎
        var pdfEngine = parserEngineRegistry.resolveByMime("application/pdf");
        if (pdfEngine != null) pdfEngineName = pdfEngine.name();

        out.put("available", true);
        out.put("pdfEngine", pdfEngineName != null ? pdfEngineName : "none");
        out.put("pdfEngineHealthy", pdfEngine != null && safeHealth(pdfEngine));
        out.put("pdfEngineDescription", pdfEngine != null ? pdfEngine.description() : "无 PDF 解析引擎");
        out.put("engineCount", engines.size());
        out.put("engines", engines);
        return out;
    }

    private static boolean safeHealth(com.winning.ihs.agentrt.rag.spi.ParserEngine engine) {
        try { return engine.healthCheck(); } catch (Exception e) { return false; }
    }

    private static int clamp(Integer val, int min, int max, int def) {
        if (val == null || val < min) return def;
        return Math.min(val, max);
    }

    private static double clamp(Double val, double min, double max, double def) {
        if (val == null || Double.isNaN(val) || val < min) return def;
        return Math.min(val, max);
    }

    // ==================== DTO 装配 ====================

    private KnowledgeDocView toView(KnowledgeDoc doc, String directory) {
        KnowledgeDocView v = new KnowledgeDocView();
        v.setDocId(doc.docId());
        v.setTitle(doc.title());
        v.setCollection(doc.collection());
        v.setWorkspaceScope(doc.workspaceScope());

        String scope = doc.workspaceScope();
        boolean isGlobal = scope == null || scope.isEmpty();
        v.setMount(isGlobal ? "global" : "workspace");
        v.setMountLabel(isGlobal ? "全局" : directory);

        v.setChunkCount(doc.chunkCount());
        v.setSourceUri(doc.sourceUri());
        v.setSourceHint(doc.sourceUri() != null ? "来源" : "手动上传");
        v.setSummary(doc.summary() != null ? doc.summary() : "");

        Instant c = doc.createdAt();
        v.setCreatedAt(c != null ? c.toEpochMilli() : 0L);
        v.setUpdatedAt(doc.updatedAt() != null ? doc.updatedAt().toEpochMilli() : 0L);
        return v;
    }

    // ==================== Parse Image Serving ====================

    /**
     * 读取解析产物中的裁切图文件 (图片存于 .run/data/rag-parse/{docId}/...)。
     * 支持 page_N/imgs/xxx.jpg 完整路径，也支持仅 imgs/xxx.jpg 时自动搜索所在 page。
     * 路径校验防止目录穿越。返回 null 表示文件不存在或路径非法。
     *
     * 根目录解析优先级：
     *   1. agentrt.rag.paddle-ocr-vl.image-base-dir 配置（绝对路径，推荐）
     *   2. 相对于 JVM 工作目录的 .run/data/rag-parse（fallback）
     */
    public byte[] loadParseImage(String docId, String path) {
        if (docId == null || docId.isBlank() || path == null || path.isBlank()) return null;
        if (docId.contains("..") || path.contains("..")) return null;
        if (path.startsWith("/") || path.startsWith("\\")) return null;

        try {
            java.nio.file.Path baseDir = resolveDocParseDir(docId);
            if (baseDir == null) return null;
            java.nio.file.Path target = baseDir.resolve(path).normalize();
            if (!target.startsWith(baseDir)) return null;

            // 直接命中
            if (java.nio.file.Files.exists(target)) {
                log.info("loadParseImage: docId={} path={} 直连命中 {}", docId, path, target);
                return java.nio.file.Files.readAllBytes(target);
            }

            // 相对路径兜底：在 page_* 目录下递归搜索同名文件
            if (!path.contains("page_")) {
                String fileName = java.nio.file.Paths.get(path).getFileName().toString();
                try (var stream = java.nio.file.Files.walk(baseDir, 4)) {
                    java.nio.file.Path hit = stream
                            .filter(p -> p.getFileName().toString().equals(fileName) && java.nio.file.Files.isRegularFile(p))
                            .findFirst().orElse(null);
                    if (hit != null) {
                        log.info("loadParseImage: docId={} path={} 递归命中 {}", docId, path, hit);
                        return java.nio.file.Files.readAllBytes(hit);
                    }
                    log.warn("loadParseImage: docId={} path={} 递归未找到文件名={} baseDir={}", docId, path, fileName, baseDir);
                    return null;
                }
            }
            log.warn("loadParseImage: docId={} path={} 未命中 target={}", docId, path, target);
            return null;
        } catch (Exception e) {
            log.warn("loadParseImage failed: docId={} path={} error={}", docId, path, e.getMessage());
            return null;
        }
    }

    private String readPageMdFiles(java.nio.file.Path parseDir) {
        StringBuilder sb = new StringBuilder();
        try (var stream = java.nio.file.Files.list(parseDir)) {
            stream.filter(p -> p.getFileName().toString().startsWith("page_") && java.nio.file.Files.isDirectory(p))
                    .sorted(java.util.Comparator.comparingInt(p -> {
                        try { return Integer.parseInt(p.getFileName().toString().replace("page_", "")); }
                        catch (NumberFormatException e) { return 999; }
                    }))
                    .forEach(pageDir -> {
                        java.nio.file.Path pageMd = pageDir.resolve("page.md");
                        if (java.nio.file.Files.exists(pageMd)) {
                            try {
                                if (!sb.isEmpty()) sb.append("\n\n");
                                sb.append(java.nio.file.Files.readString(pageMd));
                            } catch (Exception ignored) {}
                        }
                    });
        } catch (Exception ignored) {}
        return sb.isEmpty() ? null : sb.toString();
    }

    /**
     * 解析产物目录解析（兜底版）。配置 image-base-dir 依赖 ${user.dir} 可能算错，
     * 这里枚举多个候选 base，每个 base 下同时找 {base}/{docId} 和 {base}/{时间戳}/{docId}，
     * 命中多个时优先「含 page_* 子目录」的（Python 输出，带图），再取时间戳最新的。
     * 全程 INFO 日志，便于线上审查解析产物落点。
     */
    private java.nio.file.Path resolveDocParseDir(String docId) {
        java.util.LinkedHashSet<java.nio.file.Path> bases = new java.util.LinkedHashSet<>();
        String cfgDir = ragProperties != null && ragProperties.getPaddleOcrVl() != null
                ? ragProperties.getPaddleOcrVl().getImageBaseDir() : null;
        if (cfgDir != null && !cfgDir.isBlank()) {
            bases.add(java.nio.file.Paths.get(cfgDir).normalize().toAbsolutePath());
        }
        for (String rel : new String[]{
                ".run/data/rag-parse",
                "backend/.run/data/rag-parse",
                "../.run/data/rag-parse"}) {
            bases.add(java.nio.file.Paths.get(rel).normalize().toAbsolutePath());
        }
        log.info("resolveDocParseDir: docId={} 候选base={}", docId, bases);

        java.util.List<java.nio.file.Path> found = new java.util.ArrayList<>();
        for (java.nio.file.Path base : bases) {
            if (!java.nio.file.Files.isDirectory(base)) {
                log.info("resolveDocParseDir: docId={} base不存在 {}", docId, base);
                continue;
            }
            java.nio.file.Path direct = base.resolve(docId).normalize();
            if (direct.startsWith(base) && java.nio.file.Files.isDirectory(direct)) {
                found.add(direct);
                log.info("resolveDocParseDir: docId={} 命中直连 {} (hasPageDirs={})", docId, direct, hasPageDirs(direct));
            }
            try (var stream = java.nio.file.Files.list(base)) {
                stream.filter(java.nio.file.Files::isDirectory)
                        .map(run -> run.resolve(docId))
                        .filter(java.nio.file.Files::isDirectory)
                        .forEach(p -> {
                            found.add(p);
                            log.info("resolveDocParseDir: docId={} 命中批次 {} (hasPageDirs={})", docId, p, hasPageDirs(p));
                        });
            } catch (Exception e) {
                log.warn("resolveDocParseDir: docId={} 列目录失败 base={} err={}", docId, base, e.getMessage());
            }
        }

        if (found.isEmpty()) {
            log.warn("resolveDocParseDir: docId={} 所有候选都没找到产物目录 bases={}", docId, bases);
            return null;
        }
        java.nio.file.Path best = found.stream()
                .max(java.util.Comparator
                        .comparingInt((java.nio.file.Path p) -> hasPageDirs(p) ? 1 : 0)
                        .thenComparing(p -> p.getParent() != null ? p.getParent().getFileName().toString() : ""))
                .orElse(found.get(0));
        log.info("resolveDocParseDir: docId={} 最终选定 -> {} (hasPageDirs={})", docId, best, hasPageDirs(best));
        return best;
    }

    /** 目录下是否有 page_* 子目录（Python 解析输出，含图片）。 */
    private boolean hasPageDirs(java.nio.file.Path dir) {
        try (var s = java.nio.file.Files.list(dir)) {
            return s.anyMatch(p -> java.nio.file.Files.isDirectory(p)
                    && p.getFileName().toString().startsWith("page_"));
        } catch (Exception e) {
            return false;
        }
    }

    private String loadRawParsedMarkdown(String docId) {
        if (docId == null || docId.isBlank() || docId.contains("..")) return null;
        try {
            java.nio.file.Path parseDir = resolveDocParseDir(docId);
            if (parseDir == null || !java.nio.file.Files.isDirectory(parseDir)) {
                log.warn("loadRawParsedMarkdown: docId={} 无产物目录 -> 前端将回退chunk拼接", docId);
                return null;
            }

            String fromPages = readPageMdFiles(parseDir);
            if (fromPages != null) {
                int imgCount = countImgTags(fromPages);
                log.info("loadRawParsedMarkdown: docId={} 来源=page.md 目录={} 字符={} 图片标签={}",
                        docId, parseDir, fromPages.length(), imgCount);
                return fromPages;
            }

            // Fallback: new ParserEngine pipeline writes parsed.md at doc root
            java.nio.file.Path parsedMd = parseDir.resolve("parsed.md");
            if (java.nio.file.Files.exists(parsedMd)) {
                try {
                    String md = java.nio.file.Files.readString(parsedMd);
                    log.info("loadRawParsedMarkdown: docId={} 来源=parsed.md(无page目录) 目录={} 字符={} 图片标签={}",
                            docId, parseDir, md.length(), countImgTags(md));
                    return md;
                } catch (Exception ignored) {}
            }
            log.warn("loadRawParsedMarkdown: docId={} 目录={} 既无page.md也无parsed.md", docId, parseDir);
            return null;
        } catch (Exception e) {
            log.warn("loadRawParsedMarkdown: docId={} error={}", docId, e.getMessage());
            return null;
        }
    }

    private int countImgTags(String md) {
        if (md == null) return 0;
        int c = 0, i = 0;
        while ((i = md.indexOf("<img", i)) >= 0) { c++; i += 4; }
        return c;
    }

    private List<java.nio.file.Path> artifactDocDirs(String docId) {
        String dir = ragProperties != null && ragProperties.getArtifact() != null
                ? ragProperties.getArtifact().getDir() : "data/artifacts";
        java.nio.file.Path configured = java.nio.file.Paths.get(dir, docId).normalize().toAbsolutePath();
        return List.of(
                configured,
                java.nio.file.Paths.get("backend", dir, docId).normalize().toAbsolutePath(),
                java.nio.file.Paths.get("..", dir, docId).normalize().toAbsolutePath()
        );
    }

    // ==================== Debug Endpoints ====================

    public List<ChunkTreeNode> listChunksFull(String docId) {
        RagService svc = rag();
        return svc.listChunksFull(docId);
    }

    public DebugRetrieveResult retrieveDebug(KnowledgeRetrieveTestRequest req) {
        if (req.getDirectory() == null || req.getDirectory().isBlank()) {
            throw new IllegalArgumentException("directory is required");
        }
        String scope = resolveScope(req.getDirectory());
        RagService svc = rag();

        RetrieveMode mode = switch (req.getMode() != null ? req.getMode().toLowerCase() : "") {
            case "vector_only" -> RetrieveMode.VECTOR_ONLY;
            case "lexical_only", "bm25_only" -> RetrieveMode.LEXICAL_ONLY;
            case "hybrid_rerank" -> RetrieveMode.HYBRID_RERANK;
            default -> RetrieveMode.HYBRID;
        };
        int topK = clamp(req.getTopK(), 1, 50, 5);
        double minScore = clamp(req.getMinScore(), 0.0, 1.0, 0.1);

        RagQuery query = new RagQuery(req.getQuery(), scope,
                req.getCollection() != null ? req.getCollection() : "",
                null, topK, minScore, mode, true);

        try {
            return svc.retrieveDebug(query);
        } catch (Exception e) {
            log.error("retrieveDebug failed: {}", e.getMessage(), e);
            throw new RuntimeException("RAG debug retrieval failed: " + e.getMessage(), e);
        }
    }

    // ==================== Config workbench ====================

    /** 读取当前运行时配置（API Key 做脱敏处理）。 */
    public Map<String, Object> getConfig() {
        if (ragProperties == null) return Map.of("error", "RagProperties not available");
        var e = ragProperties.getEmbedding();
        var r = ragProperties.getRerank();
        var s = ragProperties.getSearch();
        var c = ragProperties.getChunk();
        Map<String, Object> embed = new LinkedHashMap<>();
        embed.put("provider", e.getProvider()); embed.put("model", e.getModel());
        embed.put("baseUrl", e.getBaseUrl()); embed.put("apiKey", maskKey(e.getApiKey()));
        embed.put("dimension", e.getDimension()); embed.put("batchSize", e.getBatchSize());
        Map<String, Object> rerank = new LinkedHashMap<>();
        rerank.put("enabled", r.isEnabled()); rerank.put("provider", r.getProvider());
        rerank.put("baseUrl", r.getBaseUrl()); rerank.put("apiKey", maskKey(r.getApiKey()));
        rerank.put("topN", r.getTopN());
        Map<String, Object> search = new LinkedHashMap<>();
        search.put("defaultMode", ragProperties.getDefaultMode()); search.put("topK", ragProperties.getTopK());
        search.put("minScore", ragProperties.getMinScore()); search.put("vectorWeight", s.getVectorWeight());
        search.put("bm25Weight", s.getBm25Weight()); search.put("mergeMode", s.getMergeMode());
        Map<String, Object> chunk = new LinkedHashMap<>();
        chunk.put("sizeTokens", c.getSizeTokens()); chunk.put("overlapTokens", c.getOverlapTokens());
        chunk.put("contextualEnabled", c.getContextual().isEnabled());
        return Map.of("embedding", embed, "rerank", rerank, "search", search, "chunk", chunk);
    }

    /** 更新运行时配置（内存生效，重启后恢复 application.properties 默认值）。 */
    @SuppressWarnings("unchecked")
    public void saveConfig(Map<String, Object> config) {
        if (ragProperties == null) throw new IllegalStateException("RagProperties not available");
        if (config.containsKey("embedding")) {
            var m = (Map<String, Object>) config.get("embedding");
            var emb = ragProperties.getEmbedding();
            if (m.containsKey("provider")) emb.setProvider((String) m.get("provider"));
            if (m.containsKey("model")) emb.setModel((String) m.get("model"));
            if (m.containsKey("baseUrl")) emb.setBaseUrl((String) m.get("baseUrl"));
            String ak = (String) m.get("apiKey");
            if (ak != null && !ak.contains("****")) emb.setApiKey(ak);
            if (m.containsKey("dimension")) emb.setDimension(((Number) m.get("dimension")).intValue());
            if (m.containsKey("batchSize")) emb.setBatchSize(((Number) m.get("batchSize")).intValue());
        }
        if (config.containsKey("rerank")) {
            var m = (Map<String, Object>) config.get("rerank");
            var rer = ragProperties.getRerank();
            if (m.containsKey("enabled")) rer.setEnabled((Boolean) m.get("enabled"));
            if (m.containsKey("provider")) rer.setProvider((String) m.get("provider"));
            if (m.containsKey("baseUrl")) rer.setBaseUrl((String) m.get("baseUrl"));
            String ak = (String) m.get("apiKey");
            if (ak != null && !ak.contains("****")) rer.setApiKey(ak);
            if (m.containsKey("topN")) rer.setTopN(((Number) m.get("topN")).intValue());
        }
        if (config.containsKey("search")) {
            var m = (Map<String, Object>) config.get("search");
            if (m.containsKey("defaultMode")) ragProperties.setDefaultMode((String) m.get("defaultMode"));
            if (m.containsKey("topK")) ragProperties.setTopK(((Number) m.get("topK")).intValue());
            if (m.containsKey("minScore")) ragProperties.setMinScore(((Number) m.get("minScore")).doubleValue());
            var sr = ragProperties.getSearch();
            if (m.containsKey("vectorWeight")) sr.setVectorWeight(((Number) m.get("vectorWeight")).doubleValue());
            if (m.containsKey("bm25Weight")) sr.setBm25Weight(((Number) m.get("bm25Weight")).doubleValue());
            if (m.containsKey("mergeMode")) sr.setMergeMode((String) m.get("mergeMode"));
        }
        if (config.containsKey("chunk")) {
            var m = (Map<String, Object>) config.get("chunk");
            var chk = ragProperties.getChunk();
            if (m.containsKey("sizeTokens")) chk.setSizeTokens(((Number) m.get("sizeTokens")).intValue());
            if (m.containsKey("overlapTokens")) chk.setOverlapTokens(((Number) m.get("overlapTokens")).intValue());
            if (m.containsKey("contextualEnabled")) chk.getContextual().setEnabled((Boolean) m.get("contextualEnabled"));
        }
        log.info("RAG config updated at runtime by user");
    }

    /** 调用当前运行实例 health() 并计时，用于前端验活按钮。 */
    public Map<String, Object> pingEmbedder() {
        Map<String, Object> r = pingRuntimeHealth();
        if (ragProperties != null) {
            r.put("embeddingModel", ragProperties.getEmbedding().getModel());
            r.put("rerankModel", ragProperties.getRerank().getProvider());
        }
        return r;
    }

    /** 用前端表单里的临时配置直连 provider，不依赖已启动的 EmbeddingModel 实例。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> pingConfig(Map<String, Object> config) {
        String target = stringVal(config.get("target"));
        if (target == null || target.isBlank()) target = "embedding";

        Map<String, Object> section = config.get(target) instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        Map<String, Object> result = "rerank".equals(target)
                ? pingRerank(section)
                : pingEmbedding(section);
        result.put("target", target);
        return result;
    }

    private Map<String, Object> pingRuntimeHealth() {
        try {
            long t0 = System.currentTimeMillis();
            RagHealth h = rag().health();
            long ms = System.currentTimeMillis() - t0;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("ok", h.embedderReady()); r.put("latencyMs", ms);
            r.put("embedderReady", h.embedderReady()); r.put("vectorStoreReady", h.vectorStoreReady());
            r.put("lexicalReady", h.lexicalRetrieverReady()); r.put("rerankerReady", h.rerankerReady());
            r.put("providerInfo", h.providerInfo());
            if (!h.embedderReady()) r.put("error", "运行中的 EmbeddingModel 未就绪；如刚修改 API Key，请先用卡片上的测试连接验证新 Key，保存后重启才会重建模型实例");
            return r;
        } catch (Exception ex) {
            return Map.of("ok", false, "latencyMs", -1L, "error", sanitizeDiagnostic(ex.getMessage()));
        }
    }

    private Map<String, Object> pingEmbedding(Map<String, Object> config) {
        String baseUrl = firstNonBlank(stringVal(config.get("baseUrl")), ragProperties != null ? ragProperties.getEmbedding().getBaseUrl() : "https://api.siliconflow.cn/v1");
        String model = normalizeSiliconFlowModel(firstNonBlank(stringVal(config.get("model")), ragProperties != null ? ragProperties.getEmbedding().getModel() : "bge-m3"), "BAAI/bge-m3");
        String apiKey = firstNonBlank(unmaskedKey(stringVal(config.get("apiKey"))), ragProperties != null ? ragProperties.getEmbedding().getApiKey() : "");
        if (apiKey == null || apiKey.isBlank()) return diagnostic(false, 0, model, "API Key 为空，请先填写有效密钥");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("input", "healthcheck");
        return postProvider(buildApiEndpoint(baseUrl, "embeddings"), apiKey, model, body);
    }

    private Map<String, Object> pingRerank(Map<String, Object> config) {
        String baseUrl = firstNonBlank(stringVal(config.get("baseUrl")), ragProperties != null ? ragProperties.getRerank().getBaseUrl() : "https://api.siliconflow.cn");
        String model = normalizeSiliconFlowModel(firstNonBlank(stringVal(config.get("provider")), ragProperties != null ? ragProperties.getRerank().getProvider() : "bge-reranker"), "BAAI/bge-reranker-v2-m3");
        String apiKey = firstNonBlank(unmaskedKey(stringVal(config.get("apiKey"))), ragProperties != null ? firstNonBlank(ragProperties.getRerank().getApiKey(), ragProperties.getEmbedding().getApiKey()) : "");
        if (apiKey == null || apiKey.isBlank()) return diagnostic(false, 0, model, "API Key 为空，请先填写有效密钥");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("query", "healthcheck");
        body.put("documents", List.of("healthcheck"));
        body.put("top_n", 1);
        body.put("return_documents", false);
        return postProvider(buildApiEndpoint(baseUrl, "rerank"), apiKey, model, body);
    }

    private Map<String, Object> postProvider(String url, String apiKey, String model, Map<String, Object> body) {
        long t0 = System.currentTimeMillis();
        try {
            var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(8));
            factory.setReadTimeout(Duration.ofSeconds(20));
            RestTemplate restTemplate = new RestTemplate(factory);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            ResponseEntity<String> resp = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
            return diagnostic(resp.getStatusCode().is2xxSuccessful(), System.currentTimeMillis() - t0, model, "连接成功");
        } catch (HttpStatusCodeException ex) {
            String msg = "HTTP " + ex.getStatusCode().value() + ": " + sanitizeDiagnostic(ex.getResponseBodyAsString());
            return diagnostic(false, System.currentTimeMillis() - t0, model, msg);
        } catch (Exception ex) {
            return diagnostic(false, System.currentTimeMillis() - t0, model, sanitizeDiagnostic(ex.getMessage()));
        }
    }

    private static Map<String, Object> diagnostic(boolean ok, long latencyMs, String model, String message) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", ok); r.put("latencyMs", latencyMs); r.put("model", model);
        if (ok) r.put("message", message); else r.put("error", message != null && !message.isBlank() ? message : "连接失败");
        return r;
    }

    static String buildApiEndpoint(String baseUrl, String api) {
        String base = baseUrl != null && !baseUrl.isBlank() ? baseUrl.trim() : "https://api.siliconflow.cn";
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (!base.endsWith("/v1")) base += "/v1";
        return base + "/" + api;
    }

    static String normalizeSiliconFlowModel(String model, String fallback) {
        if (model == null || model.isBlank() || "bge".equalsIgnoreCase(model) || "bge-reranker".equalsIgnoreCase(model)) return fallback;
        String m = model.trim();
        if ("bge-m3".equalsIgnoreCase(m)) return "BAAI/bge-m3";
        if ("bge-reranker-v2-m3".equalsIgnoreCase(m)) return "BAAI/bge-reranker-v2-m3";
        return m;
    }

    static String sanitizeDiagnostic(String message) {
        if (message == null) return "";
        var bearer = Pattern.compile("Bearer\\s+(sk-[A-Za-z0-9_-]{8,})").matcher(message);
        String masked = bearer.replaceAll(match -> "Bearer " + maskKey(match.group(1)));
        var raw = Pattern.compile("(sk-[A-Za-z0-9_-]{8,})").matcher(masked);
        return raw.replaceAll(match -> maskKey(match.group(1)));
    }

    private static String maskKey(String key) {
        if (key == null || key.isBlank()) return "";
        if (key.length() <= 8) return "****";
        return key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

    private static String unmaskedKey(String key) { return key != null && !key.contains("****") ? key : ""; }
    private static String stringVal(Object v) { return v instanceof String s ? s.trim() : null; }
    private static String firstNonBlank(String a, String b) { return a != null && !a.isBlank() ? a : b; }
}

package com.winning.ihs.agentic.modules.knowledge;

import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.knowledge.dto.*;
import com.winning.ihs.agentrt.rag.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.*;

/**
 * Knowledge 管理 Service —— 委托 RagService.Holder.INSTANCE，只做 DTO 装配 + 鉴权前置委托 + directory→scope 映射。
 * 照搬 MemoryManagementService 范式，不对引擎写入逻辑做任何重编。
 */
@Service
public class KnowledgeManagementService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeManagementService.class);

    /**
     * 将前端 directory 映射为 workspaceScope。
     * 沿用记忆系统规则：directory 即 scope；空 → ""（全局）。
     */
    private static String resolveScope(String directory) {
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
        return r;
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

        String textContent = "pdf".equals(format) ? null : new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8);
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
        return r;
    }

    private static String inferFormat(String filename) {
        if (filename == null) return "text";
        String lower = filename.toLowerCase();
        if (lower.endsWith(".pdf")) return "pdf";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "html";
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) return "markdown";
        if (lower.endsWith(".txt")) return "text";
        return "text";
    }

    // ==================== Delete ====================

    public void delete(String docId, String directory) {
        requireDirectory(directory);
        String scope = resolveScope(directory);
        RagService svc = rag();
        svc.delete(new DeleteRequest(docId, "", scope));
        log.info("Knowledge delete: docId={}", docId);
    }

    // ==================== Retrieve Test ====================

    public List<KnowledgeRetrieveHit> retrieveTest(KnowledgeRetrieveTestRequest req) {
        requireDirectory(req.getDirectory());
        String scope = resolveScope(req.getDirectory());
        RagService svc = rag();

        if (req.getQuery() == null || req.getQuery().isBlank()) {
            return List.of();
        }

        RetrieveMode mode = "vector_only".equalsIgnoreCase(req.getMode()) ? RetrieveMode.VECTOR_ONLY
                : "hybrid_rerank".equalsIgnoreCase(req.getMode()) ? RetrieveMode.HYBRID_RERANK
                : RetrieveMode.HYBRID;
        // 后端 clamp：topK 1–50，minScore 0–1，NaN→默认
        int topK = clamp(req.getTopK(), 1, 50, 5);
        double minScore = clamp(req.getMinScore(), 0.0, 1.0, 0.1);

        RagQuery query = new RagQuery(req.getQuery(), scope,
                req.getCollection() != null ? req.getCollection() : "",
                null, topK, minScore, mode);

        try {
            List<KnowledgePassage> passages = svc.retrieve(query);
            return passages.stream().map(p -> {
                KnowledgeRetrieveHit hit = new KnowledgeRetrieveHit();
                hit.setId(p.id());
                hit.setDocId(p.docId());
                hit.setContent(p.content());
                hit.setScore(p.score());
                hit.setSourceUri(p.sourceUri());
                return hit;
            }).toList();
        } catch (Exception e) {
            log.error("retrieveTest failed: {}", e.getMessage(), e);
            throw new RuntimeException("RAG retrieval failed: " + e.getMessage(), e);
        }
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
}

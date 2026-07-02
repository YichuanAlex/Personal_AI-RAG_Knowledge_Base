package com.winning.ihs.agentic.modules.knowledge;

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

    @Autowired(required = false)
    private RagProperties ragProperties;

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

package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.rag.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.*;

/**
 * RAG / Knowledge 管理端点 —— 摄入、检索、删除、健康检查。
 * <p>
 * 对应规格 §5.2「摄入触发方式：管理端/批处理调用 RagService.ingest」。
 * 注入 agentrt-rag 模块的 RagService bean，不对子模块引入 web 依赖。
 * </p>
 * <p>agentrt.rag.enabled=false 时所有端点返回 503。</p>
 */
@RestController
@RequestMapping("/api/rag")
@ConditionalOnProperty(prefix = "agentrt.rag", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RagAdminController {

    private static final Logger log = LoggerFactory.getLogger(RagAdminController.class);

    private final RagService ragService;

    public RagAdminController(RagService ragService) {
        this.ragService = ragService;
    }

    /** 模块开关守门：enabled=false 时所有写/读端点返回 503。 */
    private <T> Result<T> checkEnabled() {
        if (ragService == null || RagService.Holder.INSTANCE == null) {
            return Result.error(503, "RAG service unavailable (agentrt.rag.enabled=false or not initialized)");
        }
        return null;
    }

    // ==================== 摄入 ====================

    /**
     * POST /api/rag/ingest — 摄入文档（Markdown / 纯文本）。
     * 请求体：{"docId":"...", "content":"...", "title":"...", "collection":"...", "workspaceScope":"..."}
     */
    @PostMapping("/ingest")
    public Result<IngestResult> ingest(@RequestBody Map<String, Object> body) {
        Result<IngestResult> guard = checkEnabled();
        if (guard != null) return guard;

        String docId = (String) body.get("docId");
        String content = (String) body.get("content");
        if (docId == null || docId.isBlank()) {
            return Result.error(400, "docId is required");
        }
        if (content == null || content.isBlank()) {
            return Result.error(400, "content is required");
        }

        String title = (String) body.getOrDefault("title", docId);
        String collection = (String) body.getOrDefault("collection", "default");
        String scope = (String) body.getOrDefault("workspaceScope", "");
        boolean allowOverwrite = body.get("allowOverwrite") instanceof Boolean b ? b : true;

        try {
            DocumentSource source = new DocumentSource(content, title, null, "markdown");
            IngestOptions options = new IngestOptions(false, allowOverwrite);
            IngestRequest request = new IngestRequest(collection, scope, docId, source, options);

            IngestResult result = ragService.ingest(request);
            log.info("RAG ingest: docId={} chunks={} embedded={}", docId, result.chunks(), result.embedded());
            return Result.success(result);
        } catch (Exception e) {
            log.error("RAG ingest failed: docId={} error={}", docId, e.getMessage(), e);
            return Result.error(500, "Ingest failed: " + e.getMessage());
        }
    }

    // ==================== 检索 ====================

    /**
     * POST /api/rag/retrieve — 检索知识片段（调试/验证用）。
     * 请求体：{"query":"...", "topK":5, "mode":"hybrid", "collection":"...", "workspaceScope":"..."}
     */
    @PostMapping("/retrieve")
    public Result<List<KnowledgePassage>> retrieve(@RequestBody Map<String, Object> body) {
        Result<List<KnowledgePassage>> guard = checkEnabled();
        if (guard != null) return guard;

        String query = (String) body.get("query");
        if (query == null || query.isBlank()) {
            return Result.error(400, "query is required");
        }

        int topK = body.get("topK") instanceof Number n ? n.intValue() : 8;
        double minScore = body.get("minScore") instanceof Number n ? n.doubleValue() : 0.3;
        String modeStr = (String) body.getOrDefault("mode", "hybrid");
        String collection = (String) body.getOrDefault("collection", "default");
        String scope = (String) body.getOrDefault("workspaceScope", "");

        RetrieveMode mode = switch (modeStr.toLowerCase()) {
            case "vector_only" -> RetrieveMode.VECTOR_ONLY;
            case "hybrid_rerank" -> RetrieveMode.HYBRID_RERANK;
            default -> RetrieveMode.HYBRID;
        };

        try {
            RagQuery ragQuery = new RagQuery(query, scope, collection, null, topK, minScore, mode);
            List<KnowledgePassage> results = ragService.retrieve(ragQuery);
            return Result.success(results);
        } catch (Exception e) {
            log.error("RAG retrieve failed: query={} error={}", query, e.getMessage(), e);
            return Result.error(500, "Retrieve failed: " + e.getMessage());
        }
    }

    // ==================== 删除 ====================

    /**
     * DELETE /api/rag/docs/{docId} — 删除文档及其全部 chunk。
     * 可选参数：collection、workspaceScope
     */
    @DeleteMapping("/docs/{docId}")
    public Result<Map<String, Object>> deleteDoc(@PathVariable String docId,
                                                  @RequestParam(defaultValue = "default") String collection,
                                                  @RequestParam(defaultValue = "") String workspaceScope) {
        Result<Map<String, Object>> guard = checkEnabled();
        if (guard != null) return guard;

        if (docId == null || docId.isBlank()) {
            return Result.error(400, "docId is required");
        }

        try {
            DeleteRequest request = new DeleteRequest(docId, collection, workspaceScope);
            int deleted = ragService.delete(request);
            log.info("RAG delete: docId={} deleted={}", docId, deleted);
            return Result.success(Map.of("docId", docId, "deletedChunks", deleted));
        } catch (Exception e) {
            log.error("RAG delete failed: docId={} error={}", docId, e.getMessage(), e);
            return Result.error(500, "Delete failed: " + e.getMessage());
        }
    }

    // ==================== 文档列表 ====================

    /**
     * POST /api/rag/list-docs — 文档列表（调试用）。
     */
    @PostMapping("/list-docs")
    public Result<List<KnowledgeDoc>> listDocs(@RequestBody Map<String, Object> body) {
        Result<List<KnowledgeDoc>> guard = checkEnabled();
        if (guard != null) return guard;

        String collection = (String) body.getOrDefault("collection", "");
        String scope = (String) body.getOrDefault("workspaceScope", "");
        String keyword = (String) body.getOrDefault("keyword", "");
        int offset = body.get("offset") instanceof Number n ? n.intValue() : 0;
        int limit = body.get("limit") instanceof Number n ? n.intValue() : 20;

        try {
            ListDocsRequest req = new ListDocsRequest(collection, scope, keyword, offset, limit);
            List<KnowledgeDoc> docs = ragService.listDocs(req);
            return Result.success(docs);
        } catch (Exception e) {
            log.error("RAG listDocs failed: {}", e.getMessage(), e);
            return Result.error(500, "ListDocs failed: " + e.getMessage());
        }
    }

    // ==================== 健康检查 ====================

    /**
     * GET /api/rag/health — 模块健康检查（不依赖鉴权）。
     */
    @GetMapping("/health")
    public Result<RagHealth> health() {
        if (ragService == null || RagService.Holder.INSTANCE == null) {
            return Result.error(503, "RAG service unavailable");
        }
        try {
            RagHealth h = ragService.health();
            return Result.success(h);
        } catch (Exception e) {
            return Result.error(500, "Health check failed: " + e.getMessage());
        }
    }

    // ==================== 文档列表 ====================

    /**
     * GET /api/rag/docs — 列出已摄入文档（按 collection/scope 过滤）。
     */
    @GetMapping("/docs")
    public Result<List<Map<String, Object>>> listDocs(
            @RequestParam(defaultValue = "default") String collection,
            @RequestParam(defaultValue = "") String workspaceScope) {
        Result<List<Map<String, Object>>> guard = checkEnabled();
        if (guard != null) return guard;

        // 当前实现通过 ragService 接口暂不暴露 list；返回空列表提示使用 retrieve
        return Result.success(List.of(Map.of(
                "note", "Use POST /api/rag/retrieve to query indexed knowledge.",
                "collection", collection,
                "workspaceScope", workspaceScope
        )));
    }
}

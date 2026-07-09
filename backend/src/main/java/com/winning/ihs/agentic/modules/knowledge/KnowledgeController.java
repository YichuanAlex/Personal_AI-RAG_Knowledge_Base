package com.winning.ihs.agentic.modules.knowledge;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.knowledge.dto.*;
import com.winning.ihs.agentrt.rag.api.DebugRetrieveResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Knowledge 管理 Controller —— POST 端点，经 ApiResponse 统一包裹。
 *
 * ★ SSOT: agt2java/docs/architecture/knowledge-api-contract.md
 * ★ 旧版 RagAdminController (/api/rag) 已废弃，不要改它。
 * ★ 前端: frontend/src/api/knowledgeApi.ts
 */
@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeManagementService knowledgeManagementService;

    @PostMapping("/summary")
    public ApiResponse<KnowledgeSummaryView> summary(@RequestBody KnowledgeListRequest req) {
        return ApiResponse.ok(knowledgeManagementService.summary(req.getDirectory()));
    }

    @PostMapping("/list")
    public ApiResponse<PageResponse<KnowledgeDocView>> list(@RequestBody KnowledgeListRequest req) {
        return ApiResponse.ok(knowledgeManagementService.list(req));
    }

    @PostMapping("/upload")
    public ApiResponse<KnowledgeUploadResult> upload(@RequestBody KnowledgeUploadRequest req) {
        return ApiResponse.ok(knowledgeManagementService.upload(req));
    }

    /**
     * Multipart 文件上传通路：支持 .md / .txt / .pdf / .html 文件。
     * 前端可用 FormData 提交，后端自动识别格式并转入 RagService.ingest。
     */
    @PostMapping("/upload-file")
    public ApiResponse<KnowledgeUploadResult> uploadFile(
            @RequestParam("directory") String directory,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "collection", required = false, defaultValue = "default") String collection) {
        return ApiResponse.ok(knowledgeManagementService.uploadFile(directory, file, title, collection));
    }

    /**
     * 异步文件上传:大文档(PDF OCR)耗时长,立即返回 jobId,前端轮询 /ingest-status。
     */
    @PostMapping("/upload-file-async")
    public ApiResponse<Map<String, String>> uploadFileAsync(
            @RequestParam("directory") String directory,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "collection", required = false, defaultValue = "default") String collection) {
        String jobId = knowledgeManagementService.uploadFileAsync(directory, file, title, collection);
        return ApiResponse.ok(Map.of("jobId", jobId));
    }

    /** 异步文本上传:立即返回 jobId。 */
    @PostMapping("/upload-async")
    public ApiResponse<Map<String, String>> uploadAsync(@RequestBody KnowledgeUploadRequest req) {
        String jobId = knowledgeManagementService.uploadAsync(req);
        return ApiResponse.ok(Map.of("jobId", jobId));
    }

    /** 查询异步摄入进度。jobId 放在 KnowledgeIdRequest.docId 字段。 */
    @PostMapping("/ingest-status")
    public ApiResponse<com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestJob> ingestStatus(
            @RequestBody KnowledgeIdRequest req) {
        return ApiResponse.ok(knowledgeManagementService.ingestStatus(req.getDocId()));
    }

    /** 查询异步摄入流式事件。body: {"docId":"job-xxx","afterSeq":0}。 */
    @PostMapping("/ingest-events")
    public ApiResponse<List<com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestEvent>> ingestEvents(
            @RequestBody Map<String, Object> req) {
        String jobId = String.valueOf(req.getOrDefault("docId", ""));
        Object after = req.get("afterSeq");
        long afterSeq = after instanceof Number n ? n.longValue() : 0L;
        return ApiResponse.ok(knowledgeManagementService.ingestEvents(jobId, afterSeq));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody KnowledgeIdRequest req) {
        knowledgeManagementService.delete(req.getDocId(), req.getDirectory());
        return ApiResponse.ok(null);
    }

    @PostMapping("/detail")
    public ApiResponse<DocumentDetailResponse> detail(@RequestBody KnowledgeIdRequest req) {
        return ApiResponse.ok(knowledgeManagementService.getDetail(req.getDocId(), req.getDirectory()));
    }

    @PostMapping("/retrieve-test")
    public ApiResponse<List<KnowledgeRetrieveHit>> retrieveTest(@RequestBody KnowledgeRetrieveTestRequest req) {
        return ApiResponse.ok(knowledgeManagementService.retrieveTest(req));
    }

    /** RAG 健康摘要 —— 前端可据此展示 provider/开关状态。 */
    @PostMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(knowledgeManagementService.health());
    }

    /** 文档解析引擎状态 —— 前端状态面板:当前 PDF 方案、引擎健康、模型信息。 */
    @PostMapping("/parser-status")
    public ApiResponse<Map<String, Object>> parserStatus() {
        return ApiResponse.ok(knowledgeManagementService.parserStatus());
    }

    /** 读取当前运行时 RAG 配置（API Key 脱敏）。 */
    @PostMapping("/config")
    public ApiResponse<Map<String, Object>> getConfig() {
        return ApiResponse.ok(knowledgeManagementService.getConfig());
    }

    /** 更新运行时 RAG 配置（内存生效，重启后恢复 application.properties 默认值）。 */
    @PostMapping("/config/save")
    public ApiResponse<Void> saveConfig(@RequestBody Map<String, Object> config) {
        knowledgeManagementService.saveConfig(config);
        return ApiResponse.ok(null);
    }

    /** 验活：有请求体时用表单配置直连 provider；无请求体时检查当前运行实例。 */
    @PostMapping("/config/ping")
    public ApiResponse<Map<String, Object>> ping(@RequestBody(required = false) Map<String, Object> config) {
        return ApiResponse.ok(config == null || config.isEmpty()
                ? knowledgeManagementService.pingEmbedder()
                : knowledgeManagementService.pingConfig(config));
    }

    /** 读取 PDF 解析产物中的裁切图 (.run/data/rag-parse/{docId}/{path})。 */
    @GetMapping(value = "/parse-image", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> parseImage(
            @RequestParam("docId") String docId,
            @RequestParam("path") String path) {
        byte[] data = knowledgeManagementService.loadParseImage(docId, path);
        if (data == null) {
            return ResponseEntity.notFound().build();
        }
        String lower = path.toLowerCase();
        MediaType type = lower.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().contentType(type).body(data);
    }

    // ==================== 调试端点（只读，无鉴权风险，内网调试用） ====================

    /** 获取某文档的完整 chunk 层级树（含 parent/children/bbox 等）。 */
    @GetMapping("/chunks")
    public ApiResponse<List<com.winning.ihs.agentrt.rag.api.ChunkTreeNode>> chunks(
            @RequestParam String docId) {
        return ApiResponse.ok(knowledgeManagementService.listChunksFull(docId));
    }

    /** 调试检索：返回完整流程中间态。 */
    @PostMapping("/retrieve-debug")
    public ApiResponse<DebugRetrieveResult> retrieveDebug(
            @RequestBody com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeRetrieveTestRequest req) {
        return ApiResponse.ok(knowledgeManagementService.retrieveDebug(req));
    }
}

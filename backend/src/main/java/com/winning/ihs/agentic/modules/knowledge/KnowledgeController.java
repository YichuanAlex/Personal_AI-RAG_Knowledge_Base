package com.winning.ihs.agentic.modules.knowledge;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.knowledge.dto.*;
import lombok.RequiredArgsConstructor;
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

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody KnowledgeIdRequest req) {
        knowledgeManagementService.delete(req.getDocId(), req.getDirectory());
        return ApiResponse.ok(null);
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
}

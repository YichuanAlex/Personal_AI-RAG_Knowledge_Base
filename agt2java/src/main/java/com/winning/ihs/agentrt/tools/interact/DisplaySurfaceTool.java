package com.winning.ihs.agentrt.tools.interact;


import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * Display surface tool — mirrors TS DisplaySurfaceTool.ts 1:1.
 *
 * 默认非阻断；若误用于 blocking 表单，运行时自动纠偏为阻断。
 */
public class DisplaySurfaceTool {

    private static final String PROMPT_EN =
            "Display an A2UI form without blocking the agent. " +
            "ONLY for forms marked (mode: display) in the catalog. " +
            "The Agent does NOT block and can continue generating text after this tool returns.\n\n" +
            "Do NOT use for (mode: blocking) forms — use await_surface instead.\n\n" +
            "Arguments: surfaceId (required), formId (optional), data (optional)\n" +
            "⚠ If the template has a2uiParams, call get_a2ui_template_info first to see desc, " +
            "reason values based on session context and fill them into data. data keys match a2uiParams tar (strip leading /).";

    private static final String PROMPT_ZH =
            "显示 A2UI 表单，不阻塞智能体。" +
            "仅用于目录中标记为 (mode: display) 的表单。" +
            "智能体不会阻塞，此工具返回后可以继续生成文本。\n\n" +
            "不要用于 (mode: blocking) 的表单 — 请使用 await_surface 代替。\n\n" +
            "参数：surfaceId（必填）、formId（可选）、data（可选）\n" +
            "⚠ 若模板含 a2uiParams 推理参数，请先调用 get_a2ui_template_info 查看 desc 描述，" +
            "基于会诊上下文推理参数值后填入 data。data 键名与 a2uiParams tar 一致（去掉前导 /）。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public DisplaySurfaceTool() { INSTANCE = this; }
    public static volatile DisplaySurfaceTool INSTANCE;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Tool(name = "display_surface", description = "Display an A2UI form without blocking the agent")
    public Map<String, Object> displaySurface(
            @ToolParam(description = "The A2UI surface ID for display-only rendering") String surfaceId,
            @ToolParam(description = "Preset A2UI form template formId (defaults to surfaceId)") String formId,
            @ToolParam(description = "Optional initial data overrides for the form template") Map<String, Object> data) {

        String resolvedFormId = formId != null && !formId.isEmpty()
                ? formId
                : (surfaceId != null && !surfaceId.isEmpty() ? surfaceId : "unknown");
        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve(resolvedFormId);
        String mode = meta != null ? meta.mode : "blocking";
        String resolvedSurfaceId = meta != null
                ? meta.surfaceId
                : (surfaceId != null ? surfaceId : "unknown");

        // 读取模板 a2uiParams
        java.util.List<Object> a2uiParamsList = null;
        try {
            A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate(resolvedFormId);
            if (hit != null) {
                JsonNode templateContent = A2uiCatalogResolver.loadTemplateContent(hit.filePath);
                JsonNode a2uiParamsNode = templateContent.get("a2uiParams");
                if (a2uiParamsNode != null && a2uiParamsNode.isArray()) {
                    a2uiParamsList = MAPPER.convertValue(a2uiParamsNode, java.util.List.class);
                }
            }
        } catch (Exception e) {
            // 读取 a2uiParams 失败不影响主流程
        }

        // runtime 纠偏：blocking 表单应走阻断
        if (!"display".equals(mode)) {
            InteractRequest.ToolContext toolCtx = ContextHolder.get();
            String sessionID = ContextHolder.getSessionID();
            if (sessionID == null) sessionID = "unknown";

            Map<String, Object> payload = new java.util.LinkedHashMap<>();
            payload.put("formId", resolvedFormId);
            if (data != null) payload.put("data", data);
            if (a2uiParamsList != null) payload.put("a2uiParams", a2uiParamsList);

            InteractRequest req = InteractService.INSTANCE.request(
                    sessionID, "surface", payload, toolCtx, resolvedSurfaceId);

            return Map.of(
                    "__suspend", true,
                    "__suspendType", "interact",
                    "title", "Waiting for response: " + resolvedFormId,
                    "output", "Waiting for user to complete the form...",
                    "metadata", Map.of(
                            "requestID", req.getRequestID(),
                            "surfaceId", resolvedFormId,
                            "resolvedSurfaceId", resolvedSurfaceId
                    )
            );
        }

        // 非阻断展示仍创建 surface request，确保前端能拿到可渲染的交互上下文（但不挂起推理）
        InteractRequest.ToolContext toolCtx = ContextHolder.get();
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("formId", resolvedFormId);
        if (data != null) payload.put("data", data);
        if (a2uiParamsList != null) payload.put("a2uiParams", a2uiParamsList);
        InteractRequest req = InteractService.INSTANCE.request(
                sessionID, "surface", payload, toolCtx, resolvedSurfaceId);

        return Map.of(
                "title", "Display: " + resolvedFormId,
                "output", "<a2ui-surface surfaceId=\"" + resolvedSurfaceId + "\" />",
                "metadata", Map.of(
                        "requestID", req.getRequestID(),
                        "surfaceId", resolvedFormId,
                        "resolvedSurfaceId", resolvedSurfaceId,
                        "mode", "display"
                )
        );
    }
}
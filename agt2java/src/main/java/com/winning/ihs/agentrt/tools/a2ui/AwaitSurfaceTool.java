package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * Await surface tool — mirrors TS AwaitSurfaceTool.ts 1:1.
 *
 * Payload structure aligned with TS: {formId, header, data}.
 * Returns __suspend + __suspendType + title + output + metadata.
 */
public class AwaitSurfaceTool extends UiTool {

    private static final String PROMPT_EN =
            "Render an A2UI form and wait for user interaction. " +
            "ONLY for forms marked (mode: blocking) in the a2ui-form-catalog. " +
            "Do NOT use for (mode: display) forms — use display_surface instead. " +
            "Do NOT use for reasoning clarification — use ask_question instead.\n\n" +
            "Arguments: surfaceId (required), formId (optional), data (optional), header (optional)\n" +
            "⚠ If the template has a2uiParams, call get_a2ui_template_info first to see desc, " +
            "reason values based on session context and fill them into data. data keys match a2uiParams tar (strip leading /).";

    private static final String PROMPT_ZH =
            "渲染 A2UI 表单并等待用户交互。" +
            "仅用于 a2ui-form-catalog 中标记为 (mode: blocking) 的表单。" +
            "不要用于 (mode: display) 的表单 — 请使用 display_surface 代替。" +
            "不要用于推理澄清 — 请使用 ask_question 代替。\n\n" +
            "参数：surfaceId（必填）、formId（可选）、data（可选）、header（可选）\n" +
            "⚠ 若模板含 a2uiParams 推理参数，请先调用 get_a2ui_template_info 查看 desc 描述，" +
            "基于会诊上下文推理参数值后填入 data。data 键名与 a2uiParams tar 一致（去掉前导 /）。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    public AwaitSurfaceTool() { INSTANCE = this; }
    public static volatile AwaitSurfaceTool INSTANCE;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Tool(name = "await_surface", description = "Render an A2UI form and wait for user interaction")
    public Map<String, Object> awaitSurface(
            @ToolParam(description = "The A2UI surface ID to render and wait for") String surfaceId,
            @ToolParam(description = "Preset A2UI form template formId (defaults to surfaceId)") String formId,
            @ToolParam(description = "Optional initial data overrides for the form template") Map<String, Object> data,
            @ToolParam(description = "Short display label for the waiting status") String header) {

        Map<String, Object> blocked = blockInteractIfAutomation();
        if (blocked != null) {
            return blocked;
        }

        InteractRequest.ToolContext toolCtx = ContextHolder.get();
        String resolvedFormId = A2uiFormIdResolver.canonicalFormId(
                A2uiFormIdResolver.pickToolFormId(formId, surfaceId));
        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve(resolvedFormId);
        String mode = meta != null ? meta.mode : "blocking";
        String resolvedSurfaceId = meta != null ? meta.surfaceId : surfaceId;
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";

        // runtime 纠偏：display 表单应走非阻断
        if ("display".equals(mode)) {
            return Map.of(
                    "title", "Display: " + resolvedFormId,
                    "output", "<a2ui-surface surfaceId=\"" + resolvedSurfaceId + "\" />",
                    "metadata", Map.of("redirectedMode", "display", "surfaceId", resolvedFormId, "resolvedSurfaceId", resolvedSurfaceId)
            );
        }

        // TS-aligned payload: {formId, header, data, a2uiParams}
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("formId", resolvedFormId);
        payload.put("header", header != null ? header : "");
        if (data != null) payload.put("data", data);

        // 读取模板 a2uiParams 传入 payload，让前端知道哪些 data 键对应推理字段
        try {
            A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate(resolvedFormId);
            if (hit != null) {
                JsonNode templateContent = A2uiCatalogResolver.loadTemplateContent(hit.filePath);
                JsonNode a2uiParamsNode = templateContent.get("a2uiParams");
                if (a2uiParamsNode != null && a2uiParamsNode.isArray()) {
                    payload.put("a2uiParams", MAPPER.convertValue(a2uiParamsNode, java.util.List.class));
                }
            }
        } catch (Exception e) {
            // 读取 a2uiParams 失败不影响主流程
        }

        InteractRequest req = InteractService.INSTANCE.request(sessionID, "surface", payload, toolCtx, resolvedSurfaceId);

        String displayHeader = header != null ? header : resolvedFormId;
        return Map.of(
                "__suspend", true,
                "__suspendType", "interact",
                "title", "Waiting for response: " + displayHeader,
                "output", "Waiting for user to complete the form...",
                "metadata", Map.of("requestID", req.getRequestID(), "surfaceId", resolvedSurfaceId, "resolvedSurfaceId", resolvedSurfaceId)
        );
    }
}
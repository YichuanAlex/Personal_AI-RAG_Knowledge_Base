package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * Await surface tool — mirrors TS AwaitSurfaceTool.ts 1:1.
 *
 * Payload structure aligned with TS: {formId, header, data}.
 * Returns __suspend + __suspendType + title + output + metadata.
 */
public class AwaitSurfaceTool {

    private static final String PROMPT_EN =
            "Render an A2UI form and wait for user interaction. " +
            "ONLY for forms marked (mode: blocking) in the a2ui-form-catalog. " +
            "Do NOT use for (mode: display) forms — use display_surface instead. " +
            "Do NOT use for reasoning clarification — use ask_question instead.\n\n" +
            "Arguments: surfaceId (required), formId (optional), data (optional), header (optional)";

    private static final String PROMPT_ZH =
            "渲染 A2UI 表单并等待用户交互。" +
            "仅用于 a2ui-form-catalog 中标记为 (mode: blocking) 的表单。" +
            "不要用于 (mode: display) 的表单 — 请使用 display_surface 代替。" +
            "不要用于推理澄清 — 请使用 ask_question 代替。\n\n" +
            "参数：surfaceId（必填）、formId（可选）、data（可选）、header（可选）";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public AwaitSurfaceTool() { INSTANCE = this; }
    public static volatile AwaitSurfaceTool INSTANCE;

    @Tool(name = "await_surface", description = "Render an A2UI form and wait for user interaction")
    public Map<String, Object> awaitSurface(
            @ToolParam(description = "The A2UI surface ID to render and wait for") String surfaceId,
            @ToolParam(description = "Preset A2UI form template formId (defaults to surfaceId)") String formId,
            @ToolParam(description = "Optional initial data overrides for the form template") Map<String, Object> data,
            @ToolParam(description = "Short display label for the waiting status") String header) {

        InteractRequest.ToolContext toolCtx = ContextHolder.get();
        String resolvedFormId = formId != null && !formId.isEmpty()
                ? formId
                : (surfaceId != null && !surfaceId.isEmpty() ? surfaceId : "unknown");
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

        // TS-aligned payload: {formId, header, data}
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("formId", resolvedFormId);
        payload.put("header", header != null ? header : "");
        if (data != null) payload.put("data", data);

        InteractRequest req = InteractService.INSTANCE.request(sessionID, "surface", payload, toolCtx, resolvedSurfaceId);

        String displayHeader = header != null ? header : resolvedFormId;
        return Map.of(
                "__suspend", true,
                "__suspendType", "interact",
                "title", "Waiting for response: " + displayHeader,
                "output", "Waiting for user to complete the form...",
                "metadata", Map.of("requestID", req.getRequestID(), "surfaceId", resolvedFormId, "resolvedSurfaceId", resolvedSurfaceId)
        );
    }
}
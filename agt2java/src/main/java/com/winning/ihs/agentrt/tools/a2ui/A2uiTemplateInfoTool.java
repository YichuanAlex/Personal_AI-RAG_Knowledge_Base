package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver.TemplateHit;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.*;

/**
 * A2UI 模板信息查询工具 — 让 agent 在调用 surface 工具前查看模板的 a2uiParams 推理参数描述，
 * 从而在 session 内推理参数值并填入 data。
 */
public class A2uiTemplateInfoTool extends UiTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PROMPT_ZH =
            "查看 A2UI 预设模板的元信息，包括 a2uiParams 推理参数描述。" +
            "在调用 await_surface/display_surface 前，若模板可能含 a2uiParams，先调用此工具查看参数描述，" +
            "基于会诊上下文推理参数值后填入 surface 工具的 data 参数。data 键名与 a2uiParams tar 一致（去掉前导 /）。\n\n" +
            "参数：formId（必填）";

    private static final String PROMPT_EN =
            "View A2UI template metadata, including a2uiParams reasoning parameter descriptions. " +
            "Before calling await_surface/display_surface, if the template may have a2uiParams, call this tool first " +
            "to see what values need reasoning. Reason the values based on session context and fill them into the surface tool's data parameter. " +
            "data keys match a2uiParams tar (strip leading /).\n\n" +
            "Arguments: formId (required)";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public A2uiTemplateInfoTool() { INSTANCE = this; }
    public static volatile A2uiTemplateInfoTool INSTANCE;

    @Tool(name = "get_a2ui_template_info", description = "View A2UI template metadata and a2uiParams reasoning descriptions")
    public Map<String, Object> getTemplateInfo(
            @ToolParam(description = "The A2UI template formId to query") String formId) {

        if (formId == null || formId.isBlank()) {
            return Map.of("error", "formId is required");
        }

        String resolvedFormId = formId.trim();
        TemplateHit hit = A2uiCatalogResolver.findTemplate(resolvedFormId);
        if (hit == null) {
            return Map.of("error", "Template '" + resolvedFormId + "' not found");
        }

        try {
            JsonNode content = A2uiCatalogResolver.loadTemplateContent(hit.filePath);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("formId", resolvedFormId);
            result.put("bundleId", hit.bundleId);

            // 提取 surfaceId
            JsonNode surfaceIdNode = content.get("surfaceId");
            if (surfaceIdNode != null && surfaceIdNode.isTextual()) {
                result.put("surfaceId", surfaceIdNode.asText());
            }

            // 提取 catalogMeta.mode
            JsonNode catalogMeta = content.get("catalogMeta");
            if (catalogMeta != null && catalogMeta.isObject()) {
                JsonNode modeNode = catalogMeta.get("mode");
                if (modeNode != null && modeNode.isTextual()) {
                    result.put("mode", modeNode.asText());
                }
            }

            // 提取 a2uiParams（核心：让 agent 知道需要推理哪些参数）
            JsonNode a2uiParams = content.get("a2uiParams");
            if (a2uiParams != null && a2uiParams.isArray()) {
                result.put("a2uiParams", MAPPER.convertValue(a2uiParams, List.class));
            } else {
                result.put("a2uiParams", List.of());
            }

            // 提取 loadEventHandler.url（帮助 agent 了解模板的数据加载方式）
            JsonNode loadEventHandler = content.get("loadEventHandler");
            if (loadEventHandler != null && loadEventHandler.isObject()) {
                JsonNode urlNode = loadEventHandler.get("url");
                if (urlNode != null && urlNode.isTextual()) {
                    result.put("loadEventHandlerUrl", urlNode.asText());
                }
            }

            return result;
        } catch (Exception e) {
            return Map.of("error", "Failed to load template: " + e.getMessage());
        }
    }
}
package com.winning.ihs.agentrt.tools.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * a2ui_create 工具 — 在当前调用方自己 .agent/a2ui/ 下创建一个交互表单 JSON 文件。
 *
 * <p>写入 {@code a2ui/{id}.json}（单文件，非目录）并触发热加载。
 * 拒绝覆盖既有表单；更新走 agent_fs edit。仅普通 dgspace 智能体/分身可用。
 */
public class A2uiCreateTool extends CreateToolBase {

    public static volatile A2uiCreateTool INSTANCE;
    public static final String TOOL_ID = "a2ui_create";

    /** 用于落盘前统一格式化（缩进）+ 校验 JSON 合法性。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public A2uiCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new a2ui form file at your own .agent/a2ui/{id}.json and hot-reload. "
                + "You supply the full JSON content (surfaceId/catalogMeta/components). "
                + "Refuses if the form already exists; update with agent_fs edit. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "id": {"type": "string", "description": "Form file name (1–64 chars, no path separators). Writes a2ui/{id}.json."},
                    "json": {"type": "string", "description": "Full JSON content of the a2ui form."}
                  },
                  "required": ["id", "json"]
                }
                """);
    }

    @Tool(name = "a2ui_create", description = "Create a new a2ui form JSON in your own .agent/a2ui/ and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Form file name (writes a2ui/{id}.json)") String id,
            @ToolParam(description = "Full JSON content of the a2ui form") String json) {

        log.info("=== Tool call: a2ui_create === id={} caller={}", id, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        Map<String, Object> idErr = validateId(id);
        if (idErr != null) return idErr;
        if (json == null || json.isBlank()) {
            return fail("json 内容为空");
        }

        String relPath = "a2ui/" + id + ".json";
        try {
            Path file = scope.resolve(relPath);
            if (Files.exists(file)) {
                return fail("表单已存在: " + relPath + "（更新请用 agent_fs edit）");
            }
            // 解析 + 统一缩进格式化落盘，避免单行压缩；同时校验 JSON 合法性
            JsonNode node;
            try {
                node = MAPPER.readTree(json);
            } catch (Exception e) {
                return fail("json 非法: " + e.getMessage());
            }
            if (node == null || node.isMissingNode() || node.isNull()) {
                return fail("json 内容为空或非法");
            }
            String prettyJson = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node);
            writeText(file, prettyJson);
            reload();
            return ok(scope, relPath, file);
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("a2ui_create failed: id={} {}", id, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }
}

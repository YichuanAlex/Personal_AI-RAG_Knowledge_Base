package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * tool_create 工具 — 在当前调用方自己 .agent/tools/ 下创建一个自定义工具目录 + tool.yaml。
 *
 * <p>写入 {@code tools/{name}/tool.yaml} 并触发热加载。拒绝覆盖既有工具；更新走 agent_fs edit。
 * 仅普通 dgspace 智能体/分身可用。
 */
public class ToolCreateTool extends BundleAssetCreateToolBase {

    public static volatile ToolCreateTool INSTANCE;
    public static final String TOOL_ID = "tool_create";

    public ToolCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new custom tool at your own .agent/tools/{name}/tool.yaml and hot-reload. "
                + "You supply the full tool.yaml content. "
                + "Refuses if the tool already exists; update with agent_fs edit. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "name": {"type": "string", "description": "Tool dir name (1–64 chars). Writes tools/{name}/tool.yaml."},
                    "toolYaml": {"type": "string", "description": "Full tool.yaml content."}
                  },
                  "required": ["name", "toolYaml"]
                }
                """);
    }

    @Tool(name = "tool_create", description = "Create a new custom tool (tool.yaml) in your own .agent/tools/ and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Tool dir name (writes tools/{name}/tool.yaml)") String name,
            @ToolParam(description = "Full tool.yaml content") String toolYaml) {

        log.info("=== Tool call: tool_create === name={} caller={}", name, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        Map<String, Object> idErr = validateId(name);
        if (idErr != null) return idErr;
        if (toolYaml == null || toolYaml.isBlank()) {
            return fail("toolYaml 内容为空");
        }

        String relDir = "tools/" + name;
        try {
            Path dir = scope.resolve(relDir);
            if (Files.exists(dir)) {
                return fail("工具已存在: " + relDir + "（更新请用 agent_fs edit）");
            }
            Path file = dir.resolve("tool.yaml");
            writeText(file, toolYaml);
            reload();
            return ok(scope, scope.bundleRoot().relativize(file).toString(), file);
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("tool_create failed: name={} {}", name, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }
}

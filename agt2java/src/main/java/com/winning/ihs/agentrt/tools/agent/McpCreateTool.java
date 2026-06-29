package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.Map;

/**
 * mcp_create 工具 — 在当前调用方自己 .agent/mcp/mcp.yaml 聚合文件中追加一个 MCP 服务条目。
 *
 * <p>读现有 mcp.yaml → 在 {@code mcp:} 下追加新服务条目 → 写回 → 热加载。
 * 保留既有条目。仅普通 dgspace 智能体/分身可用。
 */
public class McpCreateTool extends CreateToolBase {

    public static volatile McpCreateTool INSTANCE;
    public static final String TOOL_ID = "mcp_create";

    public McpCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Append a new MCP service entry to your own .agent/mcp/mcp.yaml and hot-reload. "
                + "Inserts under `mcp:` preserving existing entries. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "name": {"type": "string", "description": "MCP service name (key under mcp:)."},
                    "type": {"type": "string", "description": "local | remote | builtin. builtin = AgentRT 内置 Java MCP，进程内直连，仅对 img/mail/tdx/tfs 等内置 id 生效。"},
                    "url": {"type": "string", "description": "remote 时必填（Streamable HTTP 端点）；builtin 时可选，仅作 UI 展示；local 时忽略。"},
                    "enabled": {"type": "boolean", "description": "Default true.", "required": false},
                    "environmentYaml": {"type": "string", "description": "Optional YAML fragment for environment block (indented lines).", "required": false},
                    "toolTimeoutMs": {"type": "integer", "description": "Per-call timeout ms. Default 60000.", "required": false},
                    "timeout": {"type": "integer", "description": "Connect/handshake timeout ms. Default 10000.", "required": false}
                  },
                  "required": ["name", "type"]
                }
                """);
    }

    @Tool(name = "mcp_create", description = "Append a new MCP service entry to your own .agent/mcp/mcp.yaml and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "MCP service name (key under mcp:)") String name,
            @ToolParam(description = "local | remote | builtin") String type,
            @ToolParam(description = "remote 必填（HTTP 端点）；builtin 可选（仅 UI 展示）；local 忽略", required = false) String url,
            @ToolParam(description = "Default true", required = false) Boolean enabled,
            @ToolParam(description = "Optional YAML fragment for environment block (indented lines)", required = false) String environmentYaml,
            @ToolParam(description = "Per-call timeout ms. Default 60000", required = false) Integer toolTimeoutMs,
            @ToolParam(description = "Connect/handshake timeout ms. Default 10000", required = false) Integer timeout) {

        log.info("=== Tool call: mcp_create === name={} type={} caller={}", name, type, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        if (isBlank(name) || isBlank(type)) {
            return fail("name/type 不能为空");
        }
        String t = type.trim();
        if ("remote".equals(t) && isBlank(url)) {
            return fail("remote 类型必须提供 url（Streamable HTTP 端点）");
        }
        if ("builtin".equals(t) && !BuiltinMcpIds.isBuiltin(name.trim())) {
            return fail("builtin 类型仅对内置 id 生效（img/mail/tdx/tfs），" + name + " 不是内置 MCP id");
        }
        Map<String, Object> idErr = validateId(name);
        if (idErr != null) return idErr;

        String entry = renderEntry(name.trim(), t, url,
                enabled == null || enabled, environmentYaml, toolTimeoutMs, timeout);

        String relPath = "mcp/mcp.yaml";
        try {
            Path file = scope.resolve(relPath);
            String existing = readText(file);
            String updated;
            if (existing == null || existing.isBlank()) {
                updated = "mcp:\n" + entry;
            } else if (containsLine(existing, "mcp:")) {
                // 在 mcp: 行后插入新条目（紧随其后，成为第一个条目）
                updated = insertAfterLine(existing, "mcp:", entry);
            } else {
                updated = existing + "\nmcp:\n" + entry;
            }
            writeText(file, updated);
            reload();
            Map<String, Object> out = ok(scope, relPath, file);
            out.put("entryName", name.trim());
            return out;
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("mcp_create failed: name={} {}", name, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }

    private static String renderEntry(String name, String type, String url, boolean enabled,
                                       String envYaml, Integer toolTimeoutMs, Integer timeout) {
        StringBuilder sb = new StringBuilder();
        sb.append("  ").append(name).append(":\n");
        sb.append("    type: ").append(type).append("\n");
        sb.append("    enabled: ").append(enabled).append("\n");
        if (!isBlank(url)) {
            sb.append("    url: ").append(url.trim()).append("\n");
        }
        if (!isBlank(envYaml)) {
            sb.append("    environment:\n");
            for (String line : envYaml.trim().split("\n")) {
                sb.append("      ").append(line).append("\n");
            }
        }
        sb.append("    toolTimeoutMs: ").append(toolTimeoutMs == null ? 60000 : toolTimeoutMs).append("\n");
        sb.append("    timeout: ").append(timeout == null ? 10000 : timeout).append("\n");
        return sb.toString();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}

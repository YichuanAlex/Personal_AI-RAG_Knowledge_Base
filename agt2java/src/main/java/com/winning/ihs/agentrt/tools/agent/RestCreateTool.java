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
 * rest_create 工具 — 在当前调用方自己 .agent/rest/ 下创建一个 REST 接口分区目录 + partition.yaml。
 *
 * <p>写入 {@code rest/{code}/partition.yaml} 并触发热加载。拒绝覆盖既有分区；更新走 agent_fs edit。
 * 仅普通 dgspace 智能体/分身可用。
 */
public class RestCreateTool extends BundleAssetCreateToolBase {

    public static volatile RestCreateTool INSTANCE;
    public static final String TOOL_ID = "rest_create";

    public RestCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new REST partition at your own .agent/rest/{code}/partition.yaml and hot-reload. "
                + "You supply the full partition.yaml content. "
                + "Refuses if the partition already exists; update with agent_fs edit. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "code": {"type": "string", "description": "Partition dir name (1–64 chars). Writes rest/{code}/partition.yaml."},
                    "partitionYaml": {"type": "string", "description": "Full partition.yaml content."}
                  },
                  "required": ["code", "partitionYaml"]
                }
                """);
    }

    @Tool(name = "rest_create", description = "Create a new REST partition (partition.yaml) in your own .agent/rest/ and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Partition dir name (writes rest/{code}/partition.yaml)") String code,
            @ToolParam(description = "Full partition.yaml content") String partitionYaml) {

        log.info("=== Tool call: rest_create === code={} caller={}", code, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        Map<String, Object> idErr = validateId(code);
        if (idErr != null) return idErr;
        if (partitionYaml == null || partitionYaml.isBlank()) {
            return fail("partitionYaml 内容为空");
        }

        String relDir = "rest/" + code;
        try {
            Path dir = scope.resolve(relDir);
            if (Files.exists(dir)) {
                return fail("分区已存在: " + relDir + "（更新请用 agent_fs edit）");
            }
            Path file = dir.resolve("partition.yaml");
            writeText(file, partitionYaml);
            reload();
            return ok(scope, scope.bundleRoot().relativize(file).toString(), file);
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("rest_create failed: code={} {}", code, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }
}

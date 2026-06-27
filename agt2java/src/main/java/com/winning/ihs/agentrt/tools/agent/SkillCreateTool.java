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
 * skill_create 工具 — 在当前调用方自己 .agent/skills/ 下创建一个技能（SKILL.md + 目录）。
 *
 * <p>生成 {@code skills/{id}/SKILL.md}（YAML frontmatter + body）并触发热加载。
 * 拒绝覆盖既有技能（目录已存在）；更新走 agent_fs edit。仅普通 dgspace 智能体/分身可用。
 */
public class SkillCreateTool extends BundleAssetCreateToolBase {

    public static volatile SkillCreateTool INSTANCE;
    public static final String TOOL_ID = "skill_create";

    public SkillCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new skill inside your own .agent/skills/{id}/SKILL.md and hot-reload. "
                + "Generates YAML frontmatter (name/description) + markdown body, ready to use. "
                + "Refuses if the skill already exists; update with agent_fs edit. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "id": {"type": "string", "description": "Skill dir name (1–64 chars, no path separators)."},
                    "name": {"type": "string", "description": "Skill display name (frontmatter `name`). Defaults to id."},
                    "description": {"type": "string", "description": "One-line description for frontmatter."},
                    "body": {"type": "string", "description": "Markdown body after frontmatter."}
                  },
                  "required": ["id", "description"]
                }
                """);
    }

    @Tool(name = "skill_create", description = "Create a new skill (SKILL.md) in your own .agent/skills/ and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Skill dir name (1–64 chars)") String id,
            @ToolParam(description = "Display name for the H1 title (defaults to id)", required = false) String name,
            @ToolParam(description = "One-line description") String description,
            @ToolParam(description = "Markdown body", required = false) String body) {

        log.info("=== Tool call: skill_create === id={} caller={}", id, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        Map<String, Object> idErr = validateId(id);
        if (idErr != null) return idErr;

        String relDir = "skills/" + id;
        try {
            Path dir = scope.resolve(relDir);
            if (Files.exists(dir)) {
                return fail("技能已存在: " + relDir + "（更新请用 agent_fs edit）");
            }
            // frontmatter `name` 必须等于目录名(id)，否则 SkillFileParser 校验失败；
            // 用户传的 name 仅作为正文 H1 显示标题。
            String displayName = (name == null || name.isBlank()) ? id : name.trim();
            String md = renderSkillMd(id, displayName, description == null ? "" : description.trim(), body);
            Path file = dir.resolve("SKILL.md");
            writeText(file, md);
            reload();
            return ok(scope, scope.bundleRoot().relativize(file).toString(), file);
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("skill_create failed: id={} {}", id, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }

    static String renderSkillMd(String id, String displayName, String description, String body) {
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("name: ").append(escYaml(id)).append("\n");
        sb.append("description: ").append(escYaml(description)).append("\n");
        sb.append("---\n\n");
        sb.append("# ").append(displayName).append("\n\n");
        if (body != null && !body.isBlank()) {
            sb.append(body.trim());
            if (!body.trim().endsWith("\n")) {
                sb.append("\n");
            }
        } else {
            sb.append("<!-- 在这里编写技能正文：何时使用、步骤、约束 -->\n");
        }
        return sb.toString();
    }
}

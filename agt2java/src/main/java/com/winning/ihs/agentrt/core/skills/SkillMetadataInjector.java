package com.winning.ihs.agentrt.core.skills;

import java.util.List;
import java.util.Set;

/**
 * 技能元数据注入器 — 生成 model_hint/mcp_dependency/skill_dependency XML 片段。
 * 用于 SkillTool.execute() 在 skill_content 内注入元数据声明，供 LLM 自行判断依赖可用性。
 *
 * 策略 C：requires_mcp/requires_skill 是可选增强提示，不是入口门槛。
 * 声明后 LLM 在调用 SkillTool 时可获得 MCP/技能可用性状态（available/missing），
 * 但不阻塞执行。
 */
public final class SkillMetadataInjector {

    private SkillMetadataInjector() {}

    /** 生成模型推荐提示 XML — 仅当 model 有值时输出 */
    public static String modelHint(SkillMetadata meta) {
        if (meta.getModel() == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("<model_hint>\n");
        sb.append("  <recommended>").append(meta.getModel()).append("</recommended>\n");
        if (meta.getModelFallback() != null) {
            sb.append("  <fallback>").append(meta.getModelFallback()).append("</fallback>\n");
        }
        if (!meta.getModelCapability().isEmpty()) {
            sb.append("  <capabilities>");
            for (String cap : meta.getModelCapability()) {
                sb.append(cap).append(", ");
            }
            // 移除末尾 ", "
            if (sb.length() > 0 && sb.charAt(sb.length() - 2) == ',') {
                sb.setLength(sb.length() - 2);
            }
            sb.append("</capabilities>\n");
        }
        sb.append("</model_hint>\n");
        return sb.toString();
    }

    /** 生成 MCP 依赖声明 XML — 对比 connectedMcpNames 标注 available/missing 状态 */
    public static String mcpDeclaration(SkillMetadata meta, Set<String> connectedMcpNames) {
        if (meta.getRequiresMcp().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("<mcp_dependency>\n");
        for (String mcp : meta.getRequiresMcp()) {
            String status = connectedMcpNames.contains(mcp) ? "available" : "missing";
            sb.append("  <service name=\"").append(mcp)
                    .append("\" status=\"").append(status).append("\" />\n");
        }
        sb.append("</mcp_dependency>\n");
        return sb.toString();
    }

    /** 生成技能依赖声明 XML — 对比 availableSkillNames 标注 available/missing 状态 */
    public static String skillDeclaration(SkillMetadata meta, Set<String> availableSkillNames) {
        if (meta.getRequiresSkill().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("<skill_dependency>\n");
        for (String skill : meta.getRequiresSkill()) {
            String status = availableSkillNames.contains(skill) ? "available" : "missing";
            sb.append("  <skill name=\"").append(skill)
                    .append("\" status=\"").append(status).append("\" />\n");
        }
        sb.append("</skill_dependency>\n");
        return sb.toString();
    }

    /** 组合全部元数据声明 — modelHint + mcpDeclaration + skillDeclaration */
    public static String metadataSummary(SkillInfo info, Set<String> connectedMcpNames,
                                          Set<String> availableSkillNames) {
        StringBuilder sb = new StringBuilder();
        String modelHint = modelHint(info.getMetadata());
        String mcpDecl = mcpDeclaration(info.getMetadata(), connectedMcpNames);
        String skillDecl = skillDeclaration(info.getMetadata(), availableSkillNames);

        if (modelHint.isEmpty() && mcpDecl.isEmpty() && skillDecl.isEmpty()) return "";

        sb.append("<skill_metadata>\n");
        sb.append(modelHint);
        sb.append(mcpDecl);
        sb.append(skillDecl);
        sb.append("</skill_metadata>\n");
        return sb.toString();
    }

    /** 从 DependencyCheckResult 生成完整元数据 XML — SkillTool 调用级注入 */
    public static String fromCheckResult(DependencyCheckResult result) {
        String mh = result.getModelHint();
        String mcpDecl = mcpDeclarationFromStatuses(result.getMcpStatuses());
        String skillDecl = skillDeclarationFromStatuses(result.getSkillStatuses());

        if ((mh == null || mh.isEmpty()) && mcpDecl.isEmpty() && skillDecl.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("<skill_metadata>\n");
        if (mh != null && !mh.isEmpty()) sb.append(mh);
        sb.append(mcpDecl);
        sb.append(skillDecl);
        sb.append("</skill_metadata>\n");
        return sb.toString();
    }

    /** 从 DependencyStatus 列表生成 MCP 依赖声明 XML */
    static String mcpDeclarationFromStatuses(List<DependencyStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("<mcp_dependency>\n");
        for (DependencyStatus ds : statuses) {
            sb.append("  <service name=\"").append(ds.getName())
                    .append("\" status=\"").append(ds.getStatus()).append("\" />\n");
        }
        sb.append("</mcp_dependency>\n");
        return sb.toString();
    }

    /** 从 DependencyStatus 列表生成技能依赖声明 XML（含 description） */
    static String skillDeclarationFromStatuses(List<DependencyStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("<skill_dependency>\n");
        for (DependencyStatus ds : statuses) {
            sb.append("  <skill name=\"").append(ds.getName())
                    .append("\" status=\"").append(ds.getStatus());
            if (ds.getDescription() != null) {
                sb.append("\" description=\"").append(esc(ds.getDescription()));
            }
            sb.append("\" />\n");
        }
        sb.append("</skill_dependency>\n");
        return sb.toString();
    }

    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
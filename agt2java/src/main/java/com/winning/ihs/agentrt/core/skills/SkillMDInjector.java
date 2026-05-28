package com.winning.ihs.agentrt.core.skills;

import java.util.List;
import java.util.Set;

/**
 * 技能元数据注入器 — 生成 model_hint / mcp_dependency / skill_dependency XML 片段。
 * <p>
 * 用于 SkillTool.execute() 在 skill_content 内注入元数据声明，供 LLM 自行判断依赖可用性。
 * <p>
 * <b>策略 C（可选增强提示）：</b>
 * requires_mcp / requires_skill 声明不做入口门槛（不阻塞 SkillTool 执行），
 * 仅作为 XML 状态标注（available/missing）注入到输出中，由 LLM 自行决定后续行为。
 * <p>
 * 提供两套 API：
 * <ul>
 *   <li><b>直接 API</b>（接收 SkillMetadata + 名称集合）：
 *       {@link #modelHint}、{@link #mcpDeclaration}、{@link #skillDeclaration}、{@link #metadataSummary}</li>
 *   <li><b>聚合 API</b>（接收 DependCheckResult）：
 *       {@link #fromCheckResult}、{@link #mcpDeclarationFromStatuses}、{@link #skillDeclarationFromStatuses}</li>
 * </ul>
 * <p>
 * 所有方法均为 static，类不可实例化（private 构造 + final）。
 */
public final class SkillMDInjector {

    /** 私有构造 — 工具类禁止实例化 */
    private SkillMDInjector() {}

    /**
     * 生成模型推荐提示 XML — 仅当 meta.model 有值时输出。
     * <p>
     * 输出格式：
     * <pre>
     * &lt;model_hint&gt;
     *   &lt;recommended&gt;claude-sonnet&lt;/recommended&gt;
     *   &lt;fallback&gt;claude-haiku&lt;/fallback&gt;
     *   &lt;capabilities&gt;code, vision&lt;/capabilities&gt;
     * &lt;/model_hint&gt;
     * </pre>
     * 仅输出非空字段：model 为 null 时返回空字符串，modelFallback/modelCapability 为空时跳过。
     *
     * @param meta 技能元数据
     * @return model_hint XML 片段；model 为 null 时返回空字符串
     */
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
            // 移除末尾多余的 ", "（capabilities 列表拼接后末尾会有多余逗号）
            if (sb.length() > 0 && sb.charAt(sb.length() - 2) == ',') {
                sb.setLength(sb.length() - 2);
            }
            sb.append("</capabilities>\n");
        }
        sb.append("</model_hint>\n");
        return sb.toString();
    }

    /**
     * 生成 MCP 依赖声明 XML — 对比已连接的 MCP 服务名称集合标注 available/missing 状态。
     * <p>
     * 输出格式：
     * <pre>
     * &lt;mcp_dependency&gt;
     *   &lt;service name="chrome-devtools" status="available" /&gt;
     *   &lt;service name="filesystem" status="missing" /&gt;
     * &lt;/mcp_dependency&gt;
     * </pre>
     *
     * @param meta              技能元数据（读取 requiresMcp 列表）
     * @param connectedMcpNames 当前已连接的 MCP 服务名称集合
     * @return mcp_dependency XML 片段；无 MCP 依赖时返回空字符串
     */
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

    /**
     * 生成技能依赖声明 XML — 对比可用技能名称集合标注 available/missing 状态。
     * <p>
     * 输出格式：
     * <pre>
     * &lt;skill_dependency&gt;
     *   &lt;skill name="base-tool" status="available" /&gt;
     *   &lt;skill name="missing-skill" status="missing" /&gt;
     * &lt;/skill_dependency&gt;
     * </pre>
     *
     * @param meta                技能元数据（读取 requiresSkill 列表）
     * @param availableSkillNames 当前已加载的技能名称集合
     * @return skill_dependency XML 片段；无技能依赖时返回空字符串
     */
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

    /**
     * 组合全部元数据声明 — 将 modelHint + mcpDeclaration + skillDeclaration 包装在
     * {@code <skill_metadata>} 根标签内。
     * <p>
     * 三者均为空时返回空字符串（不输出空壳标签）。
     *
     * @param info                技能信息（读取 metadata）
     * @param connectedMcpNames   当前已连接的 MCP 服务名称集合
     * @param availableSkillNames 当前已加载的技能名称集合
     * @return 完整 skill_metadata XML 片段；无元数据时返回空字符串
     */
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

    /**
     * 从 DependCheckResult 生成完整元数据 XML — SkillTool 调用级注入的首选入口。
     * <p>
     * 与 {@link #metadataSummary} 的区别：此方法接收已计算好的 {@link DependCheckResult}
     * （由 {@link DependSkillChecker#checkAll} 生成），内部包含 DependencyStatus 列表，
     * 可输出更丰富的信息（如技能依赖的 description）。
     *
     * @param result 依赖检查结果（含 mcpStatuses/skillStatuses/modelHint）
     * @return 完整 skill_metadata XML 片段；无元数据时返回空字符串
     */
    public static String fromCheckResult(DependCheckResult result) {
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

    /**
     * 从 DependencyStatus 列表生成 MCP 依赖声明 XML — 内部方法，被 {@link #fromCheckResult} 调用。
     * 直接读取 status 字段（available/missing），不再做集合比对。
     *
     * @param statuses MCP 依赖状态列表（由 DependSkillChecker.checkMcpDependencies 生成）
     * @return mcp_dependency XML 片段；列表为 null 或空时返回空字符串
     */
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

    /**
     * 从 DependencyStatus 列表生成技能依赖声明 XML — 含 description 属性（available 时有值）。
     * <p>
     * 输出格式（available 时含 description，missing 时不含）：
     * <pre>
     * &lt;skill_dependency&gt;
     *   &lt;skill name="base-tool" status="available" description="基础工具技能" /&gt;
     *   &lt;skill name="missing-skill" status="missing" /&gt;
     * &lt;/skill_dependency&gt;
     * </pre>
     *
     * @param statuses 技能依赖状态列表（由 DependSkillChecker.checkSkillDependencies 生成）
     * @return skill_dependency XML 片段；列表为 null 或空时返回空字符串
     */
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

    /**
     * XML 特殊字符转义 — 防止技能描述中的特殊字符破坏 XML 结构。
     * 转义 &、<、>、" 四个字符。
     */
    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
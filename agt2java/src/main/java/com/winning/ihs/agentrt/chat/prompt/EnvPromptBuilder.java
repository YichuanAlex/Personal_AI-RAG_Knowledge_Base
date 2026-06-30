package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Path;
import java.util.Date;

/** 运行时环境与数字空间 — 独立顶层段（{@code <env>} + {@code <dgspace>}）。 */
final class EnvPromptBuilder extends AbsSysPromptBuilder {

    static final EnvPromptBuilder INSTANCE = new EnvPromptBuilder();
    static final EnvBlockBuilder BLOCK = new EnvBlockBuilder();

    private EnvPromptBuilder() {
        super("env");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return joinSegments(SysPromptRegistry.ENV, ctx);
    }

    static String buildEnvBlock(String modelId) {
        return BLOCK.buildOrEmpty(new SysPromptContext(null, modelId, null, null));
    }

    /** {@code <env>} 块 — 与 {@link DgSpacePromptBuilder} 合并为同一顶层段。 */
    static final class EnvBlockBuilder extends AbsSysPromptBuilder {

        static final EnvBlockBuilder INSTANCE = new EnvBlockBuilder();

        private EnvBlockBuilder() {
            super("env-block");
        }

        @Override
        public String build(SysPromptContext ctx) {
            String modelId = ctx.modelId() != null ? ctx.modelId() : "unknown";
            String workspace = resolveWorkspace();
            String materials = resolveMaterialsWorkspace();
            StringBuilder sb = new StringBuilder("\n\n<env>\n");
            sb.append("  model: ").append(modelId).append("\n");
            // 工作空间 — 会话产物目录，默认写这里
            if (workspace != null) {
                sb.append("  workspace: ").append(workspace)
                        .append("  # 工作空间，会话产物，默认写这里\n");
            }
            // 物料空间 — 数字空间资源（智能体/分身对应的数字空间），默认只读；与工作空间不同时列出
            if (materials != null && !materials.equals(workspace)) {
                sb.append("  materials: ").append(materials)
                        .append("  # 物料空间，数字空间资源，默认只读\n");
            }
            sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
            sb.append("  date: ").append(new Date()).append("\n");
            // 路径访问规则 — 硬约束，模型必须严格遵守
            sb.append("  <rules>\n");
            sb.append("  1. 只能在 workspace");
            if (materials != null && !materials.equals(workspace)) {
                sb.append(" 和 materials");
            }
            sb.append(" 内读写文件，其余路径一律不可访问。\n");
            if (workspace != null) {
                sb.append("  2. 严禁访问 workspace 的父目录及任何上级目录。例如 workspace 是 ")
                        .append(workspace).append("，则 ");
                // 列出禁止的上级路径示例
                Path ws = Path.of(workspace).toAbsolutePath().normalize();
                Path parent = ws.getParent();
                if (parent != null) {
                    sb.append(parent).append("、").append(parent.getParent() != null ? parent.getParent() : "其上级")
                            .append(" 等所有上级路径均禁止 list/glob/read/bash 访问。\n");
                }
            } else {
                sb.append("  2. 严禁访问 workspace 的父目录及任何上级目录。\n");
            }
            sb.append("  3. 在 workspace");
            if (materials != null && !materials.equals(workspace)) {
                sb.append("/materials");
            }
            sb.append(" 内找不到目标文件时，直接回复用户「该文件不存在」，不得向外、向父目录或任意其他目录搜索。\n");
            sb.append("  4. bash 工具的 workdir 以及命令中的所有路径参数，都必须落在 workspace");
            if (materials != null && !materials.equals(workspace)) {
                sb.append(" 或 materials");
            }
            sb.append(" 内。\n");
            sb.append("  5. 违反上述规则会被安全机制拦截并返回错误，浪费回合，请严格遵守。\n");
            sb.append("  </rules>\n");
            sb.append("</env>");
            return sb.toString();
        }
    }

    /**
     * 注入给模型的工作空间（用户产物目录）— 前端会话目录优先，
     * 其次数字空间物料根，最后进程启动目录。
     */
    private static String resolveWorkspace() {
        String sessionDir = RequestCtx.sessionDirectory();
        if (sessionDir != null && !sessionDir.isBlank()) {
            return sessionDir;
        }
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        if (ref != null && ref.materialsRoot() != null) {
            return ref.materialsRoot().toString();
        }
        return Instance.directory();
    }

    /**
     * 物料空间（数字空间资源根）— 仅绑定智能体/分身时注入（agents/{id}/ 或 doppel/{id}/）。
     * <p>native agent（如 build）没有自己的数字空间，不注入 materials 字段，
     * 避免把全局 dgspace repoRoot 暴露给模型导致其探索 wspace/ 等无关子目录。
     */
    private static String resolveMaterialsWorkspace() {
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        return ref != null && ref.materialsRoot() != null ? ref.materialsRoot().toString() : null;
    }
}

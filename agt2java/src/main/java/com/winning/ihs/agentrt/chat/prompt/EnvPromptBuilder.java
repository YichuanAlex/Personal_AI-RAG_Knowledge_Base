package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.core.project.Instance;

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
            String cwd = resolveCwd();
            String materialsWorkspace = resolveMaterialsWorkspace();
            StringBuilder sb = new StringBuilder("\n\n<env>\n");
            sb.append("  model: ").append(modelId).append("\n");
            sb.append("  cwd: ").append(cwd).append("\n");
            // 绑定了数字空间智能体且物料工作空间与前端工作空间不同时，单独列出物料工作空间
            if (materialsWorkspace != null && !materialsWorkspace.equals(cwd)) {
                sb.append("  materials_workspace: ").append(materialsWorkspace).append("\n");
            }
            sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
            sb.append("  date: ").append(new Date()).append("\n");
            sb.append("</env>");
            return sb.toString();
        }
    }

    /**
     * 注入给模型的 cwd（工作空间根）— 前端会话目录（用户工作空间）优先，
     * 其次数字空间物料根，最后进程启动目录。
     * <p>绑定数字空间智能体时，物料根会覆盖 InstanceContext；前端目录由 RequestCtx 保留。
     */
    private static String resolveCwd() {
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

    /** 数字空间物料工作空间（绑定了智能体时存在）；与 cwd 不同时由 env 块单独列出。 */
    private static String resolveMaterialsWorkspace() {
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        return ref != null && ref.materialsRoot() != null ? ref.materialsRoot().toString() : null;
    }
}

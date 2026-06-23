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
            StringBuilder sb = new StringBuilder("\n\n<env>\n");
            sb.append("  model: ").append(modelId).append("\n");
            sb.append("  cwd: ").append(resolveCwd()).append("\n");
            sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
            sb.append("  date: ").append(new Date()).append("\n");
            sb.append("</env>");
            return sb.toString();
        }
    }

    /**
     * 解析注入给模型的 cwd（工作空间根）。
     * 绑定了数字空间时与 {@link WorkspaceRef#materialsRoot()} 对齐，与 fs 工具护栏一致，
     * 避免模型把进程启动目录（user.dir）当作工作根而触发 "Path outside digital space"。
     */
    private static String resolveCwd() {
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        if (ref != null && ref.materialsRoot() != null) {
            return ref.materialsRoot().toString();
        }
        return Instance.directory();
    }
}

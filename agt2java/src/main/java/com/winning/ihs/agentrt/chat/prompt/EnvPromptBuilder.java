package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef;
import com.winning.ihs.agentrt.core.project.Instance;

import java.util.Date;

/** 运行时环境块 {@code <env>}。 */
final class EnvPromptBuilder extends AbsSysPromptBuilder {

    static final EnvPromptBuilder INSTANCE = new EnvPromptBuilder();

    private EnvPromptBuilder() {
        super("env");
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

    static String buildEnvBlock(String modelId) {
        return INSTANCE.buildOrEmpty(new SysPromptContext(null, modelId, null, null));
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

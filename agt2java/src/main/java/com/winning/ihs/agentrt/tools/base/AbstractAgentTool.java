package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.tool.ToolCallback;

import java.util.function.Predicate;

/**
 * AgentRT 工具统一基类。
 *
 * <ul>
 *   <li>内置工具：子类实现 {@link #info()} 并提供 {@code @Tool} 方法</li>
 *   <li>动态工具：{@link #bind(ToolInfo, ToolCallback)} 绑定已有 ToolCallback</li>
 * </ul>
 */
public abstract class AbstractAgentTool implements AgentTool {

    @Override
    public String id() {
        return info().getId();
    }

    /** 按当前语言返回 LLM 可见的详细提示词 */
    public String localizedPrompt() {
        return info().resolvePrompt(AgentRTProp.INSTANCE.getLanguage());
    }

    @Override
    public ToolCallback toCallback() {
        return AgentToolSupport.wrapAnnotated(this, info());
    }

    /** 绑定已有 ToolCallback — MCP/CLI/REST catalog 等运行时发现的工具 */
    public static AbstractAgentTool bind(ToolInfo info, ToolCallback callback) {
        return bind(info, callback, BatchEligibility.ALLOW, scope -> true);
    }

    public static AbstractAgentTool bind(
            ToolInfo info,
            ToolCallback callback,
            BatchEligibility batchEligibility) {
        return bind(info, callback, batchEligibility, scope -> true);
    }

    public static AbstractAgentTool bind(
            ToolInfo info,
            ToolCallback callback,
            BatchEligibility batchEligibility,
            Predicate<ToolScope> registered) {
        return new BoundTool(info, callback, batchEligibility, registered);
    }

    /** 从 ToolCallback 元数据构建并绑定 */
    public static AbstractAgentTool bind(ToolCallback callback) {
        return bind(callback, BatchEligibility.ALLOW);
    }

    public static AbstractAgentTool bind(ToolCallback callback, BatchEligibility batchEligibility) {
        var def = callback.getToolDefinition();
        ToolInfo info = ToolInfo.builder()
                .id(def.name())
                .description(def.description())
                .parameters(def.inputSchema())
                .build();
        return bind(info, callback, batchEligibility, scope -> true);
    }

    /** 从双语 prompt 常量构建 ToolInfo（无独立 define() 时使用） */
    protected ToolInfo infoFromPrompts(String shortDescription, String promptEn, String promptZh) {
        return AgentToolSupport.fromAnnotated(this, shortDescription, promptEn, promptZh);
    }

    /** 静态 {@code prompt()} 的兼容实现 — 子类 {@code @Deprecated public static String prompt()} 应委托此方法 */
    protected static String legacyPrompt(String promptEn, String promptZh) {
        return resolvePrompt(promptEn, promptZh);
    }

    protected static String resolvePrompt(String promptEn, String promptZh) {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? promptZh : promptEn;
    }

    /** 绑定外部 ToolCallback 的内部实现 */
    private static final class BoundTool extends AbstractAgentTool {

        private final ToolInfo info;
        private final ToolCallback callback;
        private final BatchEligibility batchEligibility;
        private final Predicate<ToolScope> registered;

        private BoundTool(
                ToolInfo info,
                ToolCallback callback,
                BatchEligibility batchEligibility,
                Predicate<ToolScope> registered) {
            this.info = info;
            this.callback = callback;
            this.batchEligibility = batchEligibility;
            this.registered = registered != null ? registered : scope -> true;
        }

        @Override
        public ToolInfo info() {
            return info;
        }

        @Override
        public boolean isRegistered(ToolScope scope) {
            return registered.test(scope);
        }

        @Override
        public BatchEligibility batchEligibility() {
            return batchEligibility;
        }

        @Override
        public ToolCallback toCallback() {
            return AgentToolSupport.wrapCallback(callback, info);
        }

        ToolCallback delegate() {
            return callback;
        }
    }
}

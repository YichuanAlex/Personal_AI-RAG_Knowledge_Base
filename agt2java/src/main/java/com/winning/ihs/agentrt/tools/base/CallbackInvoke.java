package com.winning.ihs.agentrt.tools.base;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.lang.Nullable;

/**
    * ToolCallback wrapper that replaces the original tool description with a localized
    * detailed prompt (PROMPT_EN / PROMPT_ZH). The delegate handles actual tool execution
    * The LLM sees the rich prompt text via getToolDefinition().description()
    * while call() delegates to the original MethodToolCallback
 */
/**
    * ToolCallback 包装器 — 用本地化详细提示词（PROMPT_EN / PROMPT_ZH）替换原始工具描述
    * 原始委托（delegate）处理实际工具执行，LLM 通过 getToolDefinition().description() 看到丰富提示文本
 */
public class CallbackInvoke implements ToolCallback {

    private final ToolCallback delegate; // 原始 ToolCallback 委托
    private final ToolDefinition overriddenDefinition; // 覆写后的工具定义

    public CallbackInvoke(ToolCallback delegate, String description) {
        this.delegate = delegate;
        ToolDefinition orig = delegate.getToolDefinition();
        this.overriddenDefinition = ToolDefinition.builder()
                .name(orig.name())
                .description(description)
                .inputSchema(orig.inputSchema())
                .build();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return overriddenDefinition;
    }

    @Override
    public String call(String toolInput) {
        return delegate.call(toolInput);
    }

    @Override
    public String call(String toolInput, @Nullable org.springframework.ai.chat.model.ToolContext toolContext) {
        return delegate.call(toolInput, toolContext);
    }
}
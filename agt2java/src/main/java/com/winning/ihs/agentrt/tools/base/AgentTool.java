package com.winning.ihs.agentrt.tools.base;

import org.springframework.ai.tool.ToolCallback;

/**
 * AgentRT 工具统一契约 — 实现类统一为 {@link AbstractAgentTool}。
 * 执行由 {@link #toCallback()} 适配到 Spring AI；元数据与策略在本接口声明。
 */
public interface AgentTool {

    /** 与 @Tool(name=...) 一致，全局唯一 */
    String id();

    /** 完整定义：description、JSON Schema、双语 prompt */
    ToolInfo info();

    /** 注册前是否应对当前环境暴露 */
    default boolean isRegistered(ToolScope scope) {
        return true;
    }

    /** batch 并发策略 */
    default BatchEligibility batchEligibility() {
        return BatchEligibility.ALLOW;
    }

    /** 转为 Spring AI ToolCallback */
    ToolCallback toCallback();
}

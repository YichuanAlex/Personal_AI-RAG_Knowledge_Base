package com.winning.ihs.agentrt.tools.base;

/** 工具注册/过滤时的运行时作用域 */
public record ToolScope(
        String modelId,
        String agentName,
        String sessionId,
        boolean planMode
) {
    public static ToolScope global() {
        return new ToolScope(null, null, null, false);
    }
}

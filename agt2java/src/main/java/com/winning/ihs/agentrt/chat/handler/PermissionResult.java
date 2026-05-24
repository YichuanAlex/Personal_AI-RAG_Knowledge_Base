package com.winning.ihs.agentrt.chat.handler;

import java.util.Map;

/** 权限检查结果 — 包含类型、消息、工具名、输入和时间戳 */
public class PermissionResult {
    public final PermissionResultType type;
    public final String message;
    public final String toolName;
    public final Map<String, Object> input;
    public final Long startTime;

    public PermissionResult(PermissionResultType type, String message, String toolName,
                            Map<String, Object> input, Long startTime) {
        this.type = type;
        this.message = message;
        this.toolName = toolName;
        this.input = input;
        this.startTime = startTime;
    }
}

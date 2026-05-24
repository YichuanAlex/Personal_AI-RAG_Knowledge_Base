package com.winning.ihs.agentrt.core.permiss;

import java.util.List;

/**
 * 权限 Schema 常量 — 对应 TS 端 permiss/PermissSchemas.ts。
 *
 * Rule、Ruleset、Request、ToolRef 和错误类型现在是独立顶级类。
 * - {@link Rule}
 * - {@link Ruleset}
 * - {@link PermissionRequest}
 * - {@link ToolRef}
 * - {@link PermissionRejectedError} / {@link PermissionCorrectedError} / {@link PermissionDeniedError}
 */
public class PermissSchemas {

    /** 权限域名称 — 对应 TS 端 PermissSchemas */
    public static final List<String> DOMAINS = List.of("bash", "ext_dir", "skills", "tools", "mcp", "a2ui");

    /**
     * 回复动作类型 — 对应 TS 端 PermissionSchemas.Reply。
     */
    public enum Reply {
        ONCE,    // 仅允许本次
        ALWAYS,  // 允许并添加到持久规则
        REJECT   // 拒绝权限请求
    }
}
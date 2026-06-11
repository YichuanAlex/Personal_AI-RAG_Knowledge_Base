package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.Set;

/** memory_* 工具共享逻辑 — 与 {@link com.winning.ihs.agentrt.tools.job.JobToolSupport} 对齐。 */
public final class MemoryToolSupport {

    public static final Set<String> TOOL_NAMES = Set.of(
            "memory_get",
            "memory_append",
            "memory_write",
            "memory_search",
            "memory_list",
            "memory_delete",
            "memory_validate");

    /** 单元测试可强制视为已启用/禁用。 */
    private static volatile Boolean forceEnabled;

    private MemoryToolSupport() {}

    public static void setForceEnabled(Boolean enabled) {
        forceEnabled = enabled;
    }

    /** 与 TS config.memory?.enabled !== false 一致：仅显式 false 时关闭。 */
    public static boolean isEnabled() {
        if (forceEnabled != null) {
            return forceEnabled;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        return props.getMemory() == null || props.getMemory().isEnabled();
    }

    public static boolean isMemoryTool(String toolName) {
        return toolName != null && TOOL_NAMES.contains(toolName);
    }
}

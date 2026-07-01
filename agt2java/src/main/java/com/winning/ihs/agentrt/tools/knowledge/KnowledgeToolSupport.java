package com.winning.ihs.agentrt.tools.knowledge;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

/**
 * knowledge_search 工具开关检查 —— 与 MemoryToolSupport 对齐。
 * 仅当 agentrt.rag.enabled=true 时激活。
 */
public final class KnowledgeToolSupport {

    public static final String TOOL_NAME = "knowledge_search";

    /** 单元测试可强制视为已启用/禁用。 */
    private static volatile Boolean forceEnabled;

    private KnowledgeToolSupport() {}

    public static void setForceEnabled(Boolean enabled) {
        forceEnabled = enabled;
    }

    /** agentrt.rag.enabled 不为 false 时激活。 */
    public static boolean isEnabled() {
        if (forceEnabled != null) {
            return forceEnabled;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        return props.getRag() == null || props.getRag().isEnabled();
    }
}

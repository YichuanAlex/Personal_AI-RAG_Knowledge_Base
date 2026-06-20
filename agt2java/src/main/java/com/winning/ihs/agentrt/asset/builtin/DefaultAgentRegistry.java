package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.agent.Agent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 内置智能体注册表 — dgspace 保留名冲突时不被覆盖。
 */
public final class DefaultAgentRegistry {

    /** dgspace agents 仓出现同名时忽略、不注册。 */
    public static final Set<String> RESERVED_NAMES = Set.of(
            "build", "plan", "ask", "explore", "general",
            "summary", "compaction", "title");

    private DefaultAgentRegistry() {}

    public static Map<String, Agent> buildDefaults() {
        return new LinkedHashMap<>(AgentDefaults.buildMap());
    }

    public static boolean isReservedName(String name) {
        return name != null && !name.isBlank() && RESERVED_NAMES.contains(name.trim());
    }

    public static Set<String> reservedNames() {
        return Collections.unmodifiableSet(RESERVED_NAMES);
    }
}

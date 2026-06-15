package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.agents.AgentInfo;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** tool_search 结果缓存 — TTL 对齐 mcp_search 工具列表缓存策略 */
final class ToolSearchCache {

    private record Entry(String payload, long expiresAt) {
        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();

    private ToolSearchCache() {}

    static String get(String key) {
        Entry entry = CACHE.get(key);
        if (entry == null || entry.expired()) {
            if (entry != null) {
                CACHE.remove(key, entry);
            }
            return null;
        }
        return entry.payload();
    }

    static void put(String key, String payload, long ttlMs) {
        if (key == null || key.isBlank() || payload == null || ttlMs <= 0) {
            return;
        }
        CACHE.put(key, new Entry(payload, System.currentTimeMillis() + ttlMs));
    }

    static void clear() {
        CACHE.clear();
    }

    static String buildKey(String query, String family, String scope, int topK, AgentInfo agent) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String f = family == null || family.isBlank() ? "*" : family.trim().toLowerCase(Locale.ROOT);
        String s = scope == null || scope.isBlank() ? "" : scope.trim().toLowerCase(Locale.ROOT);
        String agentName = agent != null && agent.getName() != null ? agent.getName().trim().toLowerCase(Locale.ROOT) : "";
        return q + "|" + f + "|" + s + "|" + topK + "|" + agentName;
    }
}

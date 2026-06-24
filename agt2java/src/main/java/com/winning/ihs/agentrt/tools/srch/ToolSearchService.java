package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import com.winning.ihs.agentrt.rest.loader.RestSearchIntent;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 跨 REST / MCP / CLI 的统一工具搜索编排 */
public final class ToolSearchService {

    private static final List<ToolFamilySearcher> SEARCHERS = List.of(
            new RestFamilySearcher(),
            new McpFamilySearcher(),
            new CliFamilySearcher());

    private ToolSearchService() {}

    public static String search(String query, String familyFilter, String scope, Integer topK, AgentInfo agent) {
        if (query == null || query.isBlank()) {
            return "Error: 'query' parameter is required.";
        }

        ToolDiscoveryConfig cfg = AgentRTProp.INSTANCE.getDiscovery();
        int limit = resolveTopK(topK, cfg);
        AgentInfo resolved = agent != null ? agent : resolveCurrentAgent();

        if (cfg != null && cfg.isCacheEnabled() && cfg.getCacheTtlMs() > 0) {
            String cacheKey = ToolSearchCache.buildKey(query, familyFilter, scope, limit, resolved);
            String cached = ToolSearchCache.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            String fresh = searchInternal(query, familyFilter, scope, limit, resolved, cfg);
            ToolSearchCache.put(cacheKey, fresh, cfg.getCacheTtlMs());
            return fresh;
        }
        return searchInternal(query, familyFilter, scope, limit, resolved, cfg);
    }

    /** 测试辅助 — 清空 tool_search 结果缓存 */
    public static void clearCacheForTest() {
        ToolSearchCache.clear();
    }

    private static String searchInternal(
            String query,
            String familyFilter,
            String scope,
            int limit,
            AgentInfo resolved,
            ToolDiscoveryConfig cfg) {
        ToolFamily family = ToolFamily.parse(familyFilter);
        if (family == null && RestSearchIntent.detectExplicitRest(query)) {
            family = ToolFamily.REST;
        }

        Map<ToolFamily, List<ToolSearchHit>> perFamily = new EnumMap<>(ToolFamily.class);
        for (ToolFamilySearcher searcher : SEARCHERS) {
            if (family != null && searcher.family() != family) {
                continue;
            }
            if (!searcher.isAvailable(resolved)) {
                continue;
            }
            List<ToolSearchHit> hits = searcher.search(query, scope, limit, resolved);
            if (!hits.isEmpty()) {
                perFamily.put(searcher.family(), hits);
            }
        }

        if (perFamily.isEmpty()) {
            boolean zh = AgentRTProp.INSTANCE.isZh();
            if (family != null) {
                return zh
                        ? "未找到匹配工具 (family=" + family.id() + "): '" + query + "'"
                        : "No matching tools (family=" + family.id() + ") for: '" + query + "'";
            }
            return zh
                    ? "未找到匹配的外部工具: '" + query + "'"
                    : "No matching external tools for: '" + query + "'";
        }

        List<ToolSearchHit> merged = ToolSearchMerger.merge(query, perFamily, cfg, limit);
        String hint = merged.isEmpty()
                ? ToolSearchResultFormatter.buildEmptyHint(query, perFamily)
                : null;
        if (merged.isEmpty()) {
            return ToolSearchResultFormatter.format(query, List.of(), hint);
        }
        return ToolSearchResultFormatter.format(query, merged, hint);
    }

    private static int resolveTopK(Integer topK, ToolDiscoveryConfig cfg) {
        int defaultTopK = cfg != null && cfg.getDefaultTopK() > 0 ? cfg.getDefaultTopK() : 10;
        int maxTopK = cfg != null && cfg.getMaxTopK() > 0 ? cfg.getMaxTopK() : 30;
        if (topK == null || topK <= 0) {
            return defaultTopK;
        }
        return Math.min(Math.max(topK, 1), maxTopK);
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        return runtime != null ? runtime.info() : null;
    }
}

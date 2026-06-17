package com.winning.ihs.agentrt.tools.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpCircuitBreaker;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import jakarta.annotation.PostConstruct;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * MCP 工具搜索 — 当 MCP 工具数超过阈值时，LLM 通过此工具按关键词搜索需要的 MCP 工具。
 * 对应设计文档 2.1 节：三层 MCP 工具路由的 Layer 2。
 */
public class McpSearchTool {

    private static final Logger log = LoggerFactory.getLogger(McpSearchTool.class);

    // ===== 评分权重常量 =====
    /** 工具名匹配权重 — 最高优先级，因为工具名通常包含核心功能描述 */
    private static final double WEIGHT_TOOL_NAME = 3.0;
    /** 描述匹配权重 — 次重要，描述包含详细功能说明 */
    private static final double WEIGHT_DESCRIPTION = 2.0;
    /** Schema 关键词匹配权重 — 辅助匹配，基于参数名和描述 */
    private static final double WEIGHT_SCHEMA = 1.0;
    /** 完整短语匹配加分 — 连续短语匹配比分散关键词更有价值 */
    private static final double BONUS_EXACT_PHRASE = 5.0;

    // ===== 缓存配置 =====
    /** 工具列表缓存 TTL（毫秒）— 5 分钟内工具列表变化概率低 */
    private static final long CACHE_TTL_MS = 5 * 60 * 1000;

    /** 缓存条目 — 工具列表及其过期时间戳 */
    private record CachedToolList(List<McpToolInfo> tools, long expiresAt) {
        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    // ===== 缓存实例 =====
    private final Map<String, CachedToolList> toolListCache = new ConcurrentHashMap<>();
    private static final String CACHE_KEY_ALL = "all_tools";

    // ===== 静态实例管理 =====
    public static volatile McpSearchTool INSTANCE;

    @PostConstruct
    public void init() {
        INSTANCE = this;
    }

    /**
     * 测试辅助方法 — 直接注入工具列表到缓存，绕过 McpClientService。
     * 仅在测试中使用。
     */
    void setCachedToolsForTest(List<McpToolInfo> tools) {
        toolListCache.put(CACHE_KEY_ALL, new CachedToolList(tools, System.currentTimeMillis() + CACHE_TTL_MS));
    }

    private static final String PROMPT_EN =
            "Search MCP tools by natural language query when you are unsure which MCP tool to use.\n" +
            "Returns matching tool names, descriptions, and their server.\n" +
            "Use mcp_call with the returned tool_key to actually invoke the tool.\n" +
            "Use this when there are many MCP tools and you need to find the right one.";

    private static final String PROMPT_ZH =
            "按自然语言查询搜索 MCP 工具。当你不确定使用哪个 MCP 工具时调用此工具。\n" +
            "返回匹配的工具名称、描述和所属服务器。\n" +
            "使用 mcp_call 工具，传入返回的 tool_key 和 arguments 参数来实际调用该工具。\n" +
            "当 MCP 工具数量很多、需要找到合适的工具时使用。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "mcp_search", description = "Search MCP tools by natural language query. Returns matching tool names, descriptions, and their server. Use mcp_call with the returned tool_key to actually invoke the tool.")
    public String mcpSearch(
            @ToolParam(description = "Natural language description of what you want to do. E.g. 'query A-stock daily kline' or 'get patient consultation record'") String query,
            @ToolParam(description = "Filter by MCP server name (e.g. 'tushare'). Optional — search all servers if omitted.", required = false) String server,
            @ToolParam(description = "Maximum results to return. Default: 10, Max: 30.", required = false) Integer topK) {
        log.debug("mcp_search called: query='{}', server='{}', topK={}", query, server, topK);

        // 输入验证
        if (query == null || query.isBlank()) {
            return "Error: 'query' parameter is required.";
        }

        // MCP 服务可用性检查
        if (McpClientService.INSTANCE == null) {
            return "Error: MCP client service not initialized. Check MCP server configuration.";
        }

        // 获取配置参数
        int defaultTopK = 10;
        int maxTopK = 30;
        int limit = (topK != null && topK > 0) ? Math.min(topK, maxTopK) : defaultTopK;

        // Step 1: 获取候选工具集（带缓存）
        List<McpToolInfo> allTools;
        try {
            allTools = getCachedToolList();
        } catch (Exception e) {
            log.error("Failed to get MCP tool list: {}", e.getMessage());
            return "Error: Failed to retrieve MCP tool list.";
        }

        if (allTools == null || allTools.isEmpty()) {
            return "No MCP tools available. Check MCP server connections with mcp_status.";
        }

        // 过滤熔断中的 server（OPEN 状态的工具不可用，搜索到也会被拦截）
        List<McpToolInfo> available = allTools.stream()
                .filter(t -> {
                    McpCircuitBreaker breaker = McpClientService.INSTANCE.getCircuitBreaker(t.clientName());
                    return breaker == null || breaker.getState() != McpCircuitBreaker.State.OPEN;
                })
                .collect(Collectors.toList());

        AgentInfo agent = McpAgentScope.resolveCurrentAgent();
        available = McpAgentScope.filterTools(agent, available);

        // 按 server 过滤
        List<McpToolInfo> candidates = available;
        if (server != null && !server.isBlank()) {
            String serverLower = server.toLowerCase();
            candidates = available.stream()
                    .filter(t -> t.clientName().toLowerCase().contains(serverLower))
                    .collect(Collectors.toList());
            if (candidates.isEmpty()) {
                String availServers = available.stream().map(McpToolInfo::clientName).distinct().collect(Collectors.joining(", "));
                if (availServers.isEmpty()) availServers = "none (all servers may be circuit-broken)";
                return "No MCP tools found for server '" + server + "'. Available servers: " + availServers;
            }
        }

        // Step 2: find P-OPT 检索
        McpFindSearch findSearch = McpFindSearch.build(candidates);
        List<ScoredTool> scored = findSearch.searchScored(query, limit);

        // Step 3: 构建返回结果
        if (scored.isEmpty()) {
            return "No matching MCP tools found for query: '" + query + "'. Try different keywords or check available servers with mcp_status.";
        }

        return formatResults(query, scored);
    }

    /**
     * 获取缓存的工具列表 — TTL 5 分钟，避免每次搜索都重新获取。
     */
    private List<McpToolInfo> getCachedToolList() {
        CachedToolList cached = toolListCache.get(CACHE_KEY_ALL);
        if (cached != null && !cached.isExpired()) {
            return cached.tools();
        }
        List<McpToolInfo> fresh = McpClientService.INSTANCE.getToolInfoList();
        toolListCache.put(CACHE_KEY_ALL, new CachedToolList(fresh, System.currentTimeMillis() + CACHE_TTL_MS));
        return fresh;
    }

    /**
     * 格式化搜索结果 — 使用模板字符串提高可读性。
     */
    private String formatResults(String query, List<ScoredTool> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(results.size()).append(" matching MCP tool(s) for: '").append(query).append("'\n\n");
        for (int i = 0; i < results.size(); i++) {
            ScoredTool st = results.get(i);
            sb.append(i + 1).append(". **").append(st.tool().key()).append("**\n");
            sb.append("   Server: ").append(st.tool().clientName()).append("\n");
            sb.append("   Tool: ").append(st.tool().originalName()).append("\n");
            if (st.tool().description() != null && !st.tool().description().isBlank()) {
                String desc = st.tool().description();
                if (desc.length() > 200) desc = desc.substring(0, 200) + "...";
                sb.append("   Description: ").append(desc).append("\n");
            }
            sb.append("\n");
        }
        sb.append("Use mcp_call with tool_key='").append(results.get(0).tool().key())
          .append("' and arguments='{...}' to invoke it.");
        return sb.toString();
    }

    /** @deprecated 旧分词，保留供测试；生产检索已改用 find P-OPT */
    @Deprecated
    String[] tokenize(String query) {
        return McpLegacySearch.tokenize(query);
    }

    /** @deprecated 旧评分，保留供测试 */
    @Deprecated
    double scoreTool(McpToolInfo tool, String[] tokens) {
        return McpLegacySearch.scoreTool(tool, tokens);
    }

    /** @deprecated 旧 schema 提取，保留供测试 */
    @Deprecated
    @SuppressWarnings("unchecked")
    String extractSchemaKeywords(Map<String, Object> schema) {
        return McpLegacySearch.extractSchemaKeywords(schema);
    }

    /** 带分数的工具匹配结果 */
    public record ScoredTool(McpToolInfo tool, double score) {}
}

package com.winning.ihs.agentrt.tools.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    * MCP 工具搜索 — 当 MCP 工具数超过阈值时，LLM 通过此工具按关键词搜索需要的 MCP 工具
    * 对应设计文档 2.1 节：三层 MCP 工具路由的 Layer 2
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
        * 测试辅助方法 — 直接注入工具列表到缓存，绕过 McpClientService
        * 仅在测试中使用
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

        // Step 2: 关键词提取与匹配评分
        String[] tokens = tokenize(query);
        List<ScoredTool> scored = new ArrayList<>();

        for (McpToolInfo tool : candidates) {
            double score = scoreTool(tool, tokens);
            if (score > 0) {
                scored.add(new ScoredTool(tool, score));
            }
        }

        // Step 3: 排序与截断
        scored.sort((a, b) -> Double.compare(b.score, a.score));
        List<ScoredTool> results = scored.subList(0, Math.min(limit, scored.size()));

        // Step 4: 构建返回结果
        if (results.isEmpty()) {
            return "No matching MCP tools found for query: '" + query + "'. Try different keywords or check available servers with mcp_status.";
        }

        return formatResults(query, results);
    }

    /**
        * 获取缓存的工具列表 — TTL 5 分钟，避免每次搜索都重新获取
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
        * 格式化搜索结果 — 使用模板字符串提高可读性
     */
    private String formatResults(String query, List<ScoredTool> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(results.size()).append(" matching MCP tool(s) for: '").append(query).append("'\n\n");
        for (int i = 0; i < results.size(); i++) {
            ScoredTool st = results.get(i);
            sb.append(i + 1).append(". **").append(st.tool.key()).append("**\n");
            sb.append("   Server: ").append(st.tool.clientName()).append("\n");
            sb.append("   Tool: ").append(st.tool.originalName()).append("\n");
            if (st.tool.description() != null && !st.tool.description().isBlank()) {
                String desc = st.tool.description();
                if (desc.length() > 200) desc = desc.substring(0, 200) + "...";
                sb.append("   Description: ").append(desc).append("\n");
            }
            sb.append("\n");
        }
        sb.append("Use mcp_call with tool_key='").append(results.get(0).tool.key())
          .append("' and arguments='{...}' to invoke it.");
        return sb.toString();
    }

    /** 对查询文本进行简单分词 — 按空格、标点拆分，并支持中文字级匹配 */
    String[] tokenize(String query) {
        // 先按空格和常见分隔符拆分
        String[] parts = query.toLowerCase().split("[\\s,;，；。、/\\\\\\-_]+");
        List<String> tokens = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (p.isEmpty()) continue;
            // 检测是否含中文字符 — 如果有，额外拆出单字
            boolean hasChinese = p.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff);
            if (hasChinese && p.length() > 1) {
                tokens.add(p); // 完整词
                // 拆出连续中文字段的单字
                for (char c : p.toCharArray()) {
                    if (c >= 0x4e00 && c <= 0x9fff) {
                        tokens.add(String.valueOf(c));
                    }
                }
            } else {
                tokens.add(p);
            }
        }
        // 去重
        return tokens.stream().distinct().toArray(String[]::new);
    }

    /** 对单个工具计算匹配分数 */
    double scoreTool(McpToolInfo tool, String[] tokens) {
        double score = 0;
        String toolName = tool.originalName() != null ? tool.originalName().toLowerCase() : "";
        String toolKey = tool.key() != null ? tool.key().toLowerCase() : "";
        String desc = tool.description() != null ? tool.description().toLowerCase() : "";

        // 提取 schema 中的属性名和描述作为辅助匹配
        String schemaKeywords = extractSchemaKeywords(tool.inputSchema());

        for (String token : tokens) {
            if (token.isEmpty()) continue;
            // toolName 匹配 → 权重 WEIGHT_TOOL_NAME
            if (toolName.contains(token) || toolKey.contains(token)) {
                score += WEIGHT_TOOL_NAME;
            }
            // description 匹配 → 权重 WEIGHT_DESCRIPTION
            if (desc.contains(token)) {
                score += WEIGHT_DESCRIPTION;
            }
            // schema 关键词匹配 → 权重 WEIGHT_SCHEMA
            if (!schemaKeywords.isEmpty() && schemaKeywords.contains(token)) {
                score += WEIGHT_SCHEMA;
            }
        }

        // 完整短语匹配加分
        String queryLower = String.join(" ", tokens).toLowerCase();
        if (desc.contains(queryLower)) {
            score += BONUS_EXACT_PHRASE;
        }

        return score;
    }

    /** 从 inputSchema 中提取属性名和描述关键词 */
    @SuppressWarnings("unchecked")
    String extractSchemaKeywords(Map<String, Object> schema) {
        if (schema == null) return "";
        StringBuilder sb = new StringBuilder();
        Object properties = schema.get("properties");
        if (properties instanceof Map) {
            Map<String, Object> props = (Map<String, Object>) properties;
            for (Map.Entry<String, Object> entry : props.entrySet()) {
                sb.append(entry.getKey().toLowerCase()).append(" ");
                if (entry.getValue() instanceof Map) {
                    Map<String, Object> propDef = (Map<String, Object>) entry.getValue();
                    Object propDesc = propDef.get("description");
                    if (propDesc != null) {
                        sb.append(propDesc.toString().toLowerCase()).append(" ");
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    /** 带分数的工具匹配结果 */
    record ScoredTool(McpToolInfo tool, double score) {}
}

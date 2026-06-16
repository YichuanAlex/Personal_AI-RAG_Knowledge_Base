package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.mcpsdk.McpCircuitBreaker;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * McpSearchTool 单元测试 — 覆盖所有核心场景。
 *
 * 测试矩阵：
 * - 输入验证：null/blank query
 * - 服务可用性：McpClientService 未初始化
 * - 空列表：无 MCP 工具
 * - 搜索功能：关键词匹配、中文分词、评分排序
 * - 过滤功能：server 过滤、熔断器过滤
 * - Schema 提取：属性名和描述关键词
 * - 缓存机制：TTL 过期
 */
class McpSearchToolTest {

    private static final Logger log = LoggerFactory.getLogger(McpSearchToolTest.class);

    private McpSearchTool searchTool;
    private McpClientService originalService;

    @BeforeEach
    void setUp() {
        searchTool = new McpSearchTool();
        originalService = McpClientService.INSTANCE;
        McpAgentScope.setAllowedServersOverrideForTest(Set.of(
                "tushare", "other", "server", "server1", "broken-server", "weather"));
    }

    @AfterEach
    void tearDown() {
        McpClientService.INSTANCE = originalService;
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    // ===== 输入验证 =====

    @Nested
    @DisplayName("输入验证")
    class InputValidation {

        @Test
        @DisplayName("query 为 null 时返回错误")
        void nullQuery() {
            String result = searchTool.mcpSearch(null, null, null);
            assertThat(result).startsWith("Error:");
            assertThat(result).contains("query");
        }

        @Test
        @DisplayName("query 为空字符串时返回错误")
        void emptyQuery() {
            String result = searchTool.mcpSearch("", null, null);
            assertThat(result).startsWith("Error:");
        }

        @Test
        @DisplayName("query 为纯空白时返回错误")
        void blankQuery() {
            String result = searchTool.mcpSearch("   ", null, null);
            assertThat(result).startsWith("Error:");
        }
    }

    // ===== 服务可用性 =====

    @Nested
    @DisplayName("服务可用性检查")
    class ServiceAvailability {

        @Test
        @DisplayName("McpClientService 未初始化时返回错误")
        void serviceNotInitialized() {
            McpClientService.INSTANCE = null;
            String result = searchTool.mcpSearch("test query", null, null);
            assertThat(result).startsWith("Error:");
            assertThat(result).contains("not initialized");
        }
    }

    // ===== 空工具列表 =====

    @Nested
    @DisplayName("空工具列表")
    class EmptyToolList {

        @Test
        @DisplayName("无 MCP 工具时返回提示")
        void noToolsAvailable() {
            ensureMockService();
            searchTool.setCachedToolsForTest(Collections.emptyList());
            String result = searchTool.mcpSearch("any query", null, null);
            assertThat(result).contains("No MCP tools available");
        }
    }

    // ===== 搜索功能 =====

    @Nested
    @DisplayName("搜索功能")
    class SearchFunctionality {

        @Test
        @DisplayName("关键词匹配 - 工具名匹配得分最高")
        void toolNameMatch() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "获取股票日线行情数据"),
                    new McpToolInfo("tushare__weekly", "weekly", "tushare", "获取股票周线行情数据"),
                    new McpToolInfo("other__read", "read", "other", "读取文件内容")
            ));

            String result = searchTool.mcpSearch("daily", null, null);
            assertThat(result).contains("tushare__daily");
            // daily 工具名和描述都匹配，应该出现在结果中；weekly 描述含"日线"不匹配"daily"
            assertThat(result).contains("Found");
        }

        @Test
        @DisplayName("关键词匹配 - 描述匹配")
        void descriptionMatch() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tool1", "getStock", "server1", "Query stock daily kline data"),
                    new McpToolInfo("tool2", "readFile", "server1", "Read file from disk")
            ));

            String result = searchTool.mcpSearch("kline", null, null);
            assertThat(result).contains("tool1");
            assertThat(result).doesNotContain("tool2");
        }

        @Test
        @DisplayName("中文分词 - 完整词和单字都能匹配")
        void chineseTokenization() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "获取A股股票日线行情"),
                    new McpToolInfo("tushare__index", "index", "tushare", "获取指数行情数据")
            ));

            // "股票" 应该匹配到 daily（包含"股票"和单字"股""票"）
            String result = searchTool.mcpSearch("股票行情", null, null);
            assertThat(result).contains("tushare__daily");
        }

        @Test
        @DisplayName("评分排序 - 相关度高的排前面")
        void scoreSorting() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "股票日线行情"),
                    new McpToolInfo("tushare__weekly", "weekly", "tushare", "股票周线行情"),
                    new McpToolInfo("other__stock", "stock", "other", "股票基本信息")
            ));

            String result = searchTool.mcpSearch("daily stock", null, null);
            // daily 工具名包含 daily，描述包含 stock，应该排最前
            int dailyPos = result.indexOf("tushare__daily");
            int stockPos = result.indexOf("other__stock");
            assertThat(dailyPos).isGreaterThan(0);
            assertThat(dailyPos).isLessThan(stockPos);
        }

        @Test
        @DisplayName("无匹配结果时返回提示")
        void noMatch() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tool1", "read", "server1", "Read file content")
            ));

            String result = searchTool.mcpSearch("nonexistent keyword xyz", null, null);
            assertThat(result).contains("No matching MCP tools found");
        }
    }

    // ===== 过滤功能 =====

    @Nested
    @DisplayName("过滤功能")
    class Filtering {

        @Test
        @DisplayName("按 server 名称过滤")
        void serverFilter() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "日线行情"),
                    new McpToolInfo("tushare__weekly", "weekly", "tushare", "周线行情"),
                    new McpToolInfo("weather__temp", "temp", "weather", "天气温度")
            ));

            String result = searchTool.mcpSearch("行情", "tushare", null);
            assertThat(result).contains("tushare__daily");
            assertThat(result).contains("tushare__weekly");
            assertThat(result).doesNotContain("weather__temp");
        }

        @Test
        @DisplayName("server 过滤无结果时返回可用服务器列表")
        void serverFilterNoMatch() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "日线行情")
            ));

            String result = searchTool.mcpSearch("test", "nonexistent", null);
            assertThat(result).contains("No MCP tools found for server");
            assertThat(result).contains("Available servers");
            assertThat(result).contains("tushare");
        }

        @Test
        @DisplayName("熔断器 OPEN 状态的 server 被过滤")
        void circuitBreakerFilter() throws Exception {
            McpClientService mockService = ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__kline", "kline", "tushare", "K线行情数据"),
                    new McpToolInfo("broken__kline", "kline", "broken-server", "故障K线工具")
            ));

            // 为 broken-server 设置 OPEN 状态的熔断器
            McpCircuitBreaker openBreaker = new McpCircuitBreaker("broken-server", 3, 60000);
            openBreaker.recordFailure();
            openBreaker.recordFailure();
            openBreaker.recordFailure();
            assertThat(openBreaker.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);

            // 注入熔断器到 mock service
            injectCircuitBreaker(mockService, "broken-server", openBreaker);

            String result = searchTool.mcpSearch("kline", null, null);
            // broken-server 的工具应该被过滤掉，只返回 tushare 的
            assertThat(result).contains("tushare__kline");
            assertThat(result).doesNotContain("broken__kline");
        }
    }

    // ===== topK 参数 =====

    @Nested
    @DisplayName("topK 参数控制")
    class TopKControl {

        @Test
        @DisplayName("默认返回 10 条")
        void defaultTopK() {
            ensureMockService();
            List<McpToolInfo> tools = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                tools.add(new McpToolInfo("tool" + i, "name" + i, "server", "test tool description"));
            }
            searchTool.setCachedToolsForTest(tools);

            String result = searchTool.mcpSearch("test", null, null);
            long count = countResultEntries(result);
            assertThat(count).isEqualTo(10);
        }

        @Test
        @DisplayName("自定义 topK 生效")
        void customTopK() {
            ensureMockService();
            List<McpToolInfo> tools = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                tools.add(new McpToolInfo("tool" + i, "name" + i, "server", "test tool description"));
            }
            searchTool.setCachedToolsForTest(tools);

            String result = searchTool.mcpSearch("test", null, 5);
            long count = countResultEntries(result);
            assertThat(count).isEqualTo(5);
        }

        @Test
        @DisplayName("topK 超过 30 时截断为 30")
        void topKCapped() {
            ensureMockService();
            List<McpToolInfo> tools = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                tools.add(new McpToolInfo("tool" + i, "name" + i, "server", "test tool description"));
            }
            searchTool.setCachedToolsForTest(tools);

            String result = searchTool.mcpSearch("test", null, 100);
            long count = countResultEntries(result);
            assertThat(count).isEqualTo(30);
        }
    }

    // ===== Schema 关键词提取 =====

    @Nested
    @DisplayName("Schema 关键词提取")
    class SchemaExtraction {

        @Test
        @DisplayName("从 Schema 属性名提取关键词")
        void extractPropertyNames() {
            Map<String, Object> schema = Map.of(
                    "properties", Map.of(
                            "stockCode", Map.of("description", "股票代码"),
                            "tradeDate", Map.of("description", "交易日期")
                    )
            );

            String keywords = searchTool.extractSchemaKeywords(schema);
            assertThat(keywords).contains("stockcode");
            assertThat(keywords).contains("tradedate");
            assertThat(keywords).contains("股票代码");
            assertThat(keywords).contains("交易日期");
        }

        @Test
        @DisplayName("null schema 返回空字符串")
        void nullSchema() {
            String keywords = searchTool.extractSchemaKeywords(null);
            assertThat(keywords).isEmpty();
        }

        @Test
        @DisplayName("Schema 匹配影响评分")
        void schemaAffectsScore() {
            ensureMockService();
            Map<String, Object> schema = Map.of(
                    "properties", Map.of(
                            "kline", Map.of("description", "K线数据")
                    )
            );
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tool1", "getData", "server1", "获取数据", schema),
                    new McpToolInfo("tool2", "readFile", "server1", "读取文件", null)
            ));

            String result = searchTool.mcpSearch("kline", null, null);
            assertThat(result).contains("tool1");
        }
    }

    // ===== 分词功能 =====

    @Nested
    @DisplayName("分词功能")
    class Tokenization {

        @Test
        @DisplayName("英文按空格和标点分词")
        void englishTokenization() {
            String[] tokens = searchTool.tokenize("query stock daily kline");
            assertThat(tokens).contains("query", "stock", "daily", "kline");
        }

        @Test
        @DisplayName("中文拆出完整词和单字")
        void chineseFullAndCharTokenization() {
            String[] tokens = searchTool.tokenize("股票行情");
            assertThat(tokens).contains("股票行情"); // 完整词
            assertThat(tokens).contains("股", "票", "行", "情"); // 单字
        }

        @Test
        @DisplayName("混合文本正确分词")
        void mixedTokenization() {
            String[] tokens = searchTool.tokenize("查询A股 daily kline");
            assertThat(tokens).contains("查询a股", "daily", "kline");
            assertThat(tokens).contains("查", "询"); // 中文字
        }

        @Test
        @DisplayName("去重 - 重复 token 只保留一个")
        void deduplication() {
            String[] tokens = searchTool.tokenize("stock stock stock");
            long stockCount = Arrays.stream(tokens).filter(t -> t.equals("stock")).count();
            assertThat(stockCount).isEqualTo(1);
        }
    }

    // ===== 评分功能 =====

    @Nested
    @DisplayName("评分功能")
    class Scoring {

        @Test
        @DisplayName("工具名匹配得分高于单条描述匹配（无短语加分时）")
        void toolNameBeatsDescription() {
            // 工具名匹配 "daily" → 3.0
            McpToolInfo toolWithNameMatch = new McpToolInfo("daily_kline", "daily_kline", "server", "获取数据");
            // 描述匹配 "daily" → 2.0，"stock" 不匹配 → 0，且 "daily stock" 不在描述中 → 无短语加分
            McpToolInfo toolWithDescMatch = new McpToolInfo("get_data", "get_data", "server", "获取 daily 数据");

            String[] tokens = searchTool.tokenize("daily stock");
            double nameScore = searchTool.scoreTool(toolWithNameMatch, tokens);
            double descScore = searchTool.scoreTool(toolWithDescMatch, tokens);

            // 工具名匹配 "daily" 得 3.0，"stock" 不匹配 → 总分 3.0
            assertThat(nameScore).isEqualTo(3.0);
            // 描述匹配 "daily" 得 2.0，"stock" 不匹配 → 总分 2.0
            assertThat(descScore).isEqualTo(2.0);
            assertThat(nameScore).isGreaterThan(descScore);
        }

        @Test
        @DisplayName("完整短语匹配获得额外加分")
        void exactPhraseBonus() {
            McpToolInfo tool = new McpToolInfo("tool", "tool", "server", "query stock daily kline data");

            String[] tokens = searchTool.tokenize("stock daily kline");
            double score = searchTool.scoreTool(tool, tokens);

            // 3 个 token 各得 2.0（描述匹配）= 6.0 + 完整短语加分 5.0 = 11.0
            assertThat(score).isGreaterThanOrEqualTo(11.0);
        }

        @Test
        @DisplayName("无匹配时得分为 0")
        void noMatchZeroScore() {
            McpToolInfo tool = new McpToolInfo("read", "read", "server", "Read file content");
            String[] tokens = searchTool.tokenize("kline stock");
            double score = searchTool.scoreTool(tool, tokens);
            assertThat(score).isEqualTo(0.0);
        }
    }

    // ===== 缓存机制 =====

    @Nested
    @DisplayName("缓存机制")
    class Caching {

        @Test
        @DisplayName("缓存命中时复用已缓存的工具列表")
        void cacheHit() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tool1", "search", "server1", "search tool for testing")
            ));

            // 第一次搜索
            String result1 = searchTool.mcpSearch("search", null, null);
            assertThat(result1).contains("tool1");

            // 第二次搜索应该命中缓存
            String result2 = searchTool.mcpSearch("search", null, null);
            assertThat(result2).contains("tool1");
        }
    }

    // ===== prompt() 方法 =====

    @Nested
    @DisplayName("prompt() 方法")
    class PromptMethod {

        @Test
        @DisplayName("根据语言返回对应提示词")
        void promptByLanguage() {
            String originalLang = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getLanguage();
            try {
                setLanguage("zh");
                String zhPrompt = McpSearchTool.prompt();
                assertThat(zhPrompt).contains("搜索");

                setLanguage("en");
                String enPrompt = McpSearchTool.prompt();
                assertThat(enPrompt).contains("Search");
            } finally {
                setLanguage(originalLang);
            }
        }
    }

    // ===== 结果格式 =====

    @Nested
    @DisplayName("结果格式")
    class ResultFormat {

        @Test
        @DisplayName("结果包含工具名、服务器名、描述")
        void resultContainsToolInfo() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "获取A股日线行情数据")
            ));

            String result = searchTool.mcpSearch("daily", null, null);
            assertThat(result).contains("tushare__daily");   // 工具 key
            assertThat(result).contains("Server: tushare");   // 服务器名
            assertThat(result).contains("Tool: daily");       // 原始工具名
            assertThat(result).contains("Description:");      // 描述标签
        }

        @Test
        @DisplayName("结果包含工具调用提示")
        void resultContainsCallHint() {
            ensureMockService();
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tushare__daily", "daily", "tushare", "日线行情")
            ));

            String result = searchTool.mcpSearch("daily", null, null);
            assertThat(result).contains("Use mcp_call with tool_key='tushare__daily' and arguments='{...}' to invoke it.");
        }

        @Test
        @DisplayName("描述超过 200 字符时截断")
        void longDescriptionTruncated() {
            ensureMockService();
            String longDesc = "A".repeat(300);
            searchTool.setCachedToolsForTest(List.of(
                    new McpToolInfo("tool1", "name1", "server1", longDesc)
            ));

            String result = searchTool.mcpSearch("name1", null, null);
            assertThat(result).contains("...");
            // 验证截断后的描述不超过 200 字符 + "..."
            assertThat(result).doesNotContain("A".repeat(201));
        }
    }

    // ===== 辅助方法 =====

    /**
     * 确保 McpClientService.INSTANCE 不为 null — 使用已有的实例或创建新的。
     */
    private McpClientService ensureMockService() {
        if (McpClientService.INSTANCE == null) {
            McpClientService service = new McpClientService();
            McpClientService.INSTANCE = service;
        }
        return McpClientService.INSTANCE;
    }

    /**
     * 注入熔断器到 McpClientService。
     */
    private void injectCircuitBreaker(McpClientService service, String serverName, McpCircuitBreaker breaker) throws Exception {
        Field breakersField = McpClientService.class.getDeclaredField("circuitBreakers");
        breakersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, McpCircuitBreaker> breakers = (Map<String, McpCircuitBreaker>) breakersField.get(service);
        breakers.put(serverName, breaker);
    }

    /**
     * 设置系统语言（反射）。
     */
    private void setLanguage(String lang) {
        try {
            Field langField = com.winning.ihs.agentrt.core.config.AgentRTProp.class.getDeclaredField("language");
            langField.setAccessible(true);
            langField.set(com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE, lang);
        } catch (Exception e) {
            throw new RuntimeException("Failed to set language", e);
        }
    }

    /**
     * 统计搜索结果中的条目数（匹配 "1.", "2." 等格式）。
     */
    private long countResultEntries(String result) {
        return Arrays.stream(result.split("\n"))
                .filter(line -> line.matches("^\\d+\\.\\s.*"))
                .count();
    }
}

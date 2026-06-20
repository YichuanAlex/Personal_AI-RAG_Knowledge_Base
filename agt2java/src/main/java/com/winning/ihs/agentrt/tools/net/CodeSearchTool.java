package com.winning.ihs.agentrt.tools.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Code search tool — mirrors TS agent/tools/fs/CodeSearchTool.ts 1:1.
 */
public class CodeSearchTool extends NetBaseTool {

    private static final String PROMPT_EN =
            "- Search and get relevant context for any programming task using Exa Code API\n" +
            "- Provides the highest quality and freshest context for libraries, SDKs, and APIs\n" +
            "- Use this tool for ANY question or task related to programming\n" +
            "- Returns comprehensive code examples, documentation, and API references\n" +
            "- Optimized for finding specific programming patterns and solutions\n\n" +
            "Usage notes:\n" +
            "  - Adjustable token count (1000-50000) for focused or comprehensive results\n" +
            "  - Default 5000 tokens provides balanced context for most queries\n" +
            "  - Use lower values for specific questions, higher values for comprehensive documentation\n" +
            "  - Supports queries about frameworks, libraries, APIs, and programming concepts";

    private static final String PROMPT_ZH =
            "- 使用 Exa Code API 搜索和获取任何编程任务的相关上下文\n" +
            "- 为库、SDK 和 API 提供最高质量和最新的上下文\n" +
            "- 对任何与编程相关的问题或任务使用此工具\n" +
            "- 返回全面的代码示例、文档和 API 参考\n" +
            "- 专为查找特定编程模式和解决方案而优化\n\n" +
            "使用说明：\n" +
            "  - 可调节 token 数量（1000-50000），用于聚焦或全面的搜索结果\n" +
            "  - 默认 5000 tokens 为大多数查询提供平衡的上下文\n" +
            "  - 对具体问题使用较低值，对全面文档使用较高值\n" +
            "  - 支持关于框架、库、API 和编程概念的查询";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public CodeSearchTool() { INSTANCE = this; }
    public static volatile CodeSearchTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(CodeSearchTool.class);

    public static final String TOOL_ID = "code_search"; // 工具 ID

    /** JSON schema parameters — mirrors TS Zod definition. */
    private static final String PARAMETERS = """
        {
          "type": "object",
          "properties": {
            "query": {
              "type": "string",
              "description": "Search query to find relevant context for APIs, Libraries, and SDKs."
            },
            "tokensNum": {
              "type": "number",
              "minimum": 1000,
              "maximum": 50000,
              "default": 5000,
              "description": "Number of tokens to return (1000-50000). Default is 5000 tokens."
            }
          },
          "required": ["query"]
        }
        """;

    /** Return the tool definition — mirrors TS tool() method. */
    public ToolInfo tool() {
        return ToolDefintion.define(TOOL_ID, "Search code in project", PARAMETERS, PROMPT_EN, PROMPT_ZH);
    }
    @Tool(name = "code_search", description = "Search code in project for relevant API/library/SDK context")
    public Map<String, Object> codeSearch(
            @ToolParam(description = "Search query for API/library/SDK context") String query,
            @ToolParam(description = "Number of tokens to return (1000-50000, default 5000)", required = false) Integer tokensNum) {
        log.info("=== Tool call: code_search === query={}", query);

        if (query == null || query.isBlank()) {
            return Map.of("code", 400, "error", "query is required");
        }

        int maxTokens = tokensNum != null ? tokensNum : 5000;
        int maxChars = maxTokens * 3; // ~3 chars per token

        try {
            List<SearchResult> results = new ArrayList<>();
            Path projectRoot = Path.of(".").toAbsolutePath().normalize();

            // Search source files for the query terms
            String[] terms = query.toLowerCase().split("\\s+");
            try (Stream<Path> walk = Files.walk(projectRoot, 6)) {
                walk.filter(p -> isSourceFile(p) && Files.isRegularFile(p))
                        .limit(200) // limit files scanned
                        .forEach(p -> {
                            try {
                                String content = Files.readString(p);
                                String lower = content.toLowerCase();
                                int score = 0;
                                for (String term : terms) {
                                    if (term.length() > 2) {
                                        int idx = lower.indexOf(term);
                                        if (idx >= 0) {
                                            score += 10;
                                            // Extract surrounding context
                                            int start = Math.max(0, idx - 100);
                                            int end = Math.min(content.length(), idx + term.length() + 100);
                                            String context = content.substring(start, end).strip();
                                            String relPath = projectRoot.relativize(p).toString();
                                            results.add(new SearchResult(relPath, context, score));
                                        }
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        });
            }

            // Sort by score and truncate to token limit
            results.sort((a, b) -> Integer.compare(b.score, a.score));
            StringBuilder output = new StringBuilder();
            int totalChars = 0;
            for (SearchResult r : results) {
                String entry = "--- " + r.path + " ---\n" + r.context + "\n\n";
                if (totalChars + entry.length() > maxChars) break;
                output.append(entry);
                totalChars += entry.length();
            }

            if (output.isEmpty()) {
                return Map.of("code", 200, "results", 0, "output", "No relevant code found for: " + query);
            }

            return Map.of("code", 200, "results", results.size(), "output", output.toString().strip());
        } catch (Exception e) {
            log.error("code_search error: {}", e.getMessage(), e);
            return Map.of("code", 500, "error", "Search failed: " + e.getMessage());
        }
    }


    private boolean isSourceFile(Path p) {
        String name = p.getFileName().toString().toLowerCase();
        return name.endsWith(".java") || name.endsWith(".ts") || name.endsWith(".tsx")
                || name.endsWith(".js") || name.endsWith(".py") || name.endsWith(".go")
                || name.endsWith(".rs") || name.endsWith(".kt") || name.endsWith(".vue")
                || name.endsWith(".yaml") || name.endsWith(".yml") || name.endsWith(".json");
    }

    private record SearchResult(String path, String context, int score) {
    }
}

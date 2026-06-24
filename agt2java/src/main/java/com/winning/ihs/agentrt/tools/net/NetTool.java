package com.winning.ihs.agentrt.tools.net;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/** 网页内容获取工具 — 从指定 URL 抓取内容并转换为可读格式 */
public class NetTool extends NetBaseTool {

    private static final String PROMPT_EN =
            "- Fetches content from a specified URL\n" +
            "- Takes a URL and optional format as input\n" +
            "- Fetches the URL content, converts to requested format (markdown by default)\n" +
            "- Returns the content in the specified format\n" +
            "- Use this tool when you need to retrieve and analyze web content\n\n" +
            "Usage notes:\n" +
            "  - The URL must be a fully-formed valid URL\n" +
            "  - HTTP URLs will be automatically upgraded to HTTPS\n" +
            "  - This tool is read-only and does not modify any files\n" +
            "  - Results may be summarized if the content is very large";

    private static final String PROMPT_ZH =
            "- 从指定 URL 获取内容\n" +
            "- 接受 URL 和可选格式作为输入\n" +
            "- 获取 URL 内容，转换为请求的格式（默认为 markdown）\n" +
            "- 以指定格式返回内容\n" +
            "- 当你需要检索和分析网页内容时使用此工具\n\n" +
            "使用说明：\n" +
            "  - URL 必须是完整的有效 URL\n" +
            "  - HTTP URL 将自动升级为 HTTPS\n" +
            "  - 此工具是只读的，不修改任何文件\n" +
            "  - 如果内容非常大，结果可能会被摘要";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public NetTool() { INSTANCE = this; }
    public static volatile NetTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(NetTool.class);

    private final RestTemplate restTemplate = NetHttpTemplates.create(); // HTTP 客户端（带超时）
    @Tool(name = "webfetch", description = "Fetch and extract content from a web URL")
    public Map<String, Object> webFetch(
            @ToolParam(description = "URL to fetch") String url,
            @ToolParam(description = "What to extract from the page, defaults to full content", required = false) String prompt) {
        log.info("=== Tool call: webfetch === url={}", url);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(MediaType.parseMediaTypes("text/html,application/json,*/*"));
            HttpEntity<String> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                String body = response.getBody();
                int maxLength = 50000;
                String content = body != null && body.length() > maxLength
                        ? body.substring(0, maxLength) + "... (truncated)"
                        : body;
                return Map.of("code", 200, "content", content != null ? content : "");
            }
            return Map.of("code", response.getStatusCode().value(), "message", "Failed to fetch URL");
        } catch (Exception e) {
            log.error("webfetch error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to fetch URL: " + e.getMessage());
        }
    }
}
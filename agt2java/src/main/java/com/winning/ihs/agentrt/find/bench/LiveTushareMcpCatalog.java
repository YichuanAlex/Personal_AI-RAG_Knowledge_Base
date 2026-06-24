package com.winning.ihs.agentrt.find.bench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 live tushare MCP Server 拉取 tools/list（与生产 McpConnectionStore 同源）。
 */
public final class LiveTushareMcpCatalog {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern SSE_DATA = Pattern.compile("^data: (.+)$", Pattern.MULTILINE);
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private LiveTushareMcpCatalog() {}

    public static List<McpToolInfo> fetchTools(String mcpUrl, String clientName) throws IOException {
        if (mcpUrl == null || mcpUrl.isBlank()) {
            throw new IllegalArgumentException("tushare MCP url is blank");
        }
        String client = clientName != null && !clientName.isBlank() ? clientName : "tushare-mcp";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(mcpUrl))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}",
                        StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("tushare MCP tools/list interrupted", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("tushare MCP HTTP " + response.statusCode() + ": "
                    + truncate(response.body(), 200));
        }

        JsonNode root = parseSseJson(response.body());
        JsonNode toolsNode = root.path("result").path("tools");
        if (!toolsNode.isArray()) {
            throw new IOException("tushare MCP tools/list missing result.tools");
        }

        List<McpToolInfo> tools = new ArrayList<>(toolsNode.size());
        for (JsonNode tool : toolsNode) {
            String name = tool.path("name").asText("");
            if (name.isBlank()) {
                continue;
            }
            String description = tool.path("description").asText("");
            Map<String, Object> schema = parseInputSchema(tool.path("inputSchema"));
            String key = sanitize(client) + "_" + sanitize(name);
            tools.add(new McpToolInfo(key, name, client, description, schema));
        }
        return tools;
    }

    static JsonNode parseSseJson(String body) throws IOException {
        Matcher m = SSE_DATA.matcher(body);
        if (m.find()) {
            return JSON.readTree(m.group(1));
        }
        return JSON.readTree(body);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseInputSchema(JsonNode schemaNode) {
        if (schemaNode == null || schemaNode.isMissingNode() || schemaNode.isNull()) {
            return null;
        }
        return JSON.convertValue(schemaNode, Map.class);
    }

    private static String sanitize(String name) {
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}

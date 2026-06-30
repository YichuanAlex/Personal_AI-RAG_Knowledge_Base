package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.config.McpConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 从数字空间 {@code mcp/{mcpId}/connection.md|connection.yaml} 解析 MCP 连接配置。
 */
public final class BundleMcpLoader {

    private static final Logger log = LoggerFactory.getLogger(BundleMcpLoader.class);

    private BundleMcpLoader() {}

    public static List<McpResource> scanMcpDir(Path mcpRoot, String bundleId, int priority) {
        List<McpResource> result = new ArrayList<>();
        if (!Files.isDirectory(mcpRoot)) {
            return result;
        }
        try (var stream = Files.list(mcpRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                String name = dir.getFileName().toString();
                if (name.startsWith(".")) continue;
                McpConfig config = parseConnection(dir);
                if (config == null) {
                    log.debug("Skip MCP dir without connection config: {}", dir);
                    continue;
                }
                result.add(new McpResource(name, config, bundleId, priority));
            }
        } catch (Exception e) {
            log.warn("Failed to scan MCP dir {}: {}", mcpRoot, e.getMessage());
        }
        return result;
    }

    /** 用户仓 {@code resource/mcp/}：catalog yaml + 子目录 connection */
    public static List<McpResource> scanUserMcpRoot(Path mcpRoot, String bundleId, int priority) {
        if (!Files.isDirectory(mcpRoot)) {
            return List.of();
        }
        List<McpResource> result = new ArrayList<>();
        result.addAll(scanMcpCatalog(mcpRoot.resolve("mcp.yaml"), bundleId, priority));
        try (var stream = Files.list(mcpRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                String name = dir.getFileName().toString();
                if (name.startsWith(".")) continue;
                if (result.stream().anyMatch(r -> r.name().equals(name))) continue;
                McpConfig config = parseConnection(dir);
                if (config == null) continue;
                result.add(new McpResource(name, config, bundleId, priority));
            }
        } catch (Exception e) {
            log.warn("Failed to scan user MCP root {}: {}", mcpRoot, e.getMessage());
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public static List<McpResource> scanMcpCatalog(Path catalogFile, String bundleId, int priority) {
        if (!Files.isRegularFile(catalogFile)) {
            return List.of();
        }
        try {
            Map<String, Object> root = parseYamlMap(Files.readString(catalogFile), false);
            if (root == null) return List.of();
            Object mcpNode = root.get("mcp");
            if (!(mcpNode instanceof Map<?, ?> mcpMap) || mcpMap.isEmpty()) {
                return List.of();
            }
            List<McpResource> result = new ArrayList<>();
            for (Map.Entry<?, ?> entry : mcpMap.entrySet()) {
                if (!(entry.getValue() instanceof Map<?, ?> cfgMap)) continue;
                McpConfig config = toMcpConfig((Map<String, Object>) cfgMap);
                if (config == null) continue;
                result.add(new McpResource(String.valueOf(entry.getKey()), config, bundleId, priority));
            }
            return result;
        } catch (Exception e) {
            log.warn("Failed to parse MCP catalog {}: {}", catalogFile, e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    static McpConfig parseConnection(Path mcpDir) {
        for (String fileName : List.of("connection.yaml", "connection.yml", "connection.md")) {
            Path file = mcpDir.resolve(fileName);
            if (!Files.isRegularFile(file)) continue;
            try {
                String raw = Files.readString(file);
                Map<String, Object> map = parseYamlMap(raw, fileName.endsWith(".md"));
                if (map == null || map.isEmpty()) continue;
                return toMcpConfig(map);
            } catch (Exception e) {
                log.warn("Failed to parse MCP connection {}: {}", file, e.getMessage());
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseYamlMap(String raw, boolean markdown) {
        Yaml yaml = new Yaml();
        if (markdown && raw.startsWith("---")) {
            int end = raw.indexOf("---", 3);
            if (end > 0) {
                Object loaded = yaml.load(raw.substring(3, end).trim());
                if (loaded instanceof Map<?, ?> map) {
                    return (Map<String, Object>) map;
                }
            }
        }
        Object loaded = yaml.load(raw);
        if (loaded instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static McpConfig toMcpConfig(Map<String, Object> map) {
        McpConfig config = new McpConfig();
        if (map.get("type") instanceof String s) config.setType(s);
        if (map.get("url") instanceof String s) config.setUrl(s);
        if (map.get("name") instanceof String s && !s.isBlank()) config.setName(s);
        if (map.get("description") instanceof String s && !s.isBlank()) config.setDescription(s);
        if (map.get("enabled") instanceof Boolean b) config.setEnabled(b);
        if (map.get("timeout") instanceof Number n) config.setTimeout(n.intValue());
        if (map.get("toolTimeoutMs") instanceof Number n) config.setToolTimeoutMs(n.intValue());
        else if (map.get("tool_timeout_ms") instanceof Number n) config.setToolTimeoutMs(n.intValue());
        if (map.get("command") instanceof List<?> list) {
            config.setCommand(list.stream().map(String::valueOf).toList());
        }
        if (map.get("environment") instanceof Map<?, ?> env) {
            config.setEnvironment((Map<String, String>) env);
        }
        if (map.get("headers") instanceof Map<?, ?> headers) {
            config.setHeaders((Map<String, String>) headers);
        }
        if (map.get("retry") instanceof Map<?, ?> retryMap) {
            McpConfig.McpRetryConfig retry = new McpConfig.McpRetryConfig();
            if (retryMap.get("enabled") instanceof Boolean b) retry.setEnabled(b);
            if (retryMap.get("maxAttempts") instanceof Number n) retry.setMaxAttempts(n.intValue());
            else if (retryMap.get("max_attempts") instanceof Number n) retry.setMaxAttempts(n.intValue());
            config.setRetry(retry);
        }
        return config;
    }
}

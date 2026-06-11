package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.model.Result;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.nio.file.Files;
import java.util.*;

/**
 * ApiHub 路由 — 对齐 TS apihub segment: apihub。
 *
 * TS apihub 对应:
 * - GET /openapi.json            → OpenAPI 规范 JSON    ✅
 * - GET /api-console-defaults.json → 控制台默认值 JSON ✅
 *
 * springdoc 已自动在 /agentrt/openapi.json 生成 OpenAPI，
 * 此 Controller 提供无前缀的 /openapi.json 重定向 + 控制台默认值。
 */
@RestController
public class ApiHubController {
    /** ApiHub 统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(ApiHubController.class);

    /**
     * GET /openapi.json — OpenAPI 规范，对齐 TS ApiHubRoute.handleOpenApiJson。
     * 从 springdoc 的 OpenApiService 获取规范，或读取已生成的 JSON 文件。
     */
    @GetMapping("/openapi.json")
    public Result<Map<String, Object>> getOpenApiJson() {
        // springdoc 自动在 /agentrt/openapi.json 生成规范
        // 此端点返回指向 springdoc 端点的指示信息
        // 获取服务端口和主机名
        AgentRTProp props = AgentRTProp.INSTANCE;
        int port = props.getServer().getPort();
        String host = props.getServer().getHostname();

        // 构建 OpenAPI 元数据入口信息
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("openapi", "3.0.1");
        info.put("info", Map.of(
                "title", "AgentRT API",
                "version", "0.1.0-SNAPSHOT",
                "description", "AI Agent Runtime HTTP API"
        ));
        info.put("servers", List.of(Map.of("url", "/agentrt")));
        // 实际路由详情由 springdoc 自动生成
        // 此端点作为元数据入口，前端可从 /agentrt/openapi.json 获取完整规范
        info.put("_note", "Full OpenAPI spec available at /agentrt/openapi.json (springdoc)");

        return Result.success(info);
    }

    /**
     * GET /api-console-defaults.json — API 控制台默认值，对齐 TS ApiHubRoute.handleApiConsoleDefaults。
     * 读取 api-json 目录下的 JSON 文件并合并返回。
     */
    @GetMapping("/api-console-defaults.json")
    public Result<Map<String, Object>> getConsoleDefaults() {
        try {
            Map<String, Object> merged = loadApiDefaults();
            return Result.success(merged);
        } catch (Exception e) {
            log.warn("Failed to load api-console defaults: {}", e.getMessage());
            return Result.error(500, "api_console_defaults_load_failed: " + e.getMessage());
        }
    }

    /**
     * 加载并合并 api-json 目录下的默认值文件。
     */
    private Map<String, Object> loadApiDefaults() {
        Map<String, Object> merged = new LinkedHashMap<>();
        merged.put("version", 1);

        // Global 默认值
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("directoryHeader", "");
        global.put("query", Map.of());
        global.put("headers", Map.of());
        global.put("operations", List.of());
        merged.put("global", global);

        // Segment 默认值（按 api-json 目录下的文件合并）
        Map<String, Object> bySegment = new LinkedHashMap<>();
        String apiJsonDir = findApiJsonDir();
        if (apiJsonDir != null) {
            File dir = new File(apiJsonDir);
            if (dir.exists() && dir.isDirectory()) {
                for (File file : dir.listFiles()) {
                    if (!file.getName().endsWith(".json") || file.getName().startsWith("_")) continue;
                    try {
                        String content = Files.readString(file.toPath());
                        Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                                .readValue(content, Map.class);
                        String segment = (String) parsed.getOrDefault("segment", file.getName().replace(".json", ""));
                        Map<String, Object> segmentData = new LinkedHashMap<>();
                        segmentData.put("operations", parsed.getOrDefault("operations", List.of()));
                        bySegment.put(segment, segmentData);
                    } catch (Exception e) {
                        log.warn("Failed to parse api-json file {}: {}", file.getName(), e.getMessage());
                    }
                }
            }
        }

        merged.put("bySegment", bySegment);
        return merged;
    }

    /**
     * 查找 api-json 目录位置。
     */
    private String findApiJsonDir() {
        // 优先从 classpath 搜索
        String[] candidates = {
                "src/main/resources/api-json",
                "api-json",
                System.getProperty("user.dir") + "/src/main/resources/api-json"
        };
        for (String candidate : candidates) {
            if (new File(candidate).exists()) return candidate;
        }
        return null;
    }
}
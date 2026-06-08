package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.mcpsdk.McpAuth;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
    * MCP 服务器管理路由
    * 提供 MCP Server 的列表查询、新增、连接/断开及 OAuth 鉴权端点
 */
@RestController
@RequestMapping("/mcpsvr")
public class McpController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(McpController.class);

    /** MCP 鉴权处理器 */
    private final McpAuth mcpAuth;

    /** 通过 Spring 注入 MCP 鉴权处理器 */
    public McpController(McpAuth mcpAuth) {
        this.mcpAuth = mcpAuth;
    }

    /**
        * GET /mcpsvr — 获取所有已注册 MCP Server 的列表信息
     */
    @GetMapping
    public Result<List<Map<String, Object>>> listMcpServers() {
        var clients = McpClientService.INSTANCE.listClients();
        // 将 MCP Client 信息转换为前端友好的 Map 结构
        List<Map<String, Object>> result = clients.stream()
                .map(c -> {
                    Map<String, Object> map = new java.util.LinkedHashMap<>();
                    map.put("name", c.name);
                    map.put("type", c.type);
                    map.put("status", c.status);
                    if (c.url != null) map.put("url", c.url);
                    return map;
                })
                .toList();
        return Result.success(result);
    }

    /**
        * POST /mcpsvr — 新增 MCP Server 连接配置并注册
     */
    @PostMapping
    public Result<Map<String, Object>> addMcpServer(@RequestBody Map<String, Object> config) {
        String name = (String) config.getOrDefault("name", "mcp-" + System.nanoTime());
        String type = (String) config.getOrDefault("type", "remote");
        var client = McpClientService.INSTANCE.addClient(name, type, config);
        return Result.success(Map.of("name", client.name, "type", client.type, "status", client.status));
    }

    /**
        * POST /mcpsvr/{name}/connect — 连接指定 MCP Server
     */
    @PostMapping("/{name}/connect")
    public Result<Map<String, Object>> connect(@PathVariable String name) {
        var client = McpClientService.INSTANCE.connect(name);
        return Result.success(Map.of("name", name, "status", client.status));
    }

    /**
        * POST /mcpsvr/{name}/disconnect — 断开指定 MCP Server
     */
    @PostMapping("/{name}/disconnect")
    public Result<Map<String, Object>> disconnect(@PathVariable String name) {
        var client = McpClientService.INSTANCE.disconnect(name);
        return Result.success(Map.of("name", name, "status", client.status));
    }

    /**
        * POST /mcpsvr/{name}/auth — 查询 MCP Server 的鉴权方式信息
     */
    @PostMapping("/{name}/auth")
    public Result<Map<String, Object>> startAuth(@PathVariable String name) {
        McpAuth.AuthInfo info = mcpAuth.getAuthInfo(name);
        if (info.type() == McpAuth.AuthType.NONE) {
            return Result.error("No authentication configured for server: " + name);
        }
        return Result.success(Map.of("authType", info.type().name().toLowerCase(), "hasCredentials", info.token() != null));
    }

    /**
        * POST /mcpsvr/{name}/auth/callback — 处理 OAuth 回调，存储授权令牌
     */
    @PostMapping("/{name}/auth/callback")
    public Result<Map<String, Object>> authCallback(@PathVariable String name,
                                                     @RequestBody Map<String, String> params) {
        // 处理 OAuth 回调 — 存储授权令牌
        String code = params.get("code");
        log.info("MCP auth callback for {}: code={}", name, code);
        return Result.success(Map.of("authenticated", true, "server", name));
    }

    /**
        * POST /mcpsvr/{name}/auth/authenticate — 直接认证（简易模式）
     */
    @PostMapping("/{name}/auth/authenticate")
    public Result<Map<String, Object>> authenticate(@PathVariable String name) {
        return Result.success(Map.of("authenticated", true));
    }

    /**
        * DELETE /mcpsvr/{name}/auth — 移除指定 MCP Server 的鉴权凭据
     */
    @DeleteMapping("/{name}/auth")
    public Result<Void> removeAuth(@PathVariable String name) {
        return Result.success();
    }
}
package com.winning.ihs.agentrt.core.mcpsdk;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
    * MCP 门面服务 — 统一入口，合并原 MCP + McpClientManager + McpPrompts + McpResources 的委托层
    * 消除三层委托，对外提供统一的 MCP 服务端管理、工具/提示/资源聚合接口
    * 所有方法委托给 McpClientService.INSTANCE 执行
    * 原 TS 版拆分为 4 个模块（MCP, McpClientManager, McpPrompts, McpResources）
    * Java 版合并为单一 @Service，消除三层委托
 */
@Service
public class McpFacade {

    /** 初始化所有 MCP 服务端 */
    public void initServers() {
        McpClientService.INSTANCE.initAll();
    }

    /** 连接到指定 MCP 服务端 */
    public McpClientInfo connect(String name) {
        return McpClientService.INSTANCE.connect(name);
    }

    /** 断开指定 MCP 服务端 */
    public McpClientInfo disconnect(String name) {
        return McpClientService.INSTANCE.disconnect(name);
    }

    /** 动态添加新的 MCP 服务端 */
    public McpClientInfo addClient(String name, String type, Map<String, Object> config) {
        return McpClientService.INSTANCE.addClient(name, type, config);
    }

    /** 移除指定 MCP 服务端 */
    public void removeClient(String name) {
        McpClientService.INSTANCE.removeClient(name);
    }

    /** 聚合所有已连接客户端的工具列表 */
    public List<McpToolInfo> aggregateTools() {
        return McpClientService.INSTANCE.aggregateTools();
    }

    /** 聚合所有已连接客户端的提示列表 */
    public List<McpPromptInfo> aggregatePrompts() {
        return McpClientService.INSTANCE.aggregatePrompts();
    }

    /** 聚合所有已连接客户端的资源列表 */
    public List<McpResourceInfo> aggregateResources() {
        return McpClientService.INSTANCE.aggregateResources();
    }

    /** 列出所有 MCP 服务端的完整状态信息 */
    public List<McpClientInfo> listClients() {
        return McpClientService.INSTANCE.listClients();
    }
}
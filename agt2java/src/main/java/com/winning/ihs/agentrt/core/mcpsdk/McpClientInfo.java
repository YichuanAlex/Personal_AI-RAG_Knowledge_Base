package com.winning.ihs.agentrt.core.mcpsdk;

import java.util.List;
import java.util.Map;

/**
    * MCP 客户端完整状态信息类 — 包含客户端名称、类型、连接状态、URL、配置及可用能力列表
    * 从 McpClientService 中提取的独立数据类，用于对外暴露客户端状态信息
 */

/** 单个 MCP 客户端的完整状态信息 */
public class McpClientInfo {
    public String name;                          // 客户端名称
    public String type;                          // 连接类型（local/remote）
    public String status;                        // 连接状态（connected/disconnected/failed等）
    public String url;                           // 远程连接地址（仅 remote 类型）
    public Map<String, Object> config;           // 客户端配置详情映射
    public List<String> tools;                   // 该客户端提供的工具名称列表
    public List<String> prompts;                 // 该客户端提供的提示名称列表
    public List<String> resources;               // 该客户端提供的资源名称列表

    public McpClientInfo() {}

    public McpClientInfo(String name, String type, String status, String url, Map<String, Object> config,
                         List<String> tools, List<String> prompts, List<String> resources) {
        this.name = name;
        this.type = type;
        this.status = status;
        this.url = url;
        this.config = config;
        this.tools = tools;
        this.prompts = prompts;
        this.resources = resources;
    }

    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getType() { return this.type; }
    public void setType(String type) { this.type = type; }
    public String getStatus() { return this.status; }
    public void setStatus(String status) { this.status = status; }
    public String getUrl() { return this.url; }
    public void setUrl(String url) { this.url = url; }
    public Map<String, Object> getConfig() { return this.config; }
    public void setConfig(Map<String, Object> config) { this.config = config; }
    public List<String> getTools() { return this.tools; }
    public void setTools(List<String> tools) { this.tools = tools; }
    public List<String> getPrompts() { return this.prompts; }
    public void setPrompts(List<String> prompts) { this.prompts = prompts; }
    public List<String> getResources() { return this.resources; }
    public void setResources(List<String> resources) { this.resources = resources; }
}
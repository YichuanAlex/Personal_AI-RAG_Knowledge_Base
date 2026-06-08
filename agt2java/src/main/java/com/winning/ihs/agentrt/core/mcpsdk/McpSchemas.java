package com.winning.ihs.agentrt.core.mcpsdk;

import java.util.List;
import java.util.Map;

/**
    * MCP schema 定义 — 纯数据 record + enum，替代原手写 getter/setter 内嵌类
    * McpToolInfo/McpPromptInfo/McpResourceInfo 结构相同（key + originalName + clientName + description）
    * 但语义不同（工具 vs 提示 vs 资源），保持独立 record 以维持类型安全
    * 统一定义 MCP 客户端连接状态、服务端配置、工具/提示/资源信息及客户端状态等核心数据结构
 */
public final class McpSchemas {

    private McpSchemas() {} // 禁止实例化 — 纯静态工具类

    /** Server 连接状态枚举 — 表示 MCP 客户端的连接状态 */
    public enum ClientStatus {
        CONNECTED,   // 已连接
        DISCONNECTED, // 已断开
        DISABLED,     // 已禁用
        FAILED,       // 连接失败
        NEEDS_AUTH;   // 需要认证

        /** 从 TS 版字符串转换 — 将前端字符串转为枚举值 */
        public static ClientStatus fromString(String value) {
            if (value == null) return DISCONNECTED;
            return switch (value.toLowerCase()) {
                case "connected" -> CONNECTED;
                case "disconnected" -> DISCONNECTED;
                case "disabled" -> DISABLED;
                case "failed" -> FAILED;
                case "needs_auth" -> NEEDS_AUTH;
                default -> DISCONNECTED;
            };
        }

        /** 转回 TS 版字符串格式 — 将枚举值转为小写字符串供前端使用 */
        public String toApiValue() {
            return name().toLowerCase();
        }
    }

    /** Server 配置 — 含默认值的可变类（Spring YAML 绑定需要 setter），用于定义单个 MCP 服务端连接参数 */
    public static class McpServerConfig {
        private String name;                     // 服务端名称
        private String type;                     // 连接类型："local"（本地子进程）或 "remote"（远程HTTP）
        private List<String> command = List.of(); // 本地模式的启动命令列表
        private String url;                      // 远程模式的连接地址
        private Map<String, String> environment = Map.of(); // 本地模式的环境变量
        private Map<String, String> headers = Map.of();     // 远程模式的自定义请求头
        private boolean enabled = true;          // 是否启用该服务端
        private int timeout = 30000;             // 连接超时时间（毫秒）

        public McpServerConfig() {}

        public McpServerConfig(String name) { this.name = name; }

        // getter/setter
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public List<String> getCommand() { return command; }
        public void setCommand(List<String> command) { this.command = command; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public Map<String, String> getEnvironment() { return environment; }
        public void setEnvironment(Map<String, String> environment) { this.environment = environment; }
        public Map<String, String> getHeaders() { return headers; }
        public void setHeaders(Map<String, String> headers) { this.headers = headers; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getTimeout() { return timeout; }
        public void setTimeout(int timeout) { this.timeout = timeout; }
    }

    /** 工具信息 record — 描述 MCP 工具的名称、所属客户端、功能说明及参数 Schema */
    public record McpToolInfo(String key, String originalName, String clientName, String description,
                               Map<String, Object> inputSchema) {
        /** 兼容构造器 — 不传 inputSchema 时默认为 null */
        public McpToolInfo(String key, String originalName, String clientName, String description) {
            this(key, originalName, clientName, description, null);
        }
    }

    /** 提示信息 record — 描述 MCP 提示模板的名称、所属客户端及用途说明 */
    public record McpPromptInfo(String key, String originalName, String clientName, String description) {}

    /** 资源信息 record — 描述 MCP 资源的名称、所属客户端及内容说明 */
    public record McpResourceInfo(String key, String originalName, String clientName, String description) {}

    /** Client 状态 record — 描述单个 MCP 客户端的名称、类型和连接状态 */
    public record McpClientStatus(String name, String type, ClientStatus status) {
        /** 兼容旧 API 的字符串格式 */
        public String statusValue() { return status.toApiValue(); }
    }
}
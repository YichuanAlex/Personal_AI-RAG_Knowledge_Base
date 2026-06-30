package com.winning.ihs.agentrt.core.config;

import java.util.List;
import java.util.Map;

/**
 * MCP（Model Context Protocol）配置 — 描述一个 MCP 服务器的连接信息。
 * 支持 local（本地进程）和 remote（远程 URL）两种类型。
 */
public class McpConfig {
    private String type = "local"; // MCP 服务器类型：local / remote / builtin
    private List<String> command = List.of(); // local 类型时的启动命令及参数
    private Map<String, String> environment = Map.of(); // local 类型时传递给子进程的环境变量
    private String url; // remote 类型时的服务端 URL；builtin 时仅作 UI 展示
    private Map<String, String> headers = Map.of(); // remote 类型时的自定义请求头
    private boolean enabled = true; // 是否启用该 MCP 服务器
    private int timeout = 30000; // MCP 连接超时时间（毫秒）
    private McpOAuthConfig oauth; // OAuth 认证配置（可选）
    private McpRetryConfig retry = new McpRetryConfig(); // 重连配置
    private McpCircuitBreakerConfig circuitBreaker = new McpCircuitBreakerConfig(); // 熔断器配置
    private int toolTimeoutMs = 30000; // 工具调用超时（毫秒），独立于连接超时
    private String name; // UI 显示名（可选，不填则回落到 McpConnectorCatalog 硬编码默认或 id）
    private String description; // UI 副标题描述（可选，不填则回落到硬编码默认或 type）

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public List<String> getCommand() { return command; }
    public void setCommand(List<String> command) { this.command = command; }
    public Map<String, String> getEnvironment() { return environment; }
    public void setEnvironment(Map<String, String> environment) { this.environment = environment; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public Map<String, String> getHeaders() { return headers; }
    public void setHeaders(Map<String, String> headers) { this.headers = headers; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getTimeout() { return timeout; }
    public void setTimeout(int timeout) { this.timeout = timeout; }
    public McpOAuthConfig getOauth() { return oauth; }
    public void setOauth(McpOAuthConfig oauth) { this.oauth = oauth; }
    public McpRetryConfig getRetry() { return retry; }
    public void setRetry(McpRetryConfig retry) { this.retry = retry; }
    public McpCircuitBreakerConfig getCircuitBreaker() { return circuitBreaker; }
    public void setCircuitBreaker(McpCircuitBreakerConfig circuitBreaker) { this.circuitBreaker = circuitBreaker; }
    public int getToolTimeoutMs() { return toolTimeoutMs; }
    public void setToolTimeoutMs(int toolTimeoutMs) { this.toolTimeoutMs = toolTimeoutMs; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    /** MCP OAuth 认证配置 — 用于需要 OAuth 授权的远程 MCP 服务器 */
    public static class McpOAuthConfig {
        private String clientId; // OAuth 客户端 ID
        private String clientSecret; // OAuth 客户端密钥
        private String scope; // OAuth 授权范围

        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getClientSecret() { return clientSecret; }
        public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
        public String getScope() { return scope; }
        public void setScope(String scope) { this.scope = scope; }
    }

    /** MCP 客户端重连配置 — 指数退避自动重连 */
    public static class McpRetryConfig {
        private boolean enabled = true; // 是否启用自动重连
        private int maxAttempts = 5; // 最大重连尝试次数
        private long initialDelayMs = 1000; // 首次重连延迟（毫秒）
        private double multiplier = 2.0; // 每次重连延迟的指数增长倍数
        private long maxDelayMs = 30000; // 最大重连延迟上限（毫秒）

        /** 根据尝试次数计算本次重连延迟，采用指数退避策略 */
        public long getDelayForAttempt(int attempt) {
            long delay = (long) (initialDelayMs * Math.pow(multiplier, attempt)); // 指数退避：初始延迟 × 倍数^尝试次数
            return Math.min(delay, maxDelayMs); // 不超过最大延迟上限
        }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public long getInitialDelayMs() { return initialDelayMs; }
        public void setInitialDelayMs(long initialDelayMs) { this.initialDelayMs = initialDelayMs; }
        public double getMultiplier() { return multiplier; }
        public void setMultiplier(double multiplier) { this.multiplier = multiplier; }
        public long getMaxDelayMs() { return maxDelayMs; }
        public void setMaxDelayMs(long maxDelayMs) { this.maxDelayMs = maxDelayMs; }
    }

    /** MCP 熔断器配置 — 控制 per-server 熔断器的阈值和冷却时间 */
    public static class McpCircuitBreakerConfig {
        private int threshold = 3;       // 连续失败次数阈值
        private long cooldownMs = 60000; // 熔断冷却时间（毫秒）

        public int getThreshold() { return threshold; }
        public void setThreshold(int threshold) { this.threshold = threshold; }
        public long getCooldownMs() { return cooldownMs; }
        public void setCooldownMs(long cooldownMs) { this.cooldownMs = cooldownMs; }
    }
}
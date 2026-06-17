package com.winning.ihs.agentrt.core.config;

import java.util.LinkedHashMap;
import java.util.Map;

/** Rest 微服务工具配置 — dgspace/system/rest Catalog + HTTP 执行 + Consul 同步 */
public class RestConfig {
    private boolean enabled = false;
    private int searchThreshold = 20;
    private int callTimeoutMs = 30_000;
    private int maxPartitionsInPrompt = 30;
    private int circuitBreakerThreshold = 3;
    private long circuitBreakerCooldownMs = 60_000;
    private RestAuthConfig auth = new RestAuthConfig();
    /** 非空时优先经 API Gateway 调用（如 http://127.0.0.1:8094），避免直连分区实例 401 */
    private String gatewayBaseUrl = "";
    private Map<String, String> defaultHeaders = new LinkedHashMap<>();
    private RestConsulConfig consul = new RestConsulConfig();
    private RestSyncConfig sync = new RestSyncConfig();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getSearchThreshold() { return searchThreshold; }
    public void setSearchThreshold(int searchThreshold) { this.searchThreshold = searchThreshold; }
    public int getCallTimeoutMs() { return callTimeoutMs; }
    public void setCallTimeoutMs(int callTimeoutMs) { this.callTimeoutMs = callTimeoutMs; }
    public int getMaxPartitionsInPrompt() { return maxPartitionsInPrompt; }
    public void setMaxPartitionsInPrompt(int maxPartitionsInPrompt) { this.maxPartitionsInPrompt = maxPartitionsInPrompt; }
    public int getCircuitBreakerThreshold() { return circuitBreakerThreshold; }
    public void setCircuitBreakerThreshold(int circuitBreakerThreshold) { this.circuitBreakerThreshold = circuitBreakerThreshold; }
    public long getCircuitBreakerCooldownMs() { return circuitBreakerCooldownMs; }
    public void setCircuitBreakerCooldownMs(long circuitBreakerCooldownMs) { this.circuitBreakerCooldownMs = circuitBreakerCooldownMs; }
    public RestAuthConfig getAuth() { return auth; }
    public void setAuth(RestAuthConfig auth) { this.auth = auth != null ? auth : new RestAuthConfig(); }
    public String getGatewayBaseUrl() { return gatewayBaseUrl; }
    public void setGatewayBaseUrl(String gatewayBaseUrl) { this.gatewayBaseUrl = gatewayBaseUrl != null ? gatewayBaseUrl : ""; }
    public boolean hasGatewayBaseUrl() { return gatewayBaseUrl != null && !gatewayBaseUrl.isBlank(); }
    public Map<String, String> getDefaultHeaders() { return defaultHeaders; }
    public void setDefaultHeaders(Map<String, String> defaultHeaders) {
        this.defaultHeaders = defaultHeaders != null ? new LinkedHashMap<>(defaultHeaders) : new LinkedHashMap<>();
    }
    public RestConsulConfig getConsul() { return consul; }
    public void setConsul(RestConsulConfig consul) { this.consul = consul != null ? consul : new RestConsulConfig(); }
    public RestSyncConfig getSync() { return sync; }
    public void setSync(RestSyncConfig sync) { this.sync = sync != null ? sync : new RestSyncConfig(); }
}

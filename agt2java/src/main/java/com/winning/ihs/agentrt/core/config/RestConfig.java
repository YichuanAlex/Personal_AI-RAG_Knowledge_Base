package com.winning.ihs.agentrt.core.config;

/** Rest 微服务工具配置 — dgspace/system/rest Catalog + HTTP 执行 + Consul 同步 */
public class RestConfig {
    private boolean enabled = true;
    private int searchThreshold = 20;
    private int callTimeoutMs = 30_000;
    private int maxPartitionsInPrompt = 30;
    private int circuitBreakerThreshold = 3;
    private long circuitBreakerCooldownMs = 60_000;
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
    public RestConsulConfig getConsul() { return consul; }
    public void setConsul(RestConsulConfig consul) { this.consul = consul != null ? consul : new RestConsulConfig(); }
    public RestSyncConfig getSync() { return sync; }
    public void setSync(RestSyncConfig sync) { this.sync = sync != null ? sync : new RestSyncConfig(); }
}

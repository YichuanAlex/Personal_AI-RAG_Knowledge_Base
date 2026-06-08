package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.List;

/** Rest Catalog 同步调度 — 从 Consul 生成本地 dgspace/system/rest 并热加载 */
public class RestSyncConfig {
    private boolean enabled = false;
    private boolean onStartup = true;
    /** 同步前是否从 Consul 重新发现分区（写 consul/partitions/*.yaml） */
    private boolean discoverPartitions = true;
    /** 定时同步间隔（分钟）；全量 Swagger 同步较慢，默认 6 小时 */
    private int intervalMinutes = 360;
    private int connectTimeoutMs = 8_000;
    private int readTimeoutMs = 120_000;
    private String swaggerPath = "/v2/api-docs";
    private String swaggerResourcesPath = "/swagger-resources";
    /** 空 = 全部分区；非空 = 仅同步列出的 partition code */
    private List<String> includePartitions = new ArrayList<>();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isOnStartup() { return onStartup; }
    public void setOnStartup(boolean onStartup) { this.onStartup = onStartup; }
    public boolean isDiscoverPartitions() { return discoverPartitions; }
    public void setDiscoverPartitions(boolean discoverPartitions) { this.discoverPartitions = discoverPartitions; }
    public int getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(int intervalMinutes) { this.intervalMinutes = intervalMinutes; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    public String getSwaggerPath() { return swaggerPath; }
    public void setSwaggerPath(String swaggerPath) { this.swaggerPath = swaggerPath; }
    public String getSwaggerResourcesPath() { return swaggerResourcesPath; }
    public void setSwaggerResourcesPath(String swaggerResourcesPath) { this.swaggerResourcesPath = swaggerResourcesPath; }
    public List<String> getIncludePartitions() { return includePartitions; }
    public void setIncludePartitions(List<String> includePartitions) {
        this.includePartitions = includePartitions != null ? includePartitions : new ArrayList<>();
    }
}

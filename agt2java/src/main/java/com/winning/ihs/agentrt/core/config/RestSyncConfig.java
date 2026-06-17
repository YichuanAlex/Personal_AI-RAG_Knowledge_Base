package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.List;

/** Rest Catalog 同步调度 — 从 Consul 生成本地 dgspace/system/rest 并热加载 */
public class RestSyncConfig {
    private boolean enabled = false;
    private boolean onStartup = false;
    /** 同步前是否从 Consul 重新发现分区（写 rest/{code}/partition.yaml） */
    private boolean discoverPartitions = true;
    /** 定时同步间隔（分钟）；全量 Swagger 同步较慢，默认 6 小时 */
    private int intervalMinutes = 360;
    /** 同步前是否拉 nginx 路由并写入 gatewayPrefix（需 rest.auth 登录，默认关闭） */
    private boolean syncGatewayPrefix = false;
    private int connectTimeoutMs = 8_000;
    private int readTimeoutMs = 120_000;
    private String swaggerPath = "/v2/api-docs";
    private String swaggerResourcesPath = "/swagger-resources";
    /** 空 = 全部分区；非空 = 仅同步列出的 partition code */
    private List<String> includePartitions = new ArrayList<>();
    /** 排除的 Swagger group 名称，默认排除框架内置分组 */
    private List<String> excludeGroups = new ArrayList<>(List.of("ccp.server", "winex.appfw"));
    /** 同步 HTTP 是否经 ssh2port 本地转发（需配合 rest.consul 与 tunnels.yml） */
    private boolean useForward = false;
    /** 转发目标主机，默认 127.0.0.1 */
    private String forwardHost = "127.0.0.1";
    /** tunnels.yml 路径；空则自动查找 workspace/devops/scripts/ssh2port/tunnels.yml */
    private String forwardTunnelsFile = "";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isOnStartup() { return onStartup; }
    public void setOnStartup(boolean onStartup) { this.onStartup = onStartup; }
    public boolean isDiscoverPartitions() { return discoverPartitions; }
    public void setDiscoverPartitions(boolean discoverPartitions) { this.discoverPartitions = discoverPartitions; }
    public int getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(int intervalMinutes) { this.intervalMinutes = intervalMinutes; }
    public boolean isSyncGatewayPrefix() { return syncGatewayPrefix; }
    public void setSyncGatewayPrefix(boolean syncGatewayPrefix) { this.syncGatewayPrefix = syncGatewayPrefix; }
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
    public List<String> getExcludeGroups() { return excludeGroups; }
    public void setExcludeGroups(List<String> excludeGroups) {
        this.excludeGroups = excludeGroups != null ? excludeGroups : new ArrayList<>();
    }
    public boolean isUseForward() { return useForward; }
    public void setUseForward(boolean useForward) { this.useForward = useForward; }
    public String getForwardHost() { return forwardHost; }
    public void setForwardHost(String forwardHost) {
        this.forwardHost = forwardHost != null ? forwardHost : "127.0.0.1";
    }
    public String getForwardTunnelsFile() { return forwardTunnelsFile; }
    public void setForwardTunnelsFile(String forwardTunnelsFile) {
        this.forwardTunnelsFile = forwardTunnelsFile != null ? forwardTunnelsFile : "";
    }
}

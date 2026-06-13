package com.winning.ihs.agentrt.core.config;

/** Rest Catalog 同步 — Consul 连接配置 */
public class RestConsulConfig {
    private boolean enabled = false;
    private String host = "127.0.0.1";
    private int port = 8500;
    private String datacenter = "winex-dc1";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }
    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }
    public String getDatacenter() { return datacenter; }
    public void setDatacenter(String datacenter) { this.datacenter = datacenter; }

    public boolean isConfigured() {
        return enabled && host != null && !host.isBlank() && port > 0;
    }

    public String baseUrl() {
        return "http://" + host + ":" + port;
    }
}

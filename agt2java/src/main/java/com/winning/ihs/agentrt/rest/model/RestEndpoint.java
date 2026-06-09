package com.winning.ihs.agentrt.rest.model;

/** 微服务 HTTP 端点 — 运行时由 Consul 解析，或 gateway 分区在 YAML 中静态配置 */
public record RestEndpoint(
        String address,
        int port,
        String serviceId
) {
    public String baseUrl() {
        return "http://" + address + ":" + port;
    }

    public boolean isValid() {
        return address != null && !address.isBlank() && port > 0;
    }
}

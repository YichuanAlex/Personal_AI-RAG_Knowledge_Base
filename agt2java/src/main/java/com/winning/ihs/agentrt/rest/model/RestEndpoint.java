package com.winning.ihs.agentrt.rest.model;

/** 微服务实例 HTTP 端点（来自 Consul 同步写回 partition YAML） */
public record RestEndpoint(
        String address,
        int port,
        String serviceId,
        String syncedAt
) {
    public String baseUrl() {
        return "http://" + address + ":" + port;
    }

    public boolean isValid() {
        return address != null && !address.isBlank() && port > 0;
    }
}

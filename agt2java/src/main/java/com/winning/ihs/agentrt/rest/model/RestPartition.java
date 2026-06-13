package com.winning.ihs.agentrt.rest.model;

import java.util.List;

/** 部署分区 — 对应 rest/{regFrom}/partition.yaml */
public record RestPartition(
        String code,
        String regFrom,
        String summary,
        String gatewayPrefix,
        List<String> gatewayPrefixes,
        String swaggerPath,
        boolean enabled,
        RestEndpoint endpoint,
        List<String> consulServices
) {
    public boolean hasEndpoint() {
        return endpoint != null && endpoint.isValid();
    }

    /** catalog 含 gatewayPrefix 时，可在会话登录后经 loginUrl 拼接调用 */
    public boolean hasGatewayPrefix() {
        if (gatewayPrefix != null && !gatewayPrefix.isBlank()) {
            return true;
        }
        return gatewayPrefixes != null && !gatewayPrefixes.isEmpty();
    }

    public boolean isCallableInSession() {
        return hasGatewayPrefix();
    }
}

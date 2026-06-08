package com.winning.ihs.agentrt.rest.model;

import java.util.List;

/** 部署分区 — 对应 consul/partitions/{regFrom}.yaml */
public record RestPartition(
        String code,
        String regFrom,
        String summary,
        String gatewayPrefix,
        String swaggerPath,
        boolean enabled,
        RestEndpoint endpoint,
        List<String> consulServices
) {
    public boolean hasEndpoint() {
        return endpoint != null && endpoint.isValid();
    }
}

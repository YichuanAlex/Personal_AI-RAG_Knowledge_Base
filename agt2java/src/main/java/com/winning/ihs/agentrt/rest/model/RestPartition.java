package com.winning.ihs.agentrt.rest.model;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;

/** 部署分区 — 对应 consul/partitions/{regFrom}.yaml */
public record RestPartition(
        String code,
        String regFrom,
        String summary,
        String gatewayPrefix,
        String swaggerPath,
        boolean enabled,
        String consulLookup,
        RestEndpoint endpoint,
        List<String> consulServices
) {
    /** 手工配置的静态 endpoint（如 gateway-* 本地网关） */
    public boolean hasStaticEndpoint() {
        return endpoint != null && endpoint.isValid();
    }

    /** 兼容旧调用 — 仅表示 YAML 中是否有静态 endpoint */
    public boolean hasEndpoint() {
        return hasStaticEndpoint();
    }

    public String consulLookupKey() {
        if (consulLookup != null && !consulLookup.isBlank()) {
            return consulLookup;
        }
        if ("unknown".equals(code) && consulServices != null && !consulServices.isEmpty()) {
            return consulServices.get(0);
        }
        return code;
    }

    public boolean isConsulResolvable(AgentRTProp props) {
        if (code != null && code.startsWith("gateway-")) {
            return false;
        }
        String lookup = consulLookupKey();
        return props != null
                && props.getRest().getConsul().isConfigured()
                && lookup != null
                && !lookup.isBlank();
    }

    public boolean isCallable(AgentRTProp props) {
        return hasStaticEndpoint() || isConsulResolvable(props);
    }
}

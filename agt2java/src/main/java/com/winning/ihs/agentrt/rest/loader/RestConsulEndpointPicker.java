package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.sync.RestConsulClient;

import java.util.List;

/** 从 Consul 实例列表挑选 HTTP 端点 */
public final class RestConsulEndpointPicker {

    private RestConsulEndpointPicker() {}

    public static RestConsulClient.ConsulServiceInstance pick(
            List<RestConsulClient.ConsulServiceInstance> instances) {
        if (instances == null || instances.isEmpty()) {
            return null;
        }
        for (RestConsulClient.ConsulServiceInstance inst : instances) {
            if (inst.hasEndpoint()) {
                return inst;
            }
        }
        return null;
    }
}

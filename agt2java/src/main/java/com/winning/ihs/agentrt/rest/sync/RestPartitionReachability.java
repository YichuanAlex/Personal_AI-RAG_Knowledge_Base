package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestSyncConfig;

import java.util.ArrayList;
import java.util.List;

/** 探测分区 Swagger endpoint 是否可达 */
final class RestPartitionReachability {

    private RestPartitionReachability() {}

    static boolean shouldSkipCode(String code) {
        return code == null || code.isBlank() || "unknown".equals(code) || code.startsWith("gateway-");
    }

    static boolean isSwaggerReachable(AgentRTProp props, RestConsulClient client,
                                      RestConsulPartitionDiscovery.PartitionDraft draft) {
        if (shouldSkipCode(draft.code())) {
            return false;
        }
        RestSyncConfig sync = props.getRest().getSync();
        String lookup = !draft.services().isEmpty() ? draft.services().get(0) : draft.code();
        try {
            List<RestConsulClient.ConsulServiceInstance> instances = client.getServiceInstances(lookup);
            RestConsulClient.ConsulServiceInstance endpoint = pickEndpoint(instances);
            if (endpoint == null) {
                return false;
            }
            String fetchBase = resolveFetchBase(props, endpoint.address(), endpoint.port());
            if (fetchBase == null) {
                return false;
            }
            return client.httpGetJson(fetchBase, sync.getSwaggerResourcesPath()).isOk();
        } catch (Exception e) {
            return false;
        }
    }

    private static String resolveFetchBase(AgentRTProp props, String address, int port) throws Exception {
        if (!props.getRest().getSync().isUseForward()) {
            return address + ":" + port;
        }
        return RestForwardEndpointResolver.load(props)
                .resolveHttpBase(address, port)
                .orElse(null);
    }

    private static RestConsulClient.ConsulServiceInstance pickEndpoint(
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

    static List<Integer> parseInstanceSerials(java.nio.file.Path partitionFile) {
        try {
            for (String line : java.nio.file.Files.readAllLines(partitionFile)) {
                String trimmed = line.strip();
                if (!trimmed.startsWith("instanceSerials:")) {
                    continue;
                }
                int start = trimmed.indexOf('[');
                int end = trimmed.indexOf(']');
                if (start < 0 || end <= start) {
                    return List.of();
                }
                String inner = trimmed.substring(start + 1, end).trim();
                if (inner.isEmpty()) {
                    return List.of();
                }
                List<Integer> serials = new ArrayList<>();
                for (String part : inner.split(",")) {
                    String s = part.strip();
                    if (!s.isEmpty()) {
                        serials.add(Integer.parseInt(s));
                    }
                }
                return List.copyOf(serials);
            }
        } catch (Exception ignored) {
            // fall through
        }
        return List.of();
    }
}

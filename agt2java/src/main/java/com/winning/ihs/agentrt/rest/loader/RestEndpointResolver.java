package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.sync.RestConsulClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 运行时从 Consul 解析分区 endpoint（带 TTL 缓存）；gateway 等静态 endpoint 直接读 YAML */
public final class RestEndpointResolver {

    private static final Logger log = LoggerFactory.getLogger(RestEndpointResolver.class);
    private static final long DEFAULT_TTL_MS = 180_000L;

    public static volatile RestEndpointResolver INSTANCE = new RestEndpointResolver();

    private final ConcurrentHashMap<String, CachedEndpoint> cache = new ConcurrentHashMap<>();
    private volatile long ttlMs = DEFAULT_TTL_MS;

    public Optional<RestEndpoint> resolve(RestPartition partition) {
        if (partition == null) {
            return Optional.empty();
        }
        if (partition.hasEndpoint()) {
            return Optional.of(partition.endpoint());
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (partition.consulServices() == null || partition.consulServices().isEmpty()) {
            return Optional.empty();
        }
        String cacheKey = partition.code();
        CachedEndpoint cached = cache.get(cacheKey);
        if (cached != null && !cached.isExpired(ttlMs)) {
            return Optional.of(cached.endpoint());
        }
        try {
            RestConsulClient client = new RestConsulClient(props);
            String lookup = partition.consulServices().get(0);
            List<RestConsulClient.ConsulServiceInstance> instances = client.getServiceInstances(lookup);
            RestConsulClient.ConsulServiceInstance picked = RestConsulEndpointPicker.pick(instances);
            if (picked == null) {
                log.warn("No Consul endpoint for partition {} (lookup={})", partition.code(), lookup);
                return Optional.empty();
            }
            RestEndpoint endpoint = new RestEndpoint(picked.address(), picked.port(), picked.serviceId(), null);
            cache.put(cacheKey, new CachedEndpoint(endpoint, System.currentTimeMillis()));
            return Optional.of(endpoint);
        } catch (Exception e) {
            log.warn("Consul resolve failed for {}: {}", partition.code(), e.getMessage());
            return Optional.empty();
        }
    }

    public void invalidate(String partitionCode) {
        if (partitionCode != null) {
            cache.remove(partitionCode);
        }
    }

    public void invalidateAll() {
        cache.clear();
    }

    private record CachedEndpoint(RestEndpoint endpoint, long resolvedAt) {
        boolean isExpired(long ttlMs) {
            return System.currentTimeMillis() - resolvedAt > ttlMs;
        }
    }
}

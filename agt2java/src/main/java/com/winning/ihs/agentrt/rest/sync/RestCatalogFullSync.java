package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

/** REST Catalog 全量同步 — 发现分区、gateway 前缀、Swagger catalog */
public final class RestCatalogFullSync {

    private RestCatalogFullSync() {}

    public record Result(int partitionsDiscovered, int gatewayPrefixesUpdated, RestSwaggerCatalogSync.SyncSummary swagger) {}

    public static Result run(AgentRTProp props) throws Exception {
        if (!RestCatalogSyncService.shouldSync(props)) {
            throw new IllegalStateException(
                    "Rest sync disabled: check rest.enabled, rest.sync.enabled, rest.consul");
        }
        int partitions = 0;
        if (props.getRest().getSync().isDiscoverPartitions()) {
            partitions = RestConsulPartitionDiscovery.discover(props);
        }
        int prefixes = 0;
        if (props.getRest().getSync().isSyncGatewayPrefix()) {
            prefixes = RestGatewayPrefixSync.apply(props);
        }
        RestSwaggerCatalogSync.SyncSummary swagger = new RestSwaggerCatalogSync(props).syncAll();
        return new Result(partitions, prefixes, swagger);
    }
}

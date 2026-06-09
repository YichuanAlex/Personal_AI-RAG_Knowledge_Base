package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 命令行触发 REST Catalog 全量同步。
 * <pre>
 *   mvn -q compile exec:java -Dexec.mainClass=com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner
 * </pre>
 */
public final class RestCatalogSyncRunner {

    private static final Logger log = LoggerFactory.getLogger(RestCatalogSyncRunner.class);

    private RestCatalogSyncRunner() {}

    public static void main(String[] args) throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!RestCatalogSyncService.shouldSync(props)) {
            System.err.println("Rest sync disabled: check rest.enabled, rest.sync.enabled, rest.consul");
            System.exit(1);
        }
        log.info("Rest catalog sync runner started");
        log.info("Consul: {}", props.getRest().getConsul().baseUrl());
        log.info("Output: {}/system/rest", props.getDgSpace().getRepoRoot());

        if (props.getRest().getSync().isDiscoverPartitions()) {
            int partitions = RestConsulPartitionDiscovery.discover(props);
            log.info("Consul partition discovery done: {} partitions", partitions);
        }
        RestSwaggerCatalogSync.SyncSummary summary = new RestSwaggerCatalogSync(props).syncAll();
        log.info("Swagger sync done: {}/{} partitions ok, index={}",
                summary.okCount(), summary.totalCount(), summary.indexFile());
        System.out.println("OK " + summary.okCount() + "/" + summary.totalCount() + " partitions, index=" + summary.indexFile());
    }
}
